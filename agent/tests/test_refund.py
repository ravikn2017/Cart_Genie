from datetime import datetime, timedelta, timezone

from fastapi.testclient import TestClient
from langchain_core.messages import HumanMessage
from langgraph.graph import END

from app.main import app
from graph.shop_graph import compiled_graph, route_after_assistant
from nodes.file_refund import file_refund
from refund.checks import validate_proposal, validate_refund_facts
from tests.conftest import (
    LINE_A_ID,
    ORDER_A_ID,
    ORDER_B_ID,
    REFUND_REASON,
    REFUND_TERMS,
    StructuredFake,
    auth_header,
    make_token,
    mug_line,
    refund_proposal,
    structured_turn,
)

client = TestClient(app)
SESSION_ID = "refund-session"
PAID_ORDER = {
    "id": ORDER_A_ID,
    "status": "PAID",
    "totalCents": 1200,
    "createdAt": "2026-12-20T00:00:00Z",
    "items": [mug_line()],
}


def post_chat(message: str, session_id: str = SESSION_ID):
    return client.post(
        "/chat",
        json={"message": message, "session_id": session_id},
        headers=auth_header(make_token()),
    )


def ready_state(**overrides) -> dict:
    state = {
        "orders": [PAID_ORDER],
        "refund_policy": REFUND_TERMS,
        "refund_proposal": refund_proposal(),
        "pending_refund": refund_proposal(),
        "refund_confirmed": True,
        "refund_ready": True,
        "messages": [HumanMessage(content="Yes")],
        "asked_for_person": False,
        "out_of_scope": False,
        "unresolved_turns": 0,
        "frustration_count": 0,
        "load_error_count": 0,
    }
    state.update(overrides)
    return state


def test_policy_question_ends_without_refund_nodes(monkeypatch, shop) -> None:
    fake = StructuredFake(["Paid orders may be refunded within 30 days."])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    result = compiled_graph.invoke(
        {
            "messages": [HumanMessage(content="What is your return policy?")],
            "access_token": make_token(),
            "customer_id": "",
            "session_id": SESSION_ID,
            "pending_refund": None,
        }
    )

    assert result["messages"][-1].content == "Paid orders may be refunded within 30 days."
    assert result.get("refund_ready") is not True
    assert result.get("refund_result") in (None, {})


