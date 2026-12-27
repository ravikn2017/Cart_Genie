from typing import Any

import httpx

from config import java_api_base_url

TIMEOUT_SECONDS = 10.0


class JavaReadError(Exception):
    """Raised when a shop read fails. The message must not include tokens."""

    def __init__(self, message: str, status: int | None = None) -> None:
        super().__init__(message)
        self.status = status


def get_inventory() -> tuple[list[dict[str, Any]], int]:
    payload, status = _get("/api/v1/inventory")
    if not isinstance(payload, list):
        raise JavaReadError("Inventory response was not a list", status=status)
    return payload, status


def get_product_reviews(inventory_id: str) -> tuple[list[dict[str, Any]], int]:
    payload, status = _get(f"/api/v1/inventory/{inventory_id}/product-reviews")
    if not isinstance(payload, list):
        raise JavaReadError("Review response was not a list", status=status)
    return payload, status


def get_orders(access_token: str) -> tuple[list[dict[str, Any]], int]:
    payload, status = _get("/api/v1/orders", access_token=access_token)
    if not isinstance(payload, list):
        raise JavaReadError("Orders response was not a list", status=status)
    return payload, status


def get_refund_terms() -> tuple[dict[str, Any], int]:
    payload, status = _get("/api/v1/refund-terms")
    if not isinstance(payload, dict):
        raise JavaReadError("Refund terms response was not an object", status=status)
    return payload, status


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
        raise JavaReadError("Shop read failed", status=exc.response.status_code) from exc
    except (httpx.HTTPError, ValueError) as exc:
        raise JavaReadError("Shop read failed") from exc
