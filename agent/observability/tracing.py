"""Send chat traces to Langfuse and hide secrets before they leave the process.

`app/main.py` starts tracing at startup, wraps each chat turn in `chat_trace`,
and shuts the client down when the process stops. `record_client` uses
`mask_data` before posting a flight record.
"""

import os
import re
from contextlib import contextmanager
from typing import Any, Iterator

from config import load_env

# A JWT is three base64url parts. The mask replaces the whole token.
JWT_PATTERN = re.compile(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+")
# Keep the word Bearer. Replace only the token that follows it.
BEARER_PATTERN = re.compile(r"(?i)(bearer\s+)[A-Za-z0-9._\-]+")
# Dict keys whose values are always replaced, even when the value is not a JWT.
SECRET_KEYS = {
    "access_token",
    "authorization",
    "api_key",
    "openai_api_key",
    "langfuse_secret_key",
    "langfuse_public_key",
    "password",
    "secret",
    "token",
    "agent_recorder_key",
    "x-agent-recorder-key",
    "agent_exchange_key",
    "x-agent-exchange-key",
}
REDACTED = "[REDACTED]"

# Startup and the first chat turn both call init. The client is created only once.
_initialized = False


# Tracing stays off unless both Langfuse keys are set and the flag is not false.
def tracing_enabled() -> bool:
    load_env()
    flag = os.getenv("LANGFUSE_TRACING_ENABLED", "true").strip().lower()
    if flag in {"0", "false", "no", "off"}:
        return False
    public_key = _env_value("LANGFUSE_PUBLIC_KEY")
    secret_key = _env_value("LANGFUSE_SECRET_KEY")
    return bool(public_key and secret_key)


# Called at startup and again from chat_trace. Later calls do nothing.
def init_langfuse() -> None:
    global _initialized
    if _initialized:
        return
    load_env()
    _normalize_langfuse_env()
    if tracing_enabled():
        from langfuse import Langfuse

        # Langfuse calls these masks on trace payloads and on OpenTelemetry spans.
        Langfuse(mask=mask_data, mask_otel_spans=mask_otel_spans)
    # Marked done even when tracing is off, so a missing key is not retried every turn.
    _initialized = True


# Called when the process stops. A shutdown error is ignored so exit still finishes.
def shutdown_langfuse() -> None:
    if not tracing_enabled():
        return
    try:
        from langfuse import get_client

        get_client().shutdown()
    except Exception:
        return


# Called around each chat turn. Yields the config that compiled_graph.invoke uses.
@contextmanager
def chat_trace(*, user_id: str, session_id: str, turn_id: str) -> Iterator[dict[str, Any]]:
    init_langfuse()
    config: dict[str, Any] = {"run_name": "cartgenie-chat"}
    if not tracing_enabled():
        yield config
        return

    from langfuse import propagate_attributes
    from langfuse.langchain import CallbackHandler

    config["callbacks"] = [CallbackHandler()]
    config["metadata"] = {
        "langfuse_user_id": user_id,
        "langfuse_session_id": session_id,
        "turn_id": turn_id,
    }
    with propagate_attributes(
        trace_name="CartGenie chat",
        user_id=user_id or None,
        session_id=session_id or None,
        tags=["cartgenie", "shop-assistant"],
        metadata={"turn_id": turn_id},
    ):
        yield config


# Walks dicts, lists, and strings. Langfuse also calls this with extra keyword args.
def mask_data(*, data: Any, **_kwargs: Any) -> Any:
    if isinstance(data, dict):
        masked = {}
        for key, value in data.items():
            if str(key).lower() in SECRET_KEYS:
                masked[key] = REDACTED
            else:
                masked[key] = mask_data(data=value)
        return masked
    if isinstance(data, list):
        return [mask_data(data=item) for item in data]
    if isinstance(data, tuple):
        return tuple(mask_data(data=item) for item in data)
    if isinstance(data, str):
        return _mask_text(data)
    return data


# Called by Langfuse for span attributes. Returns None when nothing needed a change.
def mask_otel_spans(*, params: Any) -> Any:
    from langfuse.types import MaskOtelSpansResult, OtelSpanPatch

    patches = {}
    for identifier, span in params.spans.items():
        replacements = {}
        for key, value in span.attributes.items():
            if isinstance(value, str):
                masked = _mask_text(value)
                # A token field is redacted even when the value does not look like a JWT.
                if "access_token" in key.lower() or key.lower().endswith("authorization"):
                    masked = REDACTED
                if masked != value:
                    replacements[key] = masked
        if replacements:
            patches[identifier] = OtelSpanPatch(set_attributes=replacements)
    if not patches:
        return None
    return MaskOtelSpansResult(span_patches=patches)


# Replaces JWT-shaped text and the token after Bearer.
def _mask_text(value: str) -> str:
    masked = JWT_PATTERN.sub(REDACTED, value)
    return BEARER_PATTERN.sub(r"\1" + REDACTED, masked)


# .env values are sometimes quoted. Langfuse reads the process environment, so strip them.
def _normalize_langfuse_env() -> None:
    for name in ("LANGFUSE_PUBLIC_KEY", "LANGFUSE_SECRET_KEY", "LANGFUSE_BASE_URL"):
        value = _env_value(name)
        if value:
            os.environ[name] = value


# Empty, quoted, or padded values count as unset.
def _env_value(name: str) -> str:
    return os.getenv(name, "").strip().strip('"').strip("'")
