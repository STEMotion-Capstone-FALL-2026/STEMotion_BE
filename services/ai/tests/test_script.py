import copy
import pytest
from fastapi.testclient import TestClient
from app.main import app, provider
from app.models import ScriptInput
from app.prompting import build_request

VALID = {"isValidStemTopic": True, "scenes": [
    {"type": "TITLE_HERO", "title": "Ohm", "narration": "Mở đầu", "durationInFrames": 120},
    {"type": "MATH_FORMULA", "title": "Ohm", "narration": "Công thức", "durationInFrames": 150,
     "latex": "U=IR", "steps": [{"label": "Ohm", "latexSnippet": "U=IR", "explanation": "Điện áp"}]},
    {"type": "ILLUSTRATED_EXPLAINER", "title": "Mạch", "narration": "Mạch điện", "durationInFrames": 150,
     "headline": "Mạch điện", "icons": [{"name": "atom", "label": "Vật chất"}]},
    {"type": "OUTRO", "title": "Kết", "narration": "Tổng kết", "durationInFrames": 120,
     "summaryPoints": ["U=IR"], "nextLessonSuggestion": "Mạch nối tiếp"}]}
BODY = {"topic": "Ohm", "subject": "Physics", "gradeLevel": "10", "narrativeBrief": "gameshow"}

@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_KEY", "test-key")
    with TestClient(app) as client:
        yield client
    app.dependency_overrides.clear()

HEADERS = {"X-AI-Api-Key": "test-key"}
def stub(result):
    class Stub:
        async def generate(self, request):
            return result, "mock-model", {"input_tokens": 12, "output_tokens": 8, "total_tokens": 20}
    app.dependency_overrides[provider] = Stub

def test_script_generation_preserves_metadata_and_does_not_mutate_input(client):
    stub(VALID)
    r = client.post("/script/generate", json=BODY, headers=HEADERS)
    assert r.status_code == 200, r.text
    assert r.json()["result"] == VALID
    assert r.json()["inputTokens"] == 12

@pytest.mark.parametrize("mutate", [
    lambda r: r["scenes"][1].pop("latex"),
    lambda r: r["scenes"][1].update(latex=""),
    lambda r: r["scenes"][1].update(type="DATA_CHART", dataPoints=[{"label":"bad", "value":"made up"}]),
    lambda r: r.update(scenes=[]),
    lambda r: r.pop("isValidStemTopic"),
])
def test_incomplete_scientific_output_fails_closed(client, mutate):
    result = copy.deepcopy(VALID); mutate(result); stub(result)
    assert client.post("/script/generate", json=BODY, headers=HEADERS).status_code == 502

def test_guardrail_does_not_fabricate_scenes(client):
    result = {"isValidStemTopic": False, "fallbackMessage": "Invalid", "scenes": []}
    stub(result)
    r = client.post("/script/generate", json=BODY, headers=HEADERS)
    assert r.status_code == 200
    assert r.json()["result"] == result

def test_brief_validation_precedes_provider(client):
    assert client.post("/script/generate", json={**BODY, "narrativeBrief": "x" * 501}, headers=HEADERS).status_code == 422

@pytest.mark.parametrize("duration, expected", [(0,"4 ĐẾN 9"),(60,"4-5"),(90,"6-7"),(120,"8-10")])
def test_ported_narrative_guardrail_and_pacing(duration, expected):
    request = build_request("generate", ScriptInput(**BODY, targetDurationSec=duration))
    assert expected in request.prompt
    assert "gameshow" in request.prompt
    assert request.prompt.index("BƯỚC 1:") < request.prompt.index("BƯỚC 1.5:") < request.prompt.index("BƯỚC 2:")
    assert "COMPOSED" in request.prompt
    assert "STEM_QUIZ" in request.prompt

def test_guardrail_refuses_a_topic_that_needs_a_higher_grade():
    prompt = build_request("generate", ScriptInput(**BODY)).prompt
    assert "KIỂM TRA TRÌNH ĐỘ (GDPT 2018)" in prompt
    assert prompt.index("KIỂM TRA TRÌNH ĐỘ (GDPT 2018)") < prompt.index("BƯỚC 1.5:")

