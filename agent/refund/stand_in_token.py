"""Mint a short AGENT token so the assistant can file a refund.

`file_refund` calls `mint_agent_token` with the customer's access token.
The refund MCP server accepts only this AGENT token. A customer token cannot
file a refund by itself. AGENT is not a stored shop role.
"""

import time

import jwt

from config import jwt_secret

# The refund MCP server checks this audience. A token for any other audience is refused.
AGENT_AUDIENCE = "refund-mcp"
# Five minutes is enough to file one refund. The token is not saved.
AGENT_TOKEN_SECONDS = 300


# Called just before the refund is filed. Raises if the customer token is not a current customer.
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
    # Copy the customer identity. Change the role and audience so Java treats this as the assistant.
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
