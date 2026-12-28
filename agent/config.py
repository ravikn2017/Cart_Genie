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

# Local default. Java must use the same JWT_SECRET, or tokens will not verify.
DEFAULT_JWT_SECRET = "cartgenie-local-dev-jwt-secret-key-32b"
DEFAULT_JAVA_API_BASE_URL = "http://127.0.0.1:8095"
# 30 minutes with no chat ends the in-memory session.
DEFAULT_SESSION_IDLE_SECONDS = 1800
DEFAULT_SUPPORT_PHONE = "1-800-555-0199"
# The assistant sends only this many recent messages to the model.
MAX_MODEL_MESSAGES = 20
# After this many unanswered turns, the graph hands off to a person.
UNRESOLVED_HANDOFF_TURNS = 3
# Two frustrated turns in a row hand off.
FRUSTRATION_HANDOFF_COUNT = 2
# Two shop-load failures hand off.
LOAD_ERROR_HANDOFF_COUNT = 2


# Loads `.env` into the process. Later calls are cheap. Missing file is ignored.
def load_env() -> None:
    load_dotenv(ROOT_ENV)


# Used to verify the customer token and to sign the short AGENT token.
def jwt_secret() -> str:
    load_env()
    secret = os.getenv("JWT_SECRET", DEFAULT_JWT_SECRET).strip()
    return secret or DEFAULT_JWT_SECRET


# Java API address. Trailing slash is removed so paths can start with /.
def java_api_base_url() -> str:
    load_env()
    base = os.getenv("JAVA_API_BASE_URL", DEFAULT_JAVA_API_BASE_URL).strip()
    return (base or DEFAULT_JAVA_API_BASE_URL).rstrip("/")


# Sent as X-Agent-Recorder-Key when posting a flight record. Empty if unset.
def agent_recorder_key() -> str:
    load_env()
    return os.getenv("AGENT_RECORDER_KEY", "").strip().strip('"').strip("'")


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
