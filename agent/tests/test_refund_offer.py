import pytest
from fastapi.testclient import TestClient

from app.main import app
from refund.checks import map_proposal_to_java, merge_proposal, validate_refund_facts
from refund.offer import build_offer, offer_reply
from tests.conftest import (
    AGENT_POLICY,
    LINE_A_ID,
    ORDER_A_ID,
    REFUND_TERMS,
    StructuredFake,
    auth_header,
    click,
    make_token,
    refund_proposal,
    structured_turn,
)
from tests.test_refund import MULTI_ITEM_ORDER, PAID_ORDER, ready_state

client = TestClient(app)
MONITOR = {"id": LINE_A_ID, "name": "Monitor", "quantity": 1, "unitPriceCents": 54900}


# Stands in for a customer message: clicks Yes on the card from the reply before it.
CLICK_YES = ("click", None)


def chat(monkeypatch, session_id: str, turns: list[tuple[str, dict | None]]) -> tuple[list[str], StructuredFake]:
    fake = StructuredFake([turn for _, turn in turns if turn is not None])
    monkeypatch.setattr("nodes.assistant.get_chat_model", lambda: fake)
    replies = []
    response = None
    for message, turn in turns:
        if turn is None:
            response = click(client, session_id, response)
        else:
            response = client.post(
                "/chat",
                json={"message": message, "session_id": session_id},
                headers=auth_header(make_token()),
            )
        assert response.status_code == 200
        replies.append(response.json()["reply"])
    return replies, fake


def keep(**overrides) -> dict:
    return refund_proposal(keep_item=True, **overrides)


def test_problem_without_the_word_refund_asks_damage_then_offers_then_files(monkeypatch, shop) -> None:
    replies, fake = chat(
        monkeypatch,
        "offer-full",
        [
            ("I had bought a mug", structured_turn("Which order do you mean?", answered=False)),
            ("The recent one", structured_turn("What do you need help with?", answered=False)),
            (
                "It is cracked, but I can repair it",
                structured_turn("Sorry.", answered=False, item_problem=True, refund_proposal=keep()),
            ),
            (
                "Just a small mark",
                structured_turn("Ok.", answered=False, refund_proposal=keep(damage_known=True)),
            ),
            (
                "The 30% please",
                structured_turn("Ok.", answered=False, refund_proposal=keep(amount_cents=360)),
            ),
            CLICK_YES,
        ],
    )

    assert not any("Please call" in reply for reply in replies)
    assert "How bad is the problem?" in replies[2]
    assert "$" not in replies[2]
    assert "$3.60 (30% of its price) back right away" in replies[3]
    assert "$6.00 (50%)" in replies[3]
    assert "store manager must approve" in replies[3]
    assert "360 cents" in fake.turns[4][0]
    assert "partial refund of 360 cents" in replies[4]
    assert "360" in replies[5]


def test_assistant_offer_then_keep_it_does_not_hand_off(monkeypatch, shop) -> None:
    replies, _ = chat(
        monkeypatch,
        "offer-keep",
        [
            ("I placed an order for a mug", structured_turn("Anything specific?", answered=False)),
            (
                "It has scratches",
                structured_turn("Return it, or keep it?", answered=False, item_problem=True),
            ),
            ("I want to keep it", structured_turn("Ok.", answered=False, refund_proposal=keep())),
        ],
    )

    assert replies[1] == "Return it, or keep it?"
    assert "How bad is the problem?" in replies[2]


def test_damage_already_described_goes_straight_to_the_offer(monkeypatch, shop) -> None:
    replies, _ = chat(
        monkeypatch,
        "offer-known",
        [
            (
                "It leaks from a crack in the base, I will keep it",
                structured_turn(
                    "Ok.", answered=False, item_problem=True, refund_proposal=keep(damage_known=True)
                ),
            )
        ],
    )
    assert "right away" in replies[0]


def test_damage_is_asked_only_once(monkeypatch, shop) -> None:
    turn = structured_turn("Ok.", answered=False, item_problem=True, refund_proposal=keep())
    replies, _ = chat(monkeypatch, "offer-once", [("Cracked, keeping it", turn), ("Not sure", turn)])
    assert "How bad" in replies[0]
    assert "right away" in replies[1]


