"""Read shop-assistant settings from the repo `.env` file.

Other agent modules call these functions when they need a secret, a URL, or a
limit. Values are read on each call, so a test can change the environment
without restarting the process.
"""

import os
from pathlib import Path

from dotenv import load_dotenv

# This file is agent/config.py. One parent up is the repo root.
ROOT_ENV = Path(__file__).resolve().parents[1] / ".env"

DEFAULT_JAVA_API_BASE_URL = "http://127.0.0.1:8095"
# 30 minutes with no chat ends the in-memory session.
DEFAULT_SESSION_IDLE_SECONDS = 1800
DEFAULT_SUPPORT_PHONE = "1-800-555-0199"
# The assistant sends only this many recent messages to the model.
MAX_MODEL_MESSAGES = 20
# Unanswered turns in a row before a handoff. The admin policy sets the live value.
# This default is used when the policy could not be read or the value is out of range.
UNRESOLVED_HANDOFF_TURNS = 3
MIN_UNRESOLVED_HANDOFF_TURNS = 2
MAX_UNRESOLVED_HANDOFF_TURNS = 5
# Two frustrated turns in a row hand off.
FRUSTRATION_HANDOFF_COUNT = 2
# Two shop-load failures hand off.
LOAD_ERROR_HANDOFF_COUNT = 2


# Loads `.env` into the process. Later calls are cheap. Missing file is ignored.
def load_env() -> None:
    load_dotenv(ROOT_ENV)


# Full path to the public key. The agent can check a token. It cannot sign one.
def jwt_public_key_path() -> str:
    load_env()
    return os.getenv("JWT_PUBLIC_KEY_PATH", "").strip().strip('"').strip("'")


# PEM text of the public key. A missing path or file stops the caller.
def jwt_public_key() -> str:
    path = jwt_public_key_path()
    if not path:
        raise RuntimeError("JWT_PUBLIC_KEY_PATH is required")
    file = Path(path)
    if not file.is_file():
        raise RuntimeError(f"JWT_PUBLIC_KEY_PATH file is missing: {file}")
    return file.read_text(encoding="utf-8")


# Stops startup when the public key is missing. Chat cannot check a login without it.
def require_jwt_public_key() -> None:
    jwt_public_key()


# Java API address. Trailing slash is removed so paths can start with /.
def java_api_base_url() -> str:
    load_env()
    base = os.getenv("JAVA_API_BASE_URL", DEFAULT_JAVA_API_BASE_URL).strip()
    return (base or DEFAULT_JAVA_API_BASE_URL).rstrip("/")


# Sent as X-Agent-Recorder-Key when posting a flight record. Empty if unset.
def agent_recorder_key() -> str:
    load_env()
    return os.getenv("AGENT_RECORDER_KEY", "").strip().strip('"').strip("'")


# Sent as X-Agent-Exchange-Key when asking Java for an AGENT token. Empty if unset.
def agent_exchange_key() -> str:
    load_env()
    return os.getenv("AGENT_EXCHANGE_KEY", "").strip().strip('"').strip("'")


# Idle limit for session_store. A bad or non-positive value falls back to 30 minutes.
def session_idle_seconds() -> int:
    load_env()
    raw = os.getenv("SESSION_IDLE_SECONDS", str(DEFAULT_SESSION_IDLE_SECONDS)).strip()
    try:
        value = int(raw)
    except ValueError:
        return DEFAULT_SESSION_IDLE_SECONDS
    return value if value > 0 else DEFAULT_SESSION_IDLE_SECONDS


# Number the handoff reply tells the customer to call.
def support_phone() -> str:
    load_env()
    phone = os.getenv("SUPPORT_PHONE", DEFAULT_SUPPORT_PHONE).strip()
    return phone or DEFAULT_SUPPORT_PHONE
