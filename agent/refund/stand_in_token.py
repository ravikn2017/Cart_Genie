import time

import jwt

from config import jwt_secret

AGENT_AUDIENCE = "refund-mcp"
AGENT_TOKEN_SECONDS = 300


def mint_agent_token(customer_token: str) -> str:
    claims = jwt.decode(
        customer_token,
        jwt_secret(),
        algorithms=["HS256"],
        options={"require": ["exp", "sub"]},
    )
    if claims.get("role") != "CUSTOMER":
        raise ValueError("A customer token is required")
    email = claims.get("sub")
    user_id = claims.get("userId")
    if not isinstance(email, str) or not email.strip():
        raise ValueError("Customer token is missing sub")
    if not isinstance(user_id, str) or not user_id.strip():
        raise ValueError("Customer token is missing userId")
    now = int(time.time())
    return jwt.encode(
        {
            "sub": email.strip(),
            "userId": user_id.strip(),
            "role": "AGENT",
            "aud": AGENT_AUDIENCE,
            "iat": now,
            "exp": now + AGENT_TOKEN_SECONDS,
        },
        jwt_secret(),
        algorithm="HS256",
    )