@pytest.mark.parametrize("action,result", [
    ("grade", {"hardSentences":[{"sentence":"Ohm","reason":"Từ mới","rewrite":"Điện trở"}],"estimatedGrade":"10","verdict":"OK"}),
    ("extract", {"concepts":[{"name":"Ohm"}]}),
    ("terms", {"issues":[]}),
    ("resegment", {"scenes":[{"type":"MATH_FORMULA","title":"Ohm","narration":"Ohm","suggestedDurationSec":5}]})])
def test_four_explicit_actions_and_legacy_action_contract(client, action, result):
    stub(result); body = {"scriptText":"Ohm", "subject":"Physics", "gradeLevel":"10"}
    for path, data in [("/script/" + action, body), ("/script/action", {**body,"action":action})]:
        response = client.post(path, json=data, headers=HEADERS)
        assert response.status_code == 200, response.text
        assert response.json()["result"] == result


def test_merged_approach_and_composed_scene_contract(client):
    result = copy.deepcopy(VALID)
    result["approachName"] = "interview"
    result["flow"] = ["hook", "explain"]
    result["scenes"][2] = {"type":"COMPOSED", "title":"Ohm", "narration":"Ohm", "durationInFrames":120,
        "frame":"split", "blocks":[{"id":"a","kind":"text","slot":"left","text":"Ohm"},
            {"id":"b","kind":"icon","slot":"right","icon":{"name":"atom"}}]}
    stub(result)
    body = {**BODY, "approach":"electron interview"}
    response = client.post("/script/generate", json=body, headers=HEADERS)
    assert response.status_code == 200, response.text
    assert response.json()["result"] == result
    prompt = build_request("generate", ScriptInput(**body)).prompt
    assert "gameshow" in prompt and "electron interview" in prompt
    # An icon outside the catalog becomes "sparkle" (as the API does for Gemini drafts); saving
    # a scene still rejects unknown icons, so nothing unknown reaches a render.
    result["scenes"][2]["blocks"][1]["icon"]["name"] = "unknown"
    replaced = client.post("/script/generate", json=body, headers=HEADERS)
    assert replaced.status_code == 200
    assert replaced.json()["result"]["scenes"][2]["blocks"][1]["icon"]["name"] == "sparkle"


def test_approach_limit_before_provider(client):
    assert client.post("/script/generate", json={**BODY,"approach":"a"*801}, headers=HEADERS).status_code == 422


def test_a_missing_scene_title_is_taken_from_the_scene_itself():
    from app.validation import fill_scene_titles
    result = {"scenes": [
        {"type": "TITLE_HERO", "title": "Định luật Ôm"},
        {"type": "DIAGRAM_EXPLAINER", "diagramTitle": "Mạch điện nối tiếp"},
        {"type": "STEM_QUIZ", "question": "R tăng thì I thế nào?"},
        {"type": "OUTRO", "title": "  "},
    ]}
    fill_scene_titles("generate", result)
    assert [s["title"] for s in result["scenes"]] == [
        "Định luật Ôm", "Mạch điện nối tiếp", "Câu hỏi", "Tổng kết"]
    untouched = {"scenes": [{"type": "OUTRO"}]}
    assert fill_scene_titles("grade", untouched) == {"scenes": [{"type": "OUTRO"}]}


def test_drafts_are_made_speakable_and_paced_without_new_content():
    from app.validation import normalize_scenes
    result = {"title": "Định luật Ôm", "scenes": [
        {"type": "TITLE_HERO", "title": "TITLE_HERO", "narration": "Xin chào", "durationInFrames": 30},
        {"type": "MATH_FORMULA", "title": "Ví dụ", "durationInFrames": 30,
         "narration": "Nếu $U = 12\\ \\text{V}$ và $I = 2\\ \\text{A}$ thì $R = \\dfrac{U}{I} = 6\\ \\Omega$.",
         "icons": [{"name": "not-an-icon"}]},
        {"type": "OUTRO", "title": "OUTRO", "narration": "Hết", "durationInFrames": 90},
    ]}
    normalize_scenes("generate", result)
    opening, example, outro = result["scenes"]
    assert opening["title"] == "Định luật Ôm" and outro["title"] == "Tổng kết"
    assert example["narration"] == "Nếu U = 12 V và I = 2 A thì R = U chia I = 6 ôm."
    assert example["durationInFrames"] == 278  # 19 words / 2.2 + 0.6 s at 30 fps
    assert outro["durationInFrames"] == 90     # already long enough, unchanged
    assert example["icons"] == [{"name": "sparkle"}]


