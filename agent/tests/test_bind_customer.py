import time

import jwt

from nodes.bind_customer import bind_customer, customer_id_from_token
from tests.conftest import CUSTOMER_A, OTHER_PRIVATE_PEM, make_agent_token, make_token


def test_bind_customer_reads_user_id_from_token() -> None:
    result = bind_customer({"access_token": make_token(CUSTOMER_A)})
    assert result == {"customer_id": CUSTOMER_A}


def test_bind_customer_rejects_empty_token() -> None:
    result = bind_customer({"access_token": ""})
    assert result["customer_id"] == ""


def test_bind_customer_rejects_hs256_other_key_and_agent_token() -> None:
    now = int(time.time())
    hs256 = jwt.encode(
        {
            "sub": "customer@example.com",
            "userId": CUSTOMER_A,
            "role": "CUSTOMER",
            "iat": now,
            "exp": now + 900,
        },
        "cartgenie-local-dev-jwt-secret-key-32b",
        algorithm="HS256",
    )
    assert customer_id_from_token(hs256) == ""
    assert customer_id_from_token(make_token(private_key=OTHER_PRIVATE_PEM)) == ""
    assert customer_id_from_token(make_agent_token()) == ""
