from nodes.bind_customer import bind_customer
from tests.conftest import CUSTOMER_A, make_token


def test_bind_customer_reads_user_id_from_token() -> None:
    result = bind_customer({"access_token": make_token(CUSTOMER_A)})
    assert result == {"customer_id": CUSTOMER_A}


def test_bind_customer_rejects_empty_token() -> None:
    result = bind_customer({"access_token": ""})
    assert result["customer_id"] == ""
