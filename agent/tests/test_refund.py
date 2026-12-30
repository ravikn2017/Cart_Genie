from datetime import datetime, timedelta, timezone

import pytest
from fastapi.testclient import TestClient
from langchain_core.messages import HumanMessage
from langgraph.graph import END

from app.main import app
from graph.shop_graph import compiled_graph, route_after_assistant
from nodes.explain_result import explain_result
from nodes.file_refund import file_refund
from refund.checks import (
    customer_confirmed_later,
    is_confirmation_message,
    validate_proposal,
    validate_refund_facts,
)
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
        "access_token": make_token(),
        "session_id": SESSION_ID,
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

    reply = response.json()["reply"]
    assert "whole order" in reply
    assert "Blue mug" in reply
    assert "1200" in reply
    assert "Please confirm" in reply
    assert "AUTO_APPROVED" not in reply
    assert "PENDING_APPROVAL" not in reply
    assert ORDER_A_ID not in reply


def test_confirm_on_later_turn_files_refund(monkeypatch, shop) -> None:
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

    assert "Please confirm" in first.json()["reply"]
    reply = second.json()["reply"]
    assert "waiting for a store manager" in reply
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


def test_confirm_waits_for_manager_when_java_returns_pending(monkeypatch, shop) -> None:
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


def test_order_reply_uses_item_details_instead_of_ids(monkeypatch, shop) -> None:
    fake = StructuredFake(
        [f"Your recent desk chair transaction is paid: order {ORDER_A_ID}."]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("I did a recent transaction", session_id="order-label")
    reply = response.json()["reply"]

    assert ORDER_A_ID not in reply
    assert "Blue mug" in reply
    assert "that item" not in reply


def test_auto_approved_reply_hides_the_status_name() -> None:
    explained = explain_result(
        {"refund_result": {"status": "AUTO_APPROVED", "amount_cents": 12600}}
    )

    assert explained["reply"] == "The refund of 12600 cents has been returned."
    assert "AUTO_APPROVED" not in explained["reply"]
    assert "auto" not in explained["reply"].lower()


def test_file_refund_uses_java_status_and_amount(monkeypatch) -> None:
    def auto_file(*_args, **_kwargs):
        return {
            "ok": True,
            "http_status": 201,
            "body": {
                "id": "refund-auto",
                "status": "AUTO_APPROVED",
                "amountCents": 1200,
            },
        }

    monkeypatch.setattr("nodes.file_refund.file_refund_request", auto_file)
    approved = file_refund(ready_state())
    assert approved["refund_result"]["status"] == "AUTO_APPROVED"
    assert approved["refund_result"]["amount_cents"] == 1200
    assert approved["tool_calls"][0]["arguments"]["order_item_id"] == ""
    assert approved["tool_calls"][0]["arguments"]["amount_cents"] is None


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
    assert "Please confirm" in third.json()["reply"]
    assert "1200" in third.json()["reply"]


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
    assert result["tool_calls"][0]["arguments"]["amount_cents"] == 400
    assert result["tool_calls"][0]["arguments"]["order_item_id"] == LINE_A_ID


def test_pin_failure_sets_tool_constraint_and_does_not_raise(monkeypatch) -> None:
    monkeypatch.setattr(
        "nodes.file_refund.file_refund_request",
        lambda *_args, **_kwargs: {
            "ok": False,
            "kind": "tool_constraint",
            "http_status": None,
            "message": "pin",
            "body": None,
        },
    )
    result = file_refund(ready_state())
    assert result["blocked_by"] == ["tool_constraint"]
    assert "could not be filed" in result["refund_error"]


def test_timeout_does_not_claim_the_refund_failed(monkeypatch) -> None:
    monkeypatch.setattr(
        "nodes.file_refund.file_refund_request",
        lambda *_args, **_kwargs: {
            "ok": False,
            "kind": "timeout",
            "http_status": None,
            "message": "timeout",
            "body": None,
        },
    )
    result = file_refund(ready_state())
    assert result.get("blocked_by") in (None, [])
    assert result["refund_error"] == "I could not confirm whether it was filed."


def test_java_409_sets_backend_policy(monkeypatch) -> None:
    monkeypatch.setattr(
        "nodes.file_refund.file_refund_request",
        lambda *_args, **_kwargs: {
            "ok": False,
            "kind": "backend_policy",
            "http_status": 409,
            "message": "This order already has a refund request waiting",
            "body": {"message": "This order already has a refund request waiting"},
        },
    )
    result = file_refund(ready_state())
    assert result["blocked_by"] == ["backend_policy"]
    assert result["refund_error"] == (
        "I cannot file another refund on the Blue mug order. "
        "That order already has a refund waiting. "
        "An order can have only one refund."
    )


def test_java_409_already_refunded_names_the_order(monkeypatch) -> None:
    monkeypatch.setattr(
        "nodes.file_refund.file_refund_request",
        lambda *_args, **_kwargs: {
            "ok": False,
            "kind": "backend_policy",
            "http_status": 409,
            "message": "This order already has a refund",
            "body": None,
        },
    )
    result = file_refund(ready_state())
    assert result["refund_error"] == (
        "I cannot file another refund on the Blue mug order. "
        "That order already has a refund. "
        "An order can have only one refund."
    )


TV_LINE_ID = "88888888-8888-8888-8888-888888888888"
MULTI_ITEM_ORDER = {
    "id": ORDER_A_ID,
    "status": "PAID",
    "totalCents": 205000,
    "createdAt": "2026-12-20T00:00:00Z",
    "items": [
        mug_line(),
        {
            "id": TV_LINE_ID,
            "inventoryId": "99999999-9999-9999-9999-999999999999",
            "sku": "TV-55",
            "name": "TV",
            "quantity": 1,
            "unitPriceCents": 200000,
        },
    ],
}


def test_whole_order_on_several_items_does_not_ask_which_product() -> None:
    error = validate_refund_facts(
        ready_state(
            orders=[MULTI_ITEM_ORDER],
            refund_proposal=refund_proposal(order_item_id="", whole_order=True),
            messages=[HumanMessage(content="Return the whole order")],
        )
    )
    assert error is None


def test_llm_whole_order_flag_does_not_override_return_one_item() -> None:
    error = validate_refund_facts(
        ready_state(
            orders=[MULTI_ITEM_ORDER],
            refund_proposal=refund_proposal(order_item_id="", whole_order=True),
            messages=[HumanMessage(content="Return the Blue mug"), HumanMessage(content="Yes")],
        )
    )
    assert error is not None
    assert "whole order" in error


def test_return_one_item_from_several_files_nothing() -> None:
    error = validate_refund_facts(
        ready_state(
            orders=[MULTI_ITEM_ORDER],
            refund_proposal=refund_proposal(order_item_id=LINE_A_ID),
            messages=[HumanMessage(content="Return the mug")],
        )
    )
    assert error is not None
    assert "whole order" in error
    assert "part of its price" in error
    assert "person" in error
    result = file_refund(
        ready_state(
            orders=[MULTI_ITEM_ORDER],
            refund_proposal=refund_proposal(order_item_id=LINE_A_ID),
            messages=[HumanMessage(content="Yes")],
        )
    )
    assert result["refund_result"] is None


def test_return_one_unit_of_quantity_two_files_nothing() -> None:
    order = {
        **PAID_ORDER,
        "totalCents": 2400,
        "items": [mug_line(quantity=2)],
    }
    error = validate_refund_facts(
        ready_state(
            orders=[order],
            refund_proposal=refund_proposal(),
            messages=[HumanMessage(content="Return one unit")],
        )
    )
    assert error is not None
    assert "whole order" in error


def test_whole_order_maps_to_no_line_and_no_amount() -> None:
    from refund.checks import map_proposal_to_java

    mapped = map_proposal_to_java(
        MULTI_ITEM_ORDER,
        refund_proposal(order_item_id="", whole_order=True),
    )
    assert mapped == {"order_item_id": None, "amount_cents": None}


def test_partial_on_one_item_of_several_warns_before_confirm(monkeypatch, shop) -> None:
    shop_orders = [MULTI_ITEM_ORDER]

    def fake_orders(_access_token: str):
        return shop_orders

    monkeypatch.setattr("nodes.load_shop_context.get_orders", fake_orders)
    fake = StructuredFake(
        [
            structured_turn(
                "I can file a partial refund.",
                answered=False,
                refund_proposal=refund_proposal(amount_cents=400, order_item_id=LINE_A_ID),
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat("The mug is chipped, keep it and refund 400 cents", session_id="partial-multi")
    reply = response.json()["reply"]
    assert "400" in reply
    assert "no other refund is possible" in reply


def test_money_back_on_several_items_hands_off(monkeypatch, shop) -> None:
    def fake_orders(_access_token: str):
        return [MULTI_ITEM_ORDER]

    monkeypatch.setattr("nodes.load_shop_context.get_orders", fake_orders)
    fake = StructuredFake(
        [
            structured_turn(
                "I can refund both.",
                answered=False,
                refund_proposal=refund_proposal(amount_cents=400, order_item_id=LINE_A_ID),
            )
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    response = post_chat(
        "Keep the Blue mug and the TV and give money back on both",
        session_id="partial-several",
    )
    assert "Only one item" in response.json()["reply"] or "Please call" in response.json()["reply"]


def test_kill_switch_reply_keeps_the_chat_open(monkeypatch) -> None:
    started = {"child": False}

    def no_token(_customer_token: str):
        return {
            "ok": False,
            "token": None,
            "kind": "refused",
            "code": "AGENT_REFUNDS_OFF",
            "http_status": 403,
        }

    def should_not_start(*_args, **_kwargs):
        started["child"] = True
        raise AssertionError("mcp-refund must not start when the switch is off")

    monkeypatch.setattr("nodes.file_refund.request_agent_token", no_token)
    monkeypatch.setattr("nodes.file_refund.file_refund_request", should_not_start)
    result = file_refund(ready_state())
    assert started["child"] is False
    assert result["blocked_by"] == ["backend_policy"]
    assert "Please call" in result["refund_error"]
    assert SESSION_ID in result["refund_error"]
    assert "switch" not in result["refund_error"].lower()


def test_java_kill_switch_on_file_uses_the_same_reply(monkeypatch) -> None:
    monkeypatch.setattr(
        "nodes.file_refund.file_refund_request",
        lambda *_args, **_kwargs: {
            "ok": False,
            "kind": "backend_policy",
            "http_status": 403,
            "message": "Agent refunds are turned off",
            "code": "AGENT_REFUNDS_OFF",
            "body": {"code": "AGENT_REFUNDS_OFF", "message": "Agent refunds are turned off"},
        },
    )
    result = file_refund(ready_state())
    assert result["blocked_by"] == ["backend_policy"]
    assert "Please call" in result["refund_error"]


def test_token_request_failure_does_not_start_the_child(monkeypatch) -> None:
    started = {"child": False}

    def no_token(_customer_token: str):
        return {"ok": False, "token": None, "kind": "unreachable", "code": None, "http_status": None}

    def should_not_start(*_args, **_kwargs):
        started["child"] = True
        raise AssertionError("mcp-refund must not start when the token request fails")

    monkeypatch.setattr("nodes.file_refund.request_agent_token", no_token)
    monkeypatch.setattr("nodes.file_refund.file_refund_request", should_not_start)
    result = file_refund(ready_state())
    assert started["child"] is False
    assert result["refund_error"] == "The refund could not be filed."


@pytest.mark.parametrize(
    "text",
    ["Yes", "yes.", "Yes please", "Yes, go ahead", "yes please file it", "Yes, I confirm", "confirm"],
)
def test_plain_yes_confirms(text) -> None:
    assert is_confirmation_message(text)


@pytest.mark.parametrize(
    "text",
    [
        "Yes but make it 50%",
        "yes, 600 cents",
        "Yes but the TV",
        "yes make it half",
        "Yes, actually wait",
        "yes I don\u2019t want it",
        "ok but give me more",
    ],
)
def test_yes_with_a_change_never_confirms_even_if_the_model_says_so(text) -> None:
    state = ready_state(messages=[HumanMessage(content=text)], refund_confirmed=True)
    assert not is_confirmation_message(text)
    assert not customer_confirmed_later(state)
    assert route_after_assistant(state) == END
    assert file_refund(state)["refund_result"] is None


def test_ok_still_confirms_when_the_model_agrees() -> None:
    assert customer_confirmed_later(ready_state(messages=[HumanMessage(content="ok")]))


def _partial(amount: int) -> dict:
    return refund_proposal(amount_cents=amount, keep_item=True)


def _no_filing(monkeypatch) -> list:
    filed = []

    def record(_token, _order, _reason, _item=None, amount_cents=None):
        filed.append(amount_cents)
        return {"ok": True, "http_status": 201, "body": {"status": "PENDING_APPROVAL", "amountCents": amount_cents}}

    monkeypatch.setattr("nodes.file_refund.file_refund_request", record)
    return filed


def test_yes_with_a_new_amount_restates_then_files_the_new_amount(monkeypatch, shop) -> None:
    filed = _no_filing(monkeypatch)
    fake = StructuredFake(
        [
            structured_turn("Ok.", answered=False, refund_proposal=_partial(360)),
            structured_turn("Ok.", refund_proposal=_partial(600), refund_confirmed=True),
            structured_turn("Filing.", refund_confirmed=True),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("Refund 360 cents on the mug", session_id="yes-but")
    second = post_chat("Yes but make it 50%", session_id="yes-but")
    assert filed == []
    assert "600 cents" in second.json()["reply"]
    assert "Please confirm" in second.json()["reply"]

    post_chat("Yes", session_id="yes-but")
    assert filed == [600]


def test_model_change_is_restated_even_when_the_words_look_like_a_yes(monkeypatch, shop) -> None:
    filed = _no_filing(monkeypatch)
    fake = StructuredFake(
        [
            structured_turn("Ok.", answered=False, refund_proposal=_partial(360)),
            structured_turn("Ok.", refund_proposal=_partial(600), refund_confirmed=True),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("Refund 360 cents on the mug", session_id="yes-model")
    second = post_chat("Yes", session_id="yes-model")
    assert filed == []
    assert "600 cents" in second.json()["reply"]


def test_blank_item_id_on_a_one_line_order_is_not_a_change(monkeypatch, shop) -> None:
    filed = _no_filing(monkeypatch)
    fake = StructuredFake(
        [
            structured_turn("Ok.", answered=False, refund_proposal={**_partial(360), "order_item_id": ""}),
            structured_turn("Filing.", refund_proposal=_partial(360), refund_confirmed=True),
        ]
    )
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)

    post_chat("Refund 360 cents on the mug", session_id="yes-same")
    post_chat("Yes", session_id="yes-same")
    assert filed == [360]
