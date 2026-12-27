import os
from pathlib import Path

from dotenv import load_dotenv

ROOT_ENV = Path(__file__).resolve().parents[1] / ".env"

DEFAULT_JWT_SECRET = "cartgenie-local-dev-jwt-secret-key-32b"
DEFAULT_JAVA_API_BASE_URL = "http://127.0.0.1:8095"
DEFAULT_SESSION_IDLE_SECONDS = 1800
DEFAULT_SUPPORT_PHONE = "1-800-555-0199"
DEFAULT_FAKE_AUTO_REFUND_LIMIT_CENTS = 2000
MAX_MODEL_MESSAGES = 20
UNRESOLVED_HANDOFF_TURNS = 3
FRUSTRATION_HANDOFF_COUNT = 2
LOAD_ERROR_HANDOFF_COUNT = 2


def load_env() -> None:
    load_dotenv(ROOT_ENV)


def jwt_secret() -> str:
    load_env()
    secret = os.getenv("JWT_SECRET", DEFAULT_JWT_SECRET).strip()
    return secret or DEFAULT_JWT_SECRET


def java_api_base_url() -> str:
    load_env()
    base = os.getenv("JAVA_API_BASE_URL", DEFAULT_JAVA_API_BASE_URL).strip()
    return (base or DEFAULT_JAVA_API_BASE_URL).rstrip("/")


def agent_recorder_key() -> str:
    load_env()
    return os.getenv("AGENT_RECORDER_KEY", "").strip().strip('"').strip("'")


def session_idle_seconds() -> int:
    load_env()
    raw = os.getenv("SESSION_IDLE_SECONDS", str(DEFAULT_SESSION_IDLE_SECONDS)).strip()
    try:
        value = int(raw)
    except ValueError:
        return DEFAULT_SESSION_IDLE_SECONDS
    return value if value > 0 else DEFAULT_SESSION_IDLE_SECONDS


def support_phone() -> str:
    load_env()
    phone = os.getenv("SUPPORT_PHONE", DEFAULT_SUPPORT_PHONE).strip()
    return phone or DEFAULT_SUPPORT_PHONE


def fake_auto_refund_limit_cents() -> int:
    load_env()
    raw = os.getenv(
        "FAKE_AUTO_REFUND_LIMIT_CENTS",
        str(DEFAULT_FAKE_AUTO_REFUND_LIMIT_CENTS),
    ).strip()
    try:
        value = int(raw)
    except ValueError:
        return DEFAULT_FAKE_AUTO_REFUND_LIMIT_CENTS
    return value if value > 0 else DEFAULT_FAKE_AUTO_REFUND_LIMIT_CENTS
