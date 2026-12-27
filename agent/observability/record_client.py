from typing import Any

import httpx

from config import agent_recorder_key, java_api_base_url
from observability.tracing import mask_data

TIMEOUT_SECONDS = 2.0
RECORDER_HEADER = "X-Agent-Recorder-Key"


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
    response.raise_for_status()
