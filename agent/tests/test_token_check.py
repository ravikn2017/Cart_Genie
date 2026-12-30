import importlib.util
import time
from pathlib import Path

import jwt
import pytest

from tests.conftest import OTHER_PRIVATE_PEM, TEST_PRIVATE_PEM, make_agent_token, make_token

TOKEN_CHECK = Path(__file__).resolve().parents[2] / "mcp-refund" / "app" / "token_check.py"
SPEC = importlib.util.spec_from_file_location("mcp_refund_token_check", TOKEN_CHECK)
assert SPEC is not None and SPEC.loader is not None
token_check = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(token_check)


def test_valid_agent_token_is_accepted() -> None:
    claims = token_check.check_agent_token(make_agent_token())
    assert claims["role"] == "AGENT"
    assert claims["aud"] == "refund-mcp"


def test_missing_expired_wrong_signature_audience_and_customer_role_are_refused() -> None:
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token("")
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(make_agent_token(expires_in=-10))
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(make_agent_token(private_key=OTHER_PRIVATE_PEM))
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(make_agent_token(audience="other"))
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(make_token())
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(make_agent_token(role="CUSTOMER"))


def test_hs256_token_is_refused() -> None:
    now = int(time.time())
    token = jwt.encode(
        {
            "sub": "customer@example.com",
            "userId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
            "role": "AGENT",
            "aud": "refund-mcp",
            "iat": now,
            "exp": now + 300,
        },
        "cartgenie-local-dev-jwt-secret-key-32b",
        algorithm="HS256",
    )
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(token)


def test_tampered_role_is_refused() -> None:
    token = make_agent_token()
    header, payload, signature = token.split(".")
    tampered = f"{header}.{payload[:-2]}aa.{signature}"
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(tampered)
    assert TEST_PRIVATE_PEM.startswith("-----BEGIN")
