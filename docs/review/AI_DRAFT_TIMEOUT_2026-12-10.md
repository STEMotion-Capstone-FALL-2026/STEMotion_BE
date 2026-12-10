# AI draft timeout (10/12/2026)

Branch `fix/ai-draft-timeout-20261210`, from `origin/main` `fe42c0d`.

## Cause

A writer pasted a long idea, clicked "Xem bản nháp AI", and got "AI phản hồi quá lâu, thử lại".

- The AI service capped every provider call at 60 s (`asyncio.wait_for(..., timeout=60)`, client timeout 55 s).
- A draft is a strict JSON answer with many scenes. With a long idea, the model needed more than 60 s, so the service answered 504.
- `AiGateway` turns a 504 into `AI_TIMEOUT`.
- The validation retry in `execute(...)` could start a second call with no shared limit. The BE read timeout was 70 s, so two calls together could outlast the BE. The BE then reported the AI service as unreachable.

## Values

| Where | Before | After | Setting |
|---|---|---|---|
| One provider call, all providers (`asyncio.wait_for`) | 60 s | 110 s | `AI_PROVIDER_TIMEOUT_SEC`, 10..600 |
| Provider HTTP client (OpenAI `timeout`, Anthropic httpx) | 55 s | provider timeout − 5 (105 s) | same |
| Whole request, retry included (`execute`) | none | 170 s | `AI_REQUEST_TIMEOUT_SEC`, 10..600 |
| Retry when little time is left | always | skipped when less than 15 s is left; the refusal (502) is returned as before | – |
| BE read timeout (`app.integration.ai.timeout-seconds`, used by `AiGateway` and `AiAlignmentClient`) | 70 s | 180 s | `AI_SERVICE_TIMEOUT_SECONDS` |

The values must stay in this order: BE (180) > request (170) > provider call (110). A value that is not a whole number from 10 to 600 falls back to the default and logs a warning. Error codes and messages are unchanged. The FE has no timeout of its own for this request, so the FE is not changed.

## Files

- `services/ai/app/timeouts.py` (new): reads both settings per request.
- `services/ai/app/providers.py`: OpenAI, Gemini and Anthropic use the settings instead of 55/60.
- `services/ai/app/main.py`: `execute(...)` runs the first call and the retry under one deadline. A timeout still answers 504 "AI provider timed out".
- `src/main/java/com/stemotion/integration/config/IntegrationProperties.java`: default 180.
- `src/main/resources/application.yml`, `application-cloud.yml`: `timeout-seconds: ${AI_SERVICE_TIMEOUT_SECONDS:180}`.
- `docker-compose.hetzner.yml`: passes the two AI settings with their defaults.
- `docs/AI_SERVICE_DEPLOY.md`: the three settings in the environment table.
- `services/ai/.env.example` is **not** changed: the agent-guard pre-commit hook blocks every `.env*` file. The deploy doc lists the settings instead.

## Tests

- `services/ai/tests/test_timeouts.py` (new, 11 tests):
  - defaults and valid values;
  - invalid values (`abc`, `5`, `9999`, `12.5`, `-30`);
  - OpenAI client timeout;
  - a slow provider call answers 504;
  - the request budget covers the retry (504);
  - the retry is skipped with less than 15 s left (502 refusal, one call).
- `AiGatewayTest.readTimeoutOutlastsTheAiServiceRequestBudget`: BE default is 180.
- Existing tests are unchanged, including `TEST_ONLY_TIMEOUT` in `p6_fake_server.py` and `StemP6HttpTest` with `timeout-seconds=2`.

## Deploy

1. On the team machine: rebuild and restart the ai-service container. The new defaults apply without any env change.
2. Redeploy the BE on Render. No env change is needed. Set `AI_SERVICE_TIMEOUT_SECONDS` only to override the default.
3. A long draft can now take up to about 3 minutes before an error. The FE sets no request timeout (no `timeout:` or `AbortController` in `src` on `main`), so it waits for the answer.

## Self-check

Code commit `a29a1f7`.

| Check | Result |
|---|---|
| `pytest -q` in `services/ai` (Python 3.13 venv from `requirements.lock`) | 103 passed, 0 failed, 0 skipped |
| `mvn -q verify` in a clean worktree at `a29a1f7` (no local `.env`, as in CI) | 758 run, 0 failures, 0 errors, 17 skipped |
| `mvn -q verify` in the developer checkout | 758 run, 1 failure: `StemArtifactP5Test.P03YoutubeUnavailableAtomicNoWrite` expected 503 but got 409. The local ignored `.env`, read by spring-dotenv, configures YouTube, so the "YouTube unavailable" case cannot happen there. The same class passes on `origin/main` and on `a29a1f7` without `.env`; this change does not touch publishing. |
| `git diff origin/main --stat -- docs/deliverables src/main/resources/db` | empty |
| New `@Disabled`, `mark.skip`, `xfail` in tests | none |
| `.env*` files in the diff | none |
| `timeout=55/60` left in `services/ai/app` | none |

## Blocker

None.
