import os
from typing import Any

import httpx

TIMEOUT_SECONDS = 8.0


def java_api_base_url() -> str:
    base = os.environ.get("JAVA_API_BASE_URL", "http://127.0.0.1:8095").strip()
    return (base or "http://127.0.0.1:8095").rstrip("/")


def post_refund_request(
    token: str,
    order_id: str,
    reason: str,
    order_item_id: str | None = None,
    amount_cents: int | None = None,
) -> tuple[int, dict[str, Any] | None]:
    payload: dict[str, Any] = {"reason": reason}
    if order_item_id:
        payload["orderItemId"] = order_item_id
    if amount_cents is not None:
        payload["amountCents"] = amount_cents
    url = f"{java_api_base_url()}/api/v1/orders/{order_id}/refund-requests"
    with httpx.Client(timeout=TIMEOUT_SECONDS) as client:
        response = client.post(
            url,
            json=payload,
            headers={"Authorization": f"Bearer {token}"},
        )
    body: dict[str, Any] | None
    try:
        parsed = response.json()
        body = parsed if isinstance(parsed, dict) else {"value": parsed}
    except ValueError:
        body = None
    return response.status_code, body
