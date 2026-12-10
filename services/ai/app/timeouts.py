"""Time budgets for provider calls, read per request.

The BE read timeout (app.integration.ai.timeout-seconds, 180 s) must stay above
AI_REQUEST_TIMEOUT_SEC (170 s), which must stay above AI_PROVIDER_TIMEOUT_SEC (110 s).
Otherwise the BE gives up first and reports the AI service as unreachable.
"""
import logging
import os

log = logging.getLogger(__name__)

PROVIDER_DEFAULT = 110
REQUEST_DEFAULT = 170
# A retry with less time than this left would only end in a timeout.
MIN_RETRY_SECONDS = 15


def _seconds(name: str, default: int) -> int:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError:
        value = None
    if value is None or not 10 <= value <= 600:
        log.warning("%s=%r is not a whole number of seconds from 10 to 600; using %s", name, raw, default)
        return default
    return value


def provider_timeout() -> int:
    """Longest wait for one provider call."""
    return _seconds("AI_PROVIDER_TIMEOUT_SEC", PROVIDER_DEFAULT)


def client_timeout() -> int:
    """HTTP timeout of the provider client, a little under provider_timeout()."""
    return provider_timeout() - 5


def request_timeout() -> int:
    """Longest wait for a whole request, the retry included."""
    return _seconds("AI_REQUEST_TIMEOUT_SEC", REQUEST_DEFAULT)
