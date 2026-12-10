"""Private AI service. BE owns user authorization, durable audit and saves."""
import asyncio
import hmac
import os
import time
from fastapi import Depends, FastAPI, Header, HTTPException, UploadFile, File, Form
from starlette.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse
from .deployment import shared_key, configured, readiness
from .alignment import aligner, MAX_AUDIO_BYTES
from .models import GenerationRequest, GenerationResponse, ScriptInput, AnalysisInput, ActionInput
from .providers import GeminiProvider, OpenAIProvider, AnthropicProvider, TaskRoutedProvider
from .schemas import json_schema
from .prompting import build_request
from .validation import InvalidResult, normalize_scenes, validate_result
from . import timeouts

def require_service_key(x_ai_api_key: str = Header(default="")) -> None:
    expected = shared_key()
    if not expected:
        raise HTTPException(503, "AI service key is not configured")
    if not hmac.compare_digest(expected.encode(), x_ai_api_key.encode()):
        raise HTTPException(401, "Invalid service key")


def provider():
    if os.getenv("AI_STORYBOARD_PROVIDER", "").strip() or os.getenv("AI_REVIEW_PROVIDER", "").strip():
        return TaskRoutedProvider()
    name = os.getenv("AI_PROVIDER", "openai")
    if name == "openai":
        return OpenAIProvider()
    if name == "gemini":
        return GeminiProvider()
    if name == "anthropic":
        return AnthropicProvider()
    raise HTTPException(503, "Unsupported AI provider configuration")

app = FastAPI(title="STEMotion AI Service", version="2.0.0", docs_url=None, redoc_url=None)

@app.get("/health")
def health():
    name = os.getenv("AI_PROVIDER", "openai")
    return {"status": "UP", "provider": name,
        "configured": configured()}

@app.get("/ready", responses={503: {"description": "Configuration or Whisper preflight is not ready"}})
def ready():
    state = readiness()
    return JSONResponse(state, status_code=200 if state["status"] == "READY" else 503)

RETRYABLE = {"generate", "resegment"}
RETRY_NOTE = ("\n\nLẦN TRƯỚC KẾT QUẢ BỊ TỪ CHỐI VÌ: {reason}. Trả lại toàn bộ kết quả, điền ĐỦ mọi trường "
              "bắt buộc của từng template (ví dụ DIAGRAM_EXPLAINER cần diagramTitle và labels).")


async def execute(request, client, validate_operation=None, allow_retry=True):
    started = time.monotonic()
    # One deadline for the first call and the retry together, so the BE never waits longer
    # than AI_REQUEST_TIMEOUT_SEC.
    deadline = started + timeouts.request_timeout()
    try:
        return await asyncio.wait_for(
            attempt(request, client, validate_operation, allow_retry, started, deadline),
            timeout=max(deadline - time.monotonic(), 0))
    except HTTPException:
        raise
    except TimeoutError:
        raise HTTPException(504, "AI provider timed out") from None
    except Exception:
        raise HTTPException(502, "AI provider request failed") from None


async def attempt(request, client, validate_operation, allow_retry, started, deadline):
    result, model, usage = await client.generate(request)
    if validate_operation:
        result = normalize_scenes(validate_operation, result)
        try:
            validate_result(validate_operation, result)
        except InvalidResult as refused:
            if validate_operation not in RETRYABLE or not allow_retry:
                raise
            # Too little time left: a retry would only time out, so report the refusal itself.
            if deadline - time.monotonic() < timeouts.MIN_RETRY_SECONDS:
                raise
            # One more try, telling the model what was wrong. Both attempts' tokens count.
            retry = request.model_copy(update={"prompt": request.prompt + RETRY_NOTE.format(reason=refused.reason)})
            result, model, second = await client.generate(retry)
            usage = {key: (usage.get(key) or 0) + (second.get(key) or 0)
                     for key in ("input_tokens", "output_tokens", "total_tokens")}
            result = normalize_scenes(validate_operation, result)
            validate_result(validate_operation, result)
    def count(key):
        value = usage.get(key)
        return value if isinstance(value, int) and not isinstance(value, bool) and value >= 0 else None
    return GenerationResponse(result=result, model=model, elapsedMs=int((time.monotonic() - started) * 1000),
        inputTokens=count("input_tokens"), outputTokens=count("output_tokens"), totalTokens=count("total_tokens"))

@app.post("/internal/v1/generate", response_model=GenerationResponse, dependencies=[Depends(require_service_key)])
async def generate(request: GenerationRequest, client=Depends(provider)):
    return await execute(request, client)

@app.post("/script/generate", response_model=GenerationResponse, dependencies=[Depends(require_service_key)])
async def generate_script(request: ScriptInput, client=Depends(provider)):
    return await execute(build_request("generate", request), client, "generate", allow_retry=request.stemContext is None)

@app.post("/script/action", response_model=GenerationResponse, dependencies=[Depends(require_service_key)])
async def action(request: ActionInput, client=Depends(provider)):
    return await execute(build_request(request.action, request), client, request.action, allow_retry=request.stemContext is None)

def action_handler(operation):
    async def handler(request: AnalysisInput, client=Depends(provider)):
        return await execute(build_request(operation, request), client, operation, allow_retry=request.stemContext is None)
    return handler

for operation in ("resegment", "grade", "extract", "terms"):
    app.add_api_route("/script/" + operation, action_handler(operation), methods=["POST"],
        response_model=GenerationResponse, dependencies=[Depends(require_service_key)])


@app.post("/transcribe/align", dependencies=[Depends(require_service_key)])
async def align_audio(file: UploadFile = File(...), text: str = Form(..., min_length=1, max_length=10000),
        language: str = Form("vi", min_length=2, max_length=8), engine=Depends(aligner)):
    if not text.strip():
        raise HTTPException(422, "Known narration text is required for forced alignment")
    try:
        audio = await file.read(MAX_AUDIO_BYTES + 1)
        if not audio or len(audio) > MAX_AUDIO_BYTES:
            raise HTTPException(413, "Audio must contain 1 to 10 MiB")
        return await run_in_threadpool(engine.align, audio, text.strip(), language)
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(502, "Alignment failed") from None
    finally:
        await file.close()
