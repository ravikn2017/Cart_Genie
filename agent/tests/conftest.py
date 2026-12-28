import os
import time
from typing import Any

import jwt
import pytest

os.environ["LANGFUSE_TRACING_ENABLED"] = "false"
os.environ["LANGCHAIN_TRACING_V2"] = "false"
os.environ["LANGSMITH_TRACING"] = "false"

from config import DEFAULT_JWT_SECRET
from nodes.assistant import AssistantTurn
from state import session_store

CUSTOMER_A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
CUSTOMER_B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
MUG_ID = "11111111-1111-1111-1111-111111111111"
ORDER_A_ID = "44444444-4444-4444-4444-444444444444"
ORDER_B_ID = "55555555-5555-5555-5555-555555555555"
LINE_A_ID = "66666666-6666-6666-6666-666666666666"
LINE_B_ID = "77777777-7777-7777-7777-777777777777"
RECENT_CREATED_AT = "2026-12-20T00:00:00Z"
REFUND_REASON = "The mug arrived broken and the glaze is cracked."

MUG = {
    "id": MUG_ID,
    "sku": "MUG-BLUE",
    "name": "Blue mug",
    "description": "A blue ceramic mug",
    "priceCents": 1200,
    "stockQuantity": 4,
}

MUG_REVIEWS = [
    {
        "id": "22222222-2222-2222-2222-222222222222",
        "inventoryId": MUG_ID,
        "rating": 5,
        "comment": "Keeps coffee hot.",
    },
    {
        "id": "33333333-3333-3333-3333-333333333333",
        "inventoryId": MUG_ID,
        "rating": 3,
        "comment": "Handle is small.",
    },
]

REFUND_TERMS = {
    "refundWindowDays": 30,
    "allowPartialRefund": True,
    "maxPartialPercent": 50,
    "customerTerms": "Paid orders may be refunded within 30 days. Partial refunds are allowed up to 50 percent.",
    "refundFollowUpLimit": 5,
    "orderFollowUpLimit": 5,
}

def mug_line(line_id: str = LINE_A_ID, quantity: int = 1) -> dict:
    return {
        "id": line_id,
        "inventoryId": MUG_ID,
        "sku": "MUG-BLUE",
        "name": "Blue mug",
        "quantity": quantity,
        "unitPriceCents": 1200,
    }


ORDERS_BY_CUSTOMER = {
    CUSTOMER_A: [
        {
            "id": ORDER_A_ID,
            "userId": CUSTOMER_A,
            "status": "PAID",
            "totalCents": 1200,
            "createdAt": RECENT_CREATED_AT,
            "items": [mug_line()],
        }
    ],
    CUSTOMER_B: [
        {
            "id": ORDER_B_ID,
            "userId": CUSTOMER_B,
            "status": "PAID",
            "totalCents": 2400,
            "createdAt": RECENT_CREATED_AT,
            "items": [mug_line(LINE_B_ID, quantity=2)],
        }
    ],
}


def refund_proposal(**overrides) -> dict:
    proposal = {
        "order_id": ORDER_A_ID,
        "order_item_id": LINE_A_ID,
        "amount_cents": None,
        "reason": REFUND_REASON,
        "whole_order": False,
    }
    proposal.update(overrides)
    return proposal


def make_token(
    user_id: str = CUSTOMER_A,
    role: str = "CUSTOMER",
    secret: str = DEFAULT_JWT_SECRET,
    expires_in: int = 900,
) -> str:
    now = int(time.time())
    return jwt.encode(
        {
            "sub": "customer@example.com",
            "userId": user_id,
            "role": role,
            "iat": now,
            "exp": now + expires_in,
        },
        secret,
        algorithm="HS256",
    )


def auth_header(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def structured_turn(reply: str, **overrides) -> dict:
    turn = {
        "reply": reply,
        "answered": True,
        "asked_for_person": False,
        "frustrated": False,
        "out_of_scope": False,
        "need_summary": reply,
        "refund_proposal": None,
        "refund_confirmed": False,
    }
    turn.update(overrides)
    return turn


class StructuredFake:
    def __init__(self, replies: list) -> None:
        self.replies = list(replies)
        self.seen: list[str] = []
        self.turns: list[list[str]] = []
        self.called = False

    def with_structured_output(self, _schema):
        return self

    def invoke(self, messages, *args, **kwargs):
        self.called = True
        texts = [message.content for message in messages if isinstance(message.content, str)]
        self.seen.extend(texts)
        self.turns.append(texts)
        item = self.replies.pop(0)
        payload = structured_turn(item) if isinstance(item, str) else item
        return AssistantTurn.model_validate(payload)


@pytest.fixture(autouse=True)
def clear_sessions() -> None:
    session_store.reset()
    yield
    session_store.reset()


@pytest.fixture(autouse=True)
def skip_record_save(monkeypatch) -> None:
    monkeypatch.setattr("app.main.save_flight_record", lambda record: None)


@pytest.fixture(autouse=True)
def stub_refund_client(monkeypatch) -> None:
    def fake_file(
        agent_token: str,
        order_id: str,
        reason: str,
        order_item_id: str | None = None,
        amount_cents: int | None = None,
    ) -> dict[str, Any]:
        amount = 1200 if amount_cents is None else int(amount_cents)
        body = {
            "id": "99999999-9999-9999-9999-999999999999",
            "status": "PENDING_APPROVAL",
            "amountCents": amount,
        }
        return {
            "ok": True,
            "kind": None,
            "message": "",
            "http_status": 201,
            "status": "PENDING_APPROVAL",
            "refund_id": body["id"],
            "amount_cents": amount,
            "body": body,
        }

    monkeypatch.setattr("nodes.file_refund.file_refund_request", fake_file)


@pytest.fixture
def shop(monkeypatch) -> dict[str, Any]:
    def fake_inventory() -> list[dict[str, Any]]:
        return [MUG]

    def fake_reviews(inventory_id: str) -> list[dict[str, Any]]:
        if inventory_id == MUG_ID:
            return MUG_REVIEWS
        return []

    def fake_orders(access_token: str) -> list[dict[str, Any]]:
        claims = jwt.decode(
            access_token,
            DEFAULT_JWT_SECRET,
            algorithms=["HS256"],
        )
        return list(ORDERS_BY_CUSTOMER.get(claims["userId"], []))

    def fake_terms() -> dict[str, Any]:
        return REFUND_TERMS

    monkeypatch.setattr("nodes.load_shop_context.get_inventory", fake_inventory)
    monkeypatch.setattr("nodes.load_shop_context.get_product_reviews", fake_reviews)
    monkeypatch.setattr("nodes.load_shop_context.get_orders", fake_orders)
    monkeypatch.setattr("nodes.load_shop_context.get_refund_terms", fake_terms)
    return {"catalog": [MUG], "reviews": {MUG_ID: MUG_REVIEWS}, "refund_policy": REFUND_TERMS}
