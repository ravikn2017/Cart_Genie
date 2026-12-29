"""Ask Java for a short AGENT token just before a refund is filed.

The customer JWT names who the refund is for. The exchange key proves the
assistant is asking. Java signs the token. This process never holds the
private key.
"""

from typing import Any

import httpx

from config import agent_exchange_key, java_api_base_url

TIMEOUT_SECONDS = 8.0
EXCHANGE_HEADER = "X-Agent-Exchange-Key"


# Returns a typed result. A timeout here means nothing was filed yet.
def request_agent_token(customer_token: str) -> dict[str, Any]:
    token = (customer_token or "").strip()
    if not token:
        return _refused("missing_token")
    try:
        with httpx.Client(timeout=TIMEOUT_SECONDS) as client:
            response = client.post(
                f"{java_api_base_url()}/api/v1/auth/agent-token",
                headers={
                    "Authorization": f"Bearer {token}",
                    EXCHANGE_HEADER: agent_exchange_key(),
                },
            )
    except httpx.TimeoutException:
        return _refused("token_timeout")
    except httpx.HTTPError:
        return _refused("unreachable")

    body: dict[str, Any] = {}
    try:
        parsed = response.json()
        if isinstance(parsed, dict):
            body = parsed
    except ValueError:
        body = {}

    if response.status_code == 200:
        issued = body.get("token")
        if isinstance(issued, str) and issued.strip():
            return {
                "ok": True,
                "token": issued.strip(),
                "kind": None,
                "code": None,
                "http_status": 200,
            }
        return _refused("bad_body", response.status_code)

    code = body.get("code")
    return {
        "ok": False,
        "token": None,
        "kind": "refused",
        "code": code if isinstance(code, str) else None,
        "http_status": response.status_code,
    }


def _refused(kind: str, http_status: int | None = None) -> dict[str, Any]:
    return {
        "ok": False,
        "token": None,
        "kind": kind,
        "code": None,
        "http_status": http_status,
    }
