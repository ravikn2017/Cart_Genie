import pytest

from refund.offer import has_clean_record
from tests.conftest import AGENT_POLICY, CUSTOMER_A, MUG_ID, mug_line, refund_proposal, structured_turn
from tests.test_refund import MULTI_ITEM_ORDER
from tests.test_refund_offer import chat, keep


def reviews(*ratings: int, own: int | None = None) -> list[dict]:
    rows = [{"userId": f"other-{i}", "rating": rating, "comment": "ok"} for i, rating in enumerate(ratings)]
    if own is not None:
        rows.append({"userId": CUSTOMER_A, "rating": own, "comment": "mine"})
    return rows


@pytest.fixture
def filed(monkeypatch) -> list:
    calls = []

    def record(_token, _order, _reason, item=None, amount_cents=None):
        calls.append((item, amount_cents))
        body = {"status": "PENDING_APPROVAL", "amountCents": amount_cents or 1200}
        return {"ok": True, "http_status": 201, "body": body}

    monkeypatch.setattr("nodes.file_refund.file_refund_request", record)
    return calls


@pytest.fixture
def clean_mug(monkeypatch, shop) -> None:
    monkeypatch.setattr("nodes.load_shop_context.get_product_reviews", lambda _id: reviews(5, 4, 5))


BROKEN = structured_turn(
    "Ok.", answered=False, item_problem=True, refund_proposal=keep(damage_known=True)
)


def test_clean_record_suggests_a_return_and_files_it_in_full(monkeypatch, clean_mug, filed) -> None:
    replies, _ = chat(
        monkeypatch,
        "clean-return",
        [
            ("It is cracked right through, I will keep it", BROKEN),
            (
                "Ok, I will return it",
                structured_turn("Ok.", answered=False, refund_proposal=refund_proposal(keep_item=False)),
            ),
            ("Yes", structured_turn("Filing.", refund_confirmed=True)),
        ],
    )
    assert "returning it for a full refund of $12.00, once a store manager approves it" in replies[0]
    assert "ask a store manager for up to $6.00 (50% of its price)" in replies[0]
    assert "right away" not in replies[0]
    assert "whole order" in replies[1]
    assert filed == [(None, None)]


def test_clean_record_keep_files_a_partial_for_a_manager(monkeypatch, clean_mug, filed) -> None:
    replies, fake = chat(
        monkeypatch,
        "clean-keep",
        [
            ("It is cracked right through, I will keep it", BROKEN),
            ("No, I want to keep it", structured_turn("How much, up to $6.00?", answered=False, refund_proposal=keep())),
            ("360 cents", structured_turn("Ok.", answered=False, refund_proposal=keep(amount_cents=360))),
            ("Yes", structured_turn("Filing.", refund_confirmed=True)),
        ],
    )
    assert replies[1] == "How much, up to $6.00?"
    assert "Every partial amount on this item waits for a store manager" in fake.turns[1][0]
    assert "A store manager will decide this request." in replies[2]
    assert filed[0][1] == 360
    assert "waiting for a store manager" in replies[3]


def test_amount_named_first_still_hears_the_return_once(monkeypatch, clean_mug, filed) -> None:
    amount = structured_turn("Ok.", answered=False, refund_proposal=keep(amount_cents=360))
    replies, _ = chat(
        monkeypatch, "clean-amount", [("Refund 30%, I will keep it", amount), ("I will keep it, 30%", amount)]
    )
    assert "full refund of $12.00" in replies[0]
    assert "partial refund of 360 cents" in replies[1]
    assert "A store manager will decide" in replies[1]
    assert filed == []


def test_clean_item_in_a_larger_order_goes_straight_to_a_manager_partial(monkeypatch, clean_mug, filed) -> None:
    monkeypatch.setattr("nodes.load_shop_context.get_orders", lambda _token: [MULTI_ITEM_ORDER])
    replies, _ = chat(monkeypatch, "clean-multi", [("It is cracked, I will keep it", BROKEN)])
    assert "A store manager must approve it" in replies[0]
    assert "full refund" not in replies[0]
    assert "right away" not in replies[0]


def test_poor_record_keeps_the_right_away_offer(monkeypatch, shop, filed) -> None:
    monkeypatch.setattr("nodes.load_shop_context.get_product_reviews", lambda _id: reviews(5, 2, 5, 4))
    replies, _ = chat(
        monkeypatch,
        "poor",
        [
            ("It is cracked, I will keep it", BROKEN),
            ("30% is fine", structured_turn("Ok.", answered=False, refund_proposal=keep(amount_cents=360))),
            ("Yes", structured_turn("Filing.", refund_confirmed=True)),
        ],
    )
    assert "$3.60 (30% of its price) back right away" in replies[0]
    assert "store manager" not in replies[1]
    assert filed[0][1] == 360


@pytest.mark.parametrize(
    ("rows", "policy", "expected"),
    [
        (reviews(5, 5), {}, False),
        (reviews(5, 4, 4), {}, True),
        (reviews(5, 5, 5, 3), {}, False),
        (reviews(5, 5, 5, own=1), {}, True),
        (reviews(5, 5, own=5), {}, False),
        (reviews(5, 5, 5), {"cleanRecordMinReviews": 0}, False),
        (reviews(5, 5, 3), {"cleanRecordMinRating": 3}, True),
        (reviews(5, 5, 5), {"cleanRecordMinReviews": None}, False),
    ],
)
def test_clean_record_follows_the_admin_policy(rows, policy, expected) -> None:
    result = has_clean_record(mug_line(), {MUG_ID: rows}, {**AGENT_POLICY, **policy}, CUSTOMER_A)
    assert result is expected
