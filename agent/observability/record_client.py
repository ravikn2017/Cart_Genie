"""Post one masked chat turn to the Java API.

`app/main.py` calls `save_flight_record` after a signed-in customer already has
the reply. A failed post is logged there and does not change the chat response.
"""

from typing import Any

import httpx

from config import agent_recorder_key, java_api_base_url
from observability.tracing import mask_data

# The chat reply is already sent. This post must not wait long if Java is down.
TIMEOUT_SECONDS = 2.0
# Java accepts the recorder only when this header matches AGENT_RECORDER_KEY.
RECORDER_HEADER = "X-Agent-Recorder-Key"


# Called after the reply. Masks again here so a caller cannot post a raw token.
def save_flight_record(record: dict[str, Any]) -> None:
    masked = mask_data(data=record)
    response = httpx.post(
        f"{java_api_base_url()}/api/v1/agent-turns",
        headers={
            RECORDER_HEADER: agent_recorder_key(),
            "Content-Type": "application/json",
        },
        json=masked,
        timeout=TIMEOUT_SECONDS,
    )
    # A non-2xx status becomes an exception. main.py catches it and keeps the reply.
    response.raise_for_status()
