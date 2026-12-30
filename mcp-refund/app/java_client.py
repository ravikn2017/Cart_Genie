"""Send a refund request to the Java API.

This is the last step before Java, and the only place this server uses the network.
Java makes every decision: whether the order belongs to the customer, whether the
policy allows the refund, and whether it is approved now (`AUTO_APPROVED`) or waits
for a store manager (`PENDING_APPROVAL`).
"""

import os
from typing import Any

import httpx

# Shorter than the agent's 12-second limit in refund_client.py, so this server can
# report a slow Java itself before the agent stops waiting.
TIMEOUT_SECONDS = 8.0


# Where Java runs. An unset or blank setting means the local API on port 8095.
def java_api_base_url() -> str:
    base = os.environ.get("JAVA_API_BASE_URL", "http://127.0.0.1:8095").strip()
    return (base or "http://127.0.0.1:8095").rstrip("/")


# Files the refund and returns Java's status code and JSON body. A refusal, such as 400
# or 409, is returned like any other answer. Timeouts and connection errors are raised,
# and server.py reports them as "timeout".
def post_refund_request(
    token: str,
    order_id: str,
    reason: str,
    order_item_id: str | None = None,
    amount_cents: int | None = None,
) -> tuple[int, dict[str, Any] | None]:
    # Python names become the names Java expects. The line and amount are left out for a
    # whole-order refund. The customer is not sent, because Java reads it from the token.
    payload: dict[str, Any] = {"reason": reason}
    if order_item_id:
        payload["orderItemId"] = order_item_id
    # Compare with None, so that an amount of 0 is still sent and Java can refuse it.
    if amount_cents is not None:
        payload["amountCents"] = amount_cents
    url = f"{java_api_base_url()}/api/v1/orders/{order_id}/refund-requests"
    with httpx.Client(timeout=TIMEOUT_SECONDS) as client:
        response = client.post(
            url,
            json=payload,
            headers={"Authorization": f"Bearer {token}"},
        )
    # Always return a dict, or None when the body is not JSON, such as an error page.
    body: dict[str, Any] | None
    try:
        parsed = response.json()
        body = parsed if isinstance(parsed, dict) else {"value": parsed}
    except ValueError:
        body = None
    return response.status_code, body
