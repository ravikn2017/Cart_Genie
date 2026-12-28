"""Build the chat model once and reuse it for every assistant turn.

`nodes/assistant.py` calls `get_chat_model`. Tests call `reset_chat_model` so a
missing key or a changed env value is read again.
"""

import os
from pathlib import Path

from dotenv import load_dotenv
from langchain_openai import ChatOpenAI

# This file is agent/llms/chat_model.py. Two parents up is the repo root.
ROOT_ENV = Path(__file__).resolve().parents[2] / ".env"

# Kept after the first successful build. Later turns reuse the same client.
_chat_model: ChatOpenAI | None = None


class MissingApiKeyError(Exception):
    """Raised when OPENAI_API_KEY is not set. The message must not include the key."""


# Called by tests. The next get_chat_model call builds the client again.
def reset_chat_model() -> None:
    global _chat_model
    _chat_model = None


# Called on each assistant turn. The first call reads .env and builds the client.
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
        # A slow reply fails the turn. Retries are off so the chat does not wait twice.
        timeout=20,
        max_retries=0,
        reasoning_effort=os.getenv("OPENAI_REASONING_EFFORT", "none"),
    )
    return _chat_model
