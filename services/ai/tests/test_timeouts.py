import asyncio
import copy
import sys
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

import app.main as main
from app import timeouts
from app.models import GenerationRequest
from app.providers import OpenAIProvider

VALID = {"isValidStemTopic": True, "scenes": [
    {"type": "TITLE_HERO", "title": "Ohm", "narration": "Mở đầu", "durationInFrames": 120},
    {"type": "MATH_FORMULA", "title": "Ohm", "narration": "Công thức", "durationInFrames": 150,
     "latex": "U=IR", "steps": [{"label": "Ohm", "latexSnippet": "U=IR", "explanation": "Điện áp"}]},
    {"type": "OUTRO", "title": "Kết", "narration": "Tổng kết", "durationInFrames": 120,
     "summaryPoints": ["U=IR"], "nextLessonSuggestion": "Mạch nối tiếp"}]}
BODY = {"topic": "Ohm", "subject": "Physics", "gradeLevel": "10", "narrativeBrief": "gameshow"}
HEADERS = {"X-AI-Api-Key": "test-key"}


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_KEY", "test-key")
    with TestClient(main.app) as client:
        yield client
    main.app.dependency_overrides.clear()


def test_defaults_keep_the_provider_call_inside_the_request_budget(monkeypatch):
    monkeypatch.delenv("AI_PROVIDER_TIMEOUT_SEC", raising=False)
    monkeypatch.delenv("AI_REQUEST_TIMEOUT_SEC", raising=False)
    assert timeouts.provider_timeout() == 110
    assert timeouts.client_timeout() == 105
    assert timeouts.request_timeout() == 170
    # The BE default read timeout (180 s) must stay above the request budget.
    assert timeouts.request_timeout() < 180


def test_valid_values_from_the_environment_are_used(monkeypatch):
    monkeypatch.setenv("AI_PROVIDER_TIMEOUT_SEC", "90")
    monkeypatch.setenv("AI_REQUEST_TIMEOUT_SEC", " 150 ")
    assert timeouts.provider_timeout() == 90
    assert timeouts.client_timeout() == 85
    assert timeouts.request_timeout() == 150


@pytest.mark.parametrize("raw", ["abc", "5", "9999", "12.5", "-30"])
def test_invalid_values_fall_back_to_the_defaults(monkeypatch, raw):
    monkeypatch.setenv("AI_PROVIDER_TIMEOUT_SEC", raw)
    monkeypatch.setenv("AI_REQUEST_TIMEOUT_SEC", raw)
    assert timeouts.provider_timeout() == 110
    assert timeouts.request_timeout() == 170


def test_the_openai_client_gets_the_configured_timeout(monkeypatch):
    monkeypatch.setenv("OPENAI_API_KEY", "test-only-key")
    monkeypatch.setenv("AI_PROVIDER_TIMEOUT_SEC", "100")
    seen = {}

    class Model:
        def __init__(self, **kwargs):
            seen.update(kwargs)

        def with_structured_output(self, schema, **kwargs):
            return self

        async def ainvoke(self, messages):
            return {"parsed": {"score": 80}, "raw": SimpleNamespace(usage_metadata={}, response_metadata={}),
                    "parsing_error": None}

    monkeypatch.setitem(sys.modules, "langchain_openai", SimpleNamespace(ChatOpenAI=Model))
    request = GenerationRequest(systemInstruction="STEM", prompt="Ohm", responseSchema={"type": "object"})
    asyncio.run(OpenAIProvider().generate(request))
    assert seen["timeout"] == 95


def test_a_slow_provider_call_answers_504(monkeypatch):
    monkeypatch.setenv("OPENAI_API_KEY", "test-only-key")
    monkeypatch.setattr(timeouts, "provider_timeout", lambda: 0.05)

    class Model:
        def __init__(self, **kwargs):
            pass

        def with_structured_output(self, schema, **kwargs):
            return self

        async def ainvoke(self, messages):
            await asyncio.sleep(1)

    monkeypatch.setitem(sys.modules, "langchain_openai", SimpleNamespace(ChatOpenAI=Model))
    request = GenerationRequest(systemInstruction="STEM", prompt="Ohm", responseSchema={"type": "object"})
    with pytest.raises(main.HTTPException) as refused:
        asyncio.run(main.execute(request, OpenAIProvider()))
    assert refused.value.status_code == 504


def test_the_request_budget_covers_the_retry_and_answers_504(client, monkeypatch):
    monkeypatch.setattr(timeouts, "request_timeout", lambda: 0.2)
    monkeypatch.setattr(timeouts, "MIN_RETRY_SECONDS", 0)
    first = copy.deepcopy(VALID)
    first["scenes"][1].pop("latex")
    calls = []

    class SlowRetry:
        async def generate(self, request):
            calls.append(request.prompt)
            if len(calls) == 2:
                await asyncio.sleep(1)
            return first, "test-model", {}

    main.app.dependency_overrides[main.provider] = lambda: SlowRetry()
    response = client.post("/script/generate", json=BODY, headers=HEADERS)
    assert len(calls) == 2
    assert response.status_code == 504


def test_the_retry_is_skipped_when_too_little_time_is_left(client, monkeypatch):
    monkeypatch.setattr(timeouts, "request_timeout", lambda: 10)
    monkeypatch.setattr(timeouts, "MIN_RETRY_SECONDS", 15)
    first = copy.deepcopy(VALID)
    first["scenes"][1].pop("latex")
    calls = []

    class Once:
        async def generate(self, request):
            calls.append(request.prompt)
            return first, "test-model", {}

    main.app.dependency_overrides[main.provider] = lambda: Once()
    response = client.post("/script/generate", json=BODY, headers=HEADERS)
    assert len(calls) == 1
    # The refusal itself, as before the retry existed: not a timeout.
    assert response.status_code == 502
    assert "incomplete or invalid" in response.text
