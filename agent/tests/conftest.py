import os
import tempfile
import time
from pathlib import Path
from typing import Any

import jwt
import pytest
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa

os.environ["LANGFUSE_TRACING_ENABLED"] = "false"
os.environ["LANGCHAIN_TRACING_V2"] = "false"
os.environ["LANGSMITH_TRACING"] = "false"


def _write_test_keys() -> tuple[str, str, str]:
    private = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    other = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    private_pem = private.private_bytes(
        encoding=serialization.Encoding.PEM,
        format=serialization.PrivateFormat.PKCS8,
        encryption_algorithm=serialization.NoEncryption(),
    ).decode("utf-8")
    public_pem = private.public_key().public_bytes(
        encoding=serialization.Encoding.PEM,
        format=serialization.PublicFormat.SubjectPublicKeyInfo,
    ).decode("utf-8")
    other_pem = other.private_bytes(
        encoding=serialization.Encoding.PEM,
        format=serialization.PrivateFormat.PKCS8,
        encryption_algorithm=serialization.NoEncryption(),
    ).decode("utf-8")
    folder = Path(tempfile.mkdtemp(prefix="cartgenie-jwt-"))
    public_path = folder / "jwt-public.pem"
    public_path.write_text(public_pem, encoding="utf-8")
    os.environ["JWT_PUBLIC_KEY_PATH"] = str(public_path)
    return private_pem, public_pem, other_pem


TEST_PRIVATE_PEM, TEST_PUBLIC_PEM, OTHER_PRIVATE_PEM = _write_test_keys()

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
    "unresolvedHandoffTurns": 3,
}
AGENT_POLICY = {
    **REFUND_TERMS,
    "autoRefundLimitPercent": 30,
    "cleanRecordMinReviews": 3,
    "cleanRecordMinRating": 4,
    "agentRefundsEnabled": True,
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
        "keep_item": False,
    }
    proposal.update(overrides)
    return proposal


def make_token(
    user_id: str = CUSTOMER_A,
    role: str = "CUSTOMER",
    private_key: str = TEST_PRIVATE_PEM,
    expires_in: int = 900,
    audience: str | None = None,
) -> str:
    now = int(time.time())
    claims = {
        "sub": "customer@example.com",
        "userId": user_id,
        "role": role,
        "iat": now,
        "exp": now + expires_in,
    }
    if audience:
        claims["aud"] = audience
    return jwt.encode(claims, private_key, algorithm="RS256")


def make_agent_token(
    user_id: str = CUSTOMER_A,
    private_key: str = TEST_PRIVATE_PEM,
    expires_in: int = 300,
    audience: str = "refund-mcp",
    role: str = "AGENT",
) -> str:
    return make_token(
        user_id=user_id,
        role=role,
        private_key=private_key,
        expires_in=expires_in,
        audience=audience,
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
    }
    turn.update(overrides)
    return turn


# Clicks Yes or No on the refund card from an earlier response. No model reply is used up.
def click(client, session_id: str, response, decision: str = "yes", token: str | None = None):
    return client.post(
        "/chat/refund-decision",
        json={
            "session_id": session_id,
            "confirmation_id": response.json()["confirmation"]["id"],
            "decision": decision,
        },
        headers=auth_header(token or make_token()),
    )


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


@pytest.fixture(autouse=True)
def stub_agent_token(monkeypatch) -> None:
    def fake_token(_customer_token: str) -> dict[str, Any]:
        return {
            "ok": True,
            "token": "agent-token-for-tests",
            "kind": None,
            "code": None,
            "http_status": 200,
        }

    monkeypatch.setattr("nodes.file_refund.request_agent_token", fake_token)
    monkeypatch.setattr("refund.offer.request_agent_token", fake_token)
    monkeypatch.setattr("refund.offer.get_agent_refund_policy", lambda _token: (AGENT_POLICY, 200))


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
            TEST_PUBLIC_PEM,
            algorithms=["RS256"],
        )
        return list(ORDERS_BY_CUSTOMER.get(claims["userId"], []))

    def fake_terms() -> dict[str, Any]:
        return REFUND_TERMS

    monkeypatch.setattr("nodes.load_shop_context.get_inventory", fake_inventory)
    monkeypatch.setattr("nodes.load_shop_context.get_product_reviews", fake_reviews)
    monkeypatch.setattr("nodes.load_shop_context.get_orders", fake_orders)
    monkeypatch.setattr("nodes.load_shop_context.get_refund_terms", fake_terms)
    return {"catalog": [MUG], "reviews": {MUG_ID: MUG_REVIEWS}, "refund_policy": REFUND_TERMS}