def test_first_refund_turn_restates_and_does_not_file(monkeypatch, shop) -> None:
    restatement = (
        "I can file a full return of the blue mug on that order because it arrived broken. "
        "Please confirm."
    )
    fake = StructuredFake(
        [
            structured_turn(
                restatement,
                answered=False,
                refund_proposal=refund_proposal(),
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("My mug arrived broken, refund that order")

    assert response.json() == {"reply": restatement}
    assert "AUTO_APPROVED" not in response.json()["reply"]
    assert "PENDING_APPROVAL" not in response.json()["reply"]


def test_confirm_on_later_turn_files_fake_refund(monkeypatch, shop) -> None:
    restatement = "Full return of the blue mug because it arrived broken. Please confirm."
    fake = StructuredFake(
        [
            structured_turn(restatement, answered=False, refund_proposal=refund_proposal()),
            structured_turn(
                "Filing that refund.",
                refund_proposal=refund_proposal(),
                refund_confirmed=True,
            ),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("My mug arrived broken, refund that order")
    second = post_chat("Yes")

    assert first.json() == {"reply": restatement}
    reply = second.json()["reply"]
    assert "AUTO_APPROVED" in reply
    assert "No real money moved." in reply
    assert "1200" in reply


def test_other_customers_order_stops_before_file_refund(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn(
                "Please confirm a refund for that order.",
                answered=False,
                refund_proposal=refund_proposal(order_id=ORDER_B_ID),
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("Refund order 55555555-5555-5555-5555-555555555555")

    assert response.json() == {"reply": "That order is not in your loaded orders."}


def test_short_reason_unpaid_and_over_cap_become_replies(monkeypatch, shop) -> None:
    short = validate_refund_facts(
        ready_state(refund_proposal=refund_proposal(reason="too short"))
    )
    unpaid = validate_refund_facts(
        ready_state(orders=[{**PAID_ORDER, "status": "PENDING_PAYMENT"}])
    )
    over_cap = validate_refund_facts(
        ready_state(refund_proposal=refund_proposal(amount_cents=700))
    )

    assert short == "What happened, and do you want to keep the item or return it?"
    assert unpaid == "Only a paid order can be refunded."
    assert over_cap == "That amount is over the partial refund limit for this item."
    assert route_after_assistant(ready_state(refund_proposal=refund_proposal(reason="too short"))) == END
    assert route_after_assistant(
        ready_state(orders=[{**PAID_ORDER, "status": "REFUNDED"}])
    ) == END
    assert route_after_assistant(
        ready_state(refund_proposal=refund_proposal(amount_cents=700))
    ) == END


def test_confirm_over_limit_waits_for_manager(monkeypatch, shop) -> None:
    monkeypatch.setenv("FAKE_AUTO_REFUND_LIMIT_CENTS", "500")
    restatement = "Full return of the blue mug because it arrived broken. Please confirm."
    fake = StructuredFake(
        [
            structured_turn(restatement, answered=False, refund_proposal=refund_proposal()),
            structured_turn(
                "Filing that refund.",
                refund_proposal=refund_proposal(),
                refund_confirmed=True,
            ),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("My mug arrived broken, refund that order", session_id="refund-over-limit")
    second = post_chat("Yes", session_id="refund-over-limit")

    reply = second.json()["reply"]
    assert "waiting for a store manager" in reply
    assert "AUTO_APPROVED" not in reply


def test_amount_under_limit_auto_approves_and_over_limit_waits(monkeypatch) -> None:
    monkeypatch.setenv("FAKE_AUTO_REFUND_LIMIT_CENTS", "2000")
    approved = file_refund(ready_state())
    pending = file_refund(
        ready_state(
            orders=[{**PAID_ORDER, "totalCents": 5000}],
            refund_proposal=refund_proposal(),
        )
    )

    assert approved["refund_result"]["status"] == "AUTO_APPROVED"
    assert approved["refund_result"]["amount_cents"] == 1200
    assert pending["refund_result"]["status"] == "PENDING_APPROVAL"
    assert pending["refund_result"]["amount_cents"] == 5000


def test_person_request_still_hands_off() -> None:
    assert route_after_assistant(ready_state(asked_for_person=True)) == "handoff"


def test_route_sends_confirmed_valid_proposal_to_file_refund() -> None:
    assert route_after_assistant(ready_state()) == "file_refund"


def test_route_keeps_unconfirmed_proposal_at_reply() -> None:
    assert (
        route_after_assistant(
            ready_state(
                pending_refund=None,
                refund_confirmed=False,
                refund_ready=False,
                messages=[HumanMessage(content="My mug arrived broken")],
            )
        )
        == END
    )


def test_first_turn_cannot_skip_confirmation() -> None:
    error = validate_proposal(
        ready_state(
            pending_refund=None,
            refund_confirmed=True,
            messages=[HumanMessage(content="Refund it now")],
        )
    )
    assert error == "Please confirm the restated refund before I file it."


def test_window_uses_created_at() -> None:
    old = (datetime.now(timezone.utc) - timedelta(days=40)).isoformat()
    error = validate_refund_facts(ready_state(orders=[{**PAID_ORDER, "createdAt": old}]))
    assert error == "That order is outside the refund window."


def test_refund_follow_ups_do_not_use_the_general_unresolved_handoff(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("Which items do you want refunded?", answered=False),
            structured_turn("What happened with those items?", answered=False),
            structured_turn(
                "Full return because you ordered by mistake. Please confirm.",
                answered=False,
                refund_proposal=refund_proposal(),
            ),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("Can you refund this", session_id="refund-follow-ups")
    second = post_chat("Return them", session_id="refund-follow-ups")
    third = post_chat("I ordered by mistake", session_id="refund-follow-ups")

    assert "Please call" not in first.json()["reply"]
    assert "Please call" not in second.json()["reply"]
    assert third.json()["reply"] == "Full return because you ordered by mistake. Please confirm."


def test_incomplete_refund_stall_offers_then_hands_off(monkeypatch, shop) -> None:
    shop["refund_policy"]["refundFollowUpLimit"] = 2

    def fake_terms():
        return {**REFUND_TERMS, "refundFollowUpLimit": 2}

    monkeypatch.setattr("nodes.load_shop_context.get_refund_terms", fake_terms)
    fake = StructuredFake(
        [
            structured_turn("Which order should I refund?", answered=False),
            structured_turn("Which order should I refund?", answered=False),
            structured_turn("Which order should I refund?", answered=False),
            structured_turn("Which order should I refund?", answered=False),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("I want a refund", session_id="refund-limit")
    second = post_chat("Just refund something", session_id="refund-limit")
    third = post_chat("Just refund something", session_id="refund-limit")
    fourth = post_chat("Just refund something", session_id="refund-limit")

    assert "Please call" not in first.json()["reply"]
    assert "Please call" not in second.json()["reply"]
    assert third.json()["reply"] == (
        "I still need which order this is about. You can answer that, or ask to speak with a person."
    )
    assert "Please call" in fourth.json()["reply"]


def test_refund_mode_stays_on_short_item_answer(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("Which order and item should I refund?", answered=False),
            structured_turn("I can look at the camera on that order.", answered=False),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("I want a refund", session_id="refund-sticky")
    post_chat("camera", session_id="refund-sticky")

    assert "Refund mode is on." in fake.turns[1][0]


def test_frustration_during_refund_stays_in_chat(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("Which order should I refund?", answered=False, frustrated=True),
            structured_turn("Which order should I refund?", answered=False, frustrated=True),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    first = post_chat("I want a refund, this is useless", session_id="refund-frustration")
    second = post_chat("Just refund it already", session_id="refund-frustration")

    assert "Please call" not in first.json()["reply"]
    assert "Please call" not in second.json()["reply"]


def test_person_request_during_refund_hands_off(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [
            structured_turn("Which order should I refund?", answered=False),
            structured_turn("I can connect you with a person.", asked_for_person=True, answered=False),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("I want a refund", session_id="refund-person")
    second = post_chat("I want to talk to a person", session_id="refund-person")

    assert "Please call" in second.json()["reply"]


def test_file_refund_does_not_change_the_amount() -> None:
    result = file_refund(
        ready_state(refund_proposal=refund_proposal(amount_cents=400, order_item_id=LINE_A_ID))
    )
    assert result["refund_result"]["amount_cents"] == 400
