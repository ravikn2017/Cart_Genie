import time

import jwt
import pytest

from config import DEFAULT_JWT_SECRET
from refund.stand_in_token import mint_agent_token
from tests.conftest import CUSTOMER_A, make_token


def test_stand_in_token_copies_customer_claims() -> None:
    customer = make_token()
    agent = mint_agent_token(customer)
    claims = jwt.decode(
        agent,
        DEFAULT_JWT_SECRET,
        algorithms=["HS256"],
        audience="refund-mcp",
    )

    assert claims["sub"] == "customer@example.com"
    assert claims["userId"] == CUSTOMER_A
    assert claims["role"] == "AGENT"
    assert claims["aud"] == "refund-mcp"
    assert claims["exp"] - claims["iat"] == 300
    assert claims["exp"] > int(time.time())


def test_stand_in_token_rejects_a_non_customer_token() -> None:
    with pytest.raises(ValueError):
        mint_agent_token(make_token(role="ADMIN"))