def test_offer_is_not_replaced_by_the_stall_message(monkeypatch, shop) -> None:
    monkeypatch.setattr(
        "nodes.load_shop_context.get_refund_terms",
        lambda: {**REFUND_TERMS, "refundFollowUpLimit": 1},
    )
    turn = structured_turn("Ok.", answered=False, item_problem=True, refund_proposal=keep())
    replies, _ = chat(monkeypatch, "offer-stall", [("Cracked, keeping it", turn), ("Minor", turn)])
    assert "right away" in replies[1]


def test_declining_a_refund_leaves_the_checklist(monkeypatch, shop) -> None:
    replies, fake = chat(
        monkeypatch,
        "offer-declined",
        [
            (
                "It is cracked",
                structured_turn("Return it, or keep it?", answered=False, item_problem=True),
            ),
            (
                "I do not want any refund",
                structured_turn("Understood. Anything else?", refund_declined=True),
            ),
            ("How much is it?", structured_turn("The blue mug is 1200 cents.")),
        ],
    )
    assert replies[1] == "Understood. Anything else?"
    assert "Refund mode is on." in fake.turns[1][0]
    assert "Refund mode is on." not in fake.turns[2][0]


def test_switched_off_refunds_are_said_before_an_offer(monkeypatch, shop) -> None:
    monkeypatch.setattr(
        "refund.offer.request_agent_token",
        lambda _token: {"ok": False, "code": "AGENT_REFUNDS_OFF", "http_status": 403},
    )
    replies, _ = chat(
        monkeypatch,
        "offer-off",
        [("Cracked, keep", structured_turn("Ok.", refund_proposal=keep(damage_known=True)))],
    )
    assert "I can't file refunds in chat right now" in replies[0]
    assert "$" not in replies[0]


@pytest.mark.parametrize(
    ("auto", "maximum", "expected", "absent"),
    [
        (30, 50, "$164.70 (30% of its price) back right away", "may need"),
        (0, 50, "A store manager must approve it", "right away"),
        (50, 50, "up to $274.50 (50% of its price) back right away", "store manager"),
        (80, 50, "up to $274.50 (50% of its price) back right away", "80%"),
    ],
)
def test_offer_wording_follows_the_admin_policy(auto, maximum, expected, absent) -> None:
    policy = {**AGENT_POLICY, "autoRefundLimitPercent": auto, "maxPartialPercent": maximum}
    reply = offer_reply(MONITOR, build_offer(MONITOR, REFUND_TERMS, policy))
    assert expected in reply
    assert absent not in reply


def test_unreadable_policy_offers_the_public_maximum_without_promising_speed() -> None:
    reply = offer_reply(MONITOR, build_offer(MONITOR, REFUND_TERMS, None))
    assert "$274.50" in reply
    assert "may need to approve" in reply
    assert "right away" not in reply


def test_keeping_the_item_is_never_a_full_return() -> None:
    kept = refund_proposal(keep_item=True)
    assert map_proposal_to_java(PAID_ORDER, kept) is None
    assert validate_refund_facts(ready_state(refund_proposal=kept)) == (
        "How much of the item's price would you like back?"
    )
    unknown = refund_proposal(keep_item=None)
    assert validate_refund_facts(ready_state(refund_proposal=unknown)) == (
        "Do you want to keep the item or return it?"
    )


def test_partials_off_makes_no_offer() -> None:
    error = validate_refund_facts(
        ready_state(
            refund_policy={**REFUND_TERMS, "allowPartialRefund": False},
            refund_proposal=refund_proposal(keep_item=True),
        )
    )
    assert error == "Partial refunds are not allowed."


def test_changing_to_a_return_drops_the_partial_amount() -> None:
    merged = merge_proposal(refund_proposal(amount_cents=360), {"keep_item": False})
    assert merged["amount_cents"] is None
    assert merged["keep_item"] is False
    assert merged["order_id"] == ORDER_A_ID


def test_one_item_of_several_can_be_kept_for_a_partial() -> None:
    error = validate_refund_facts(
        ready_state(orders=[MULTI_ITEM_ORDER], refund_proposal=refund_proposal(keep_item=True))
    )
    assert error == "How much of the item's price would you like back?"