def test_an_unknown_icon_becomes_sparkle_instead_of_refusing_the_draft(client):
    result = copy.deepcopy(VALID); result["scenes"][2]["icons"][0].update(name="unicorn"); stub(result)
    response = client.post("/script/generate", json=BODY, headers=HEADERS)
    assert response.status_code == 200
    assert response.json()["result"]["scenes"][2]["icons"][0]["name"] == "sparkle"


def test_a_refused_draft_is_retried_once_with_the_reason(client, monkeypatch):
    import app.main as main
    first = copy.deepcopy(VALID); first["scenes"][1].pop("latex")
    calls = []
    class Twice:
        async def generate(self, request):
            calls.append(request.prompt)
            return (first if len(calls) == 1 else copy.deepcopy(VALID)), "test-model", {"input_tokens": 10, "output_tokens": 5, "total_tokens": 15}
    main.app.dependency_overrides[main.provider] = lambda: Twice()
    try:
        response = client.post("/script/generate", json=BODY, headers=HEADERS)
    finally:
        main.app.dependency_overrides.pop(main.provider, None)
    assert response.status_code == 200
    assert len(calls) == 2 and "BỊ TỪ CHỐI" in calls[1] and "BỊ TỪ CHỐI" not in calls[0]
    assert response.json()["totalTokens"] == 30


def test_a_diagram_without_labels_is_refused():
    from app.validation import validate_result
    import pytest as _pytest
    from fastapi import HTTPException as _H
    result = copy.deepcopy(VALID)
    result["scenes"][1] = {"type": "DIAGRAM_EXPLAINER", "title": "Sơ đồ", "narration": "Mạch điện", "durationInFrames": 90}
    with _pytest.raises(_H):
        validate_result("generate", result)


TIMELINE = {"type": "PROCESS_TIMELINE", "title": "Quy trình", "narration": "Các bước", "durationInFrames": 150,
            "processTitle": "Đèn dung nham",
            "stages": [{"stageNumber": 1, "title": "Đun nóng", "description": "Sáp nở ra"},
                       {"stageNumber": 2, "title": "Nổi lên", "description": "Sáp nhẹ hơn"}]}

@pytest.mark.parametrize("stages", [None, [], [{"stageNumber": 1, "title": "Đun nóng", "description": "x"}],
                                    [{"stageNumber": 1, "title": "Đun", "description": "x"}, {"stageNumber": 2, "title": " ", "description": "y"}],
                                    ["Đun nóng", "Nổi lên"]])
def test_a_timeline_needs_two_titled_stages_like_the_fe(stages):
    from app.validation import validate_result
    from fastapi import HTTPException as _H
    result = copy.deepcopy(VALID)
    scene = copy.deepcopy(TIMELINE)
    if stages is None:
        scene.pop("stages")
    else:
        scene["stages"] = stages
    result["scenes"][1] = scene
    with pytest.raises(_H):
        validate_result("generate", result)


def test_a_timeline_with_two_titled_stages_passes():
    from app.validation import validate_result
    result = copy.deepcopy(VALID)
    result["scenes"][1] = copy.deepcopy(TIMELINE)
    validate_result("generate", result)


def test_a_quiz_with_a_blank_option_is_refused():
    from app.validation import validate_result
    from fastapi import HTTPException as _H
    result = copy.deepcopy(VALID)
    result["scenes"][1] = {"type": "STEM_QUIZ", "title": "Đố", "narration": "Câu hỏi", "durationInFrames": 150,
                           "question": "Vì sao sáp nổi?", "options": ["Nhẹ hơn", " "], "correctIndex": 0}
    with pytest.raises(_H):
        validate_result("generate", result)
