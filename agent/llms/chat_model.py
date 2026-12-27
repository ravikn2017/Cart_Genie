import os
from pathlib import Path

from dotenv import load_dotenv
from langchain_openai import ChatOpenAI

ROOT_ENV = Path(__file__).resolve().parents[2] / ".env"

_chat_model: ChatOpenAI | None = None


class MissingApiKeyError(Exception):
    """Raised when OPENAI_API_KEY is not set. The message must not include the key."""


def reset_chat_model() -> None:
    global _chat_model
    _chat_model = None


def get_chat_model() -> ChatOpenAI:
    global _chat_model
    if _chat_model is not None:
        return _chat_model

    load_dotenv(ROOT_ENV)
    api_key = os.getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        raise MissingApiKeyError("OPENAI_API_KEY is not set")

    _chat_model = ChatOpenAI(
        model=os.getenv("OPENAI_MODEL", "gpt-6-luna"),
        api_key=api_key,
        timeout=20,
        max_retries=0,
        reasoning_effort=os.getenv("OPENAI_REASONING_EFFORT", "none"),
    )
    return _chat_model
