from observability.tracing import REDACTED, chat_trace, mask_data, tracing_enabled


def test_mask_data_redacts_tokens_and_jwts() -> None:
    token = "Bearer abc.def.ghi eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.aaa.bbb"
    masked = mask_data(
        data={
            "access_token": "secret-token",
            "nested": {"Authorization": "Bearer should-hide"},
            "reply": token,
        }
    )

    assert masked["access_token"] == REDACTED
    assert masked["nested"]["Authorization"] == REDACTED
    assert "eyJ" not in masked["reply"]
    assert REDACTED in masked["reply"]


def test_tracing_stays_off_in_pytest() -> None:
    assert tracing_enabled() is False
    with chat_trace(user_id="customer", session_id="session", turn_id="turn") as config:
        assert "callbacks" not in config
