"""Read shop data from the Java API.

`load_shop_context` calls these functions on every signed-in turn. Catalog,
reviews, and refund terms are public reads. Orders use the customer's access
token so Java returns only that customer's orders. Refund filing is not done
here. That goes through the refund MCP server.
"""

from typing import Any

import httpx

from config import java_api_base_url

# A slow Java call fails the shop load. The assistant then replies without the model.
TIMEOUT_SECONDS = 10.0


class JavaReadError(Exception):
    """Raised when a shop read fails. The message must not include tokens."""

    def __init__(self, message: str, status: int | None = None) -> None:
        super().__init__(message)
        # load_shop_context records this status on the flight record.
        self.status = status


# Public catalog. No token. Each row is one product the assistant may talk about.
def get_inventory() -> tuple[list[dict[str, Any]], int]:
    payload, status = _get("/api/v1/inventory")
    if not isinstance(payload, list):
        raise JavaReadError("Inventory response was not a list", status=status)
    return payload, status


# Public reviews for one product. load_shop_context calls this once per catalog row.
def get_product_reviews(inventory_id: str) -> tuple[list[dict[str, Any]], int]:
    payload, status = _get(f"/api/v1/inventory/{inventory_id}/product-reviews")
    if not isinstance(payload, list):
        raise JavaReadError("Review response was not a list", status=status)
    return payload, status


# This customer's orders. The Bearer token is the customer's login JWT, not the AGENT token.
def get_orders(access_token: str) -> tuple[list[dict[str, Any]], int]:
    payload, status = _get("/api/v1/orders", access_token=access_token)
    if not isinstance(payload, list):
        raise JavaReadError("Orders response was not a list", status=status)
    return payload, status


# Refund window, partial-refund rules, and follow-up limits. No token.
def get_refund_terms() -> tuple[dict[str, Any], int]:
    payload, status = _get("/api/v1/refund-terms")
    if not isinstance(payload, dict):
        raise JavaReadError("Refund terms response was not an object", status=status)
    return payload, status


# Full refund policy, including the auto-refund limit. Needs the short AGENT token.
def get_agent_refund_policy(agent_token: str) -> tuple[dict[str, Any], int]:
    payload, status = _get("/api/v1/agent/refund-policy", access_token=agent_token)
    if not isinstance(payload, dict):
        raise JavaReadError("Agent refund policy response was not an object", status=status)
    return payload, status


# Shared GET. Returns the JSON body and the HTTP status. Failures become JavaReadError.
def _get(path: str, access_token: str | None = None) -> tuple[Any, int]:
    headers = {}
    if access_token:
        headers["Authorization"] = f"Bearer {access_token}"
    try:
        response = httpx.get(
            f"{java_api_base_url()}{path}",
            headers=headers,
            timeout=TIMEOUT_SECONDS,
        )
        status = response.status_code
        response.raise_for_status()
        return response.json(), status
    except httpx.HTTPStatusError as exc:
        # Keep the status. Drop the response body so a token cannot leak into the error.
        raise JavaReadError("Shop read failed", status=exc.response.status_code) from exc
    except (httpx.HTTPError, ValueError) as exc:
        raise JavaReadError("Shop read failed") from exc
