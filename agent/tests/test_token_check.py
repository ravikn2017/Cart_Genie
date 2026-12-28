import importlib.util
import time
from pathlib import Path

import jwt
import pytest

TOKEN_CHECK = Path(__file__).resolve().parents[2] / "mcp-refund" / "app" / "token_check.py"
SPEC = importlib.util.spec_from_file_location("mcp_refund_token_check", TOKEN_CHECK)
assert SPEC is not None and SPEC.loader is not None
token_check = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(token_check)

SECRET = "cartgenie-local-dev-jwt-secret-key-32b"


def agent_token(**overrides) -> str:
    now = int(time.time())
    claims = {
        "sub": "customer@example.com",
        "userId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "role": "AGENT",
        "aud": "refund-mcp",
        "iat": now,
        "exp": now + 300,
    }
    claims.update(overrides)
    return jwt.encode(claims, SECRET, algorithm="HS256")


@pytest.fixture(autouse=True)
def secret_env(monkeypatch) -> None:
    monkeypatch.setenv("JWT_SECRET", SECRET)


def test_valid_agent_token_is_accepted() -> None:
    claims = token_check.check_agent_token(agent_token())
    assert claims["role"] == "AGENT"
    assert claims["aud"] == "refund-mcp"


def test_missing_expired_wrong_signature_audience_and_customer_role_are_refused() -> None:
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token("")
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(agent_token(exp=int(time.time()) - 10))
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(
            jwt.encode(
                {
                    "sub": "a",
                    "role": "AGENT",
                    "aud": "refund-mcp",
                    "exp": int(time.time()) + 30,
                    "userId": "x",
                },
                "other-secret-other-secret-other!!",
                algorithm="HS256",
            )
        )
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(agent_token(aud="other"))
    with pytest.raises(token_check.TokenRefused):
        token_check.check_agent_token(agent_token(role="CUSTOMER"))
