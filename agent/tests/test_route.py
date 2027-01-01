from langgraph.graph import END

from graph.shop_graph import route_after_assistant, route_after_load


def test_person_request_hands_off() -> None:
    assert route_after_assistant({"asked_for_person": True}) == "handoff"


def test_out_of_scope_hands_off() -> None:
    assert route_after_assistant({"out_of_scope": True}) == "handoff"


def test_unresolved_after_two_replies_hands_off_on_third() -> None:
    assert route_after_assistant({"unresolved_turns": 2, "answered": False}) == END
    assert route_after_assistant({"unresolved_turns": 3, "answered": False}) == "handoff"


def test_admin_policy_moves_the_unresolved_limit() -> None:
    def route(turns: int, limit) -> str:
        return route_after_assistant(
            {"unresolved_turns": turns, "refund_policy": {"unresolvedHandoffTurns": limit}}
        )

    assert route(4, 5) == END
    assert route(5, 5) == "handoff"
    assert route(2, 2) == "handoff"
    # Out of range or broken values fall back to 3.
    for bad in (1, 6, None, "x"):
        assert route(2, bad) == END
        assert route(3, bad) == "handoff"


def test_one_vague_question_does_not_hand_off() -> None:
    assert route_after_assistant(
        {
            "answered": False,
            "asked_for_person": False,
            "frustrated": False,
            "out_of_scope": False,
            "unresolved_turns": 1,
            "frustration_count": 0,
            "load_error_count": 0,
        }
    ) == END


def test_frustration_twice_in_a_row_hands_off() -> None:
    assert route_after_assistant({"frustrated": True, "frustration_count": 1}) == END
    assert route_after_assistant({"frustrated": True, "frustration_count": 2}) == "handoff"


def test_second_load_error_hands_off() -> None:
    assert route_after_assistant({"load_error": True, "load_error_count": 1}) == END
    assert route_after_assistant({"load_error": True, "load_error_count": 2}) == "handoff"


def test_answered_catalog_question_ends_without_handoff() -> None:
    assert route_after_assistant(
        {
            "answered": True,
            "asked_for_person": False,
            "frustrated": False,
            "out_of_scope": False,
            "unresolved_turns": 0,
            "frustration_count": 0,
            "load_error_count": 0,
        }
    ) == END


def test_only_a_yes_click_with_shop_data_reaches_file_refund() -> None:
    assert route_after_load({"refund_decision": "yes"}) == "file_refund"
    assert route_after_load({"refund_decision": "yes", "load_error": True}) == "assistant"
    assert route_after_load({"refund_decision": ""}) == "assistant"
    # Flags the model could once set no longer lead anywhere.
    assert route_after_load({"refund_confirmed": True, "refund_ready": True}) == "assistant"
    assert route_after_assistant({"refund_confirmed": True, "refund_ready": True}) == END


def test_refund_stall_hands_off_only_after_the_offer() -> None:
    assert route_after_assistant({"refund_mode": True, "refund_stall_count": 5}) == END
    assert route_after_assistant({"refund_mode": True, "refund_stall_handoff": True}) == "handoff"


def test_refund_mode_skips_unresolved_and_frustration_handoff() -> None:
    assert (
        route_after_assistant(
            {
                "refund_mode": True,
                "unresolved_turns": 3,
                "frustration_count": 2,
                "out_of_scope": True,
            }
        )
        == END
    )


def test_refund_restatement_does_not_hand_off_at_limit() -> None:
    assert (
        route_after_assistant(
            {
                "refund_mode": True,
                "refund_stall_count": 5,
                "refund_policy": {"refundFollowUpLimit": 5},
                "pending_refund": {"order_id": "44444444-4444-4444-4444-444444444444"},
            }
        )
        == END
    )
