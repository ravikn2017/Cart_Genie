"""Read the customer id from the access token before any shop data is loaded.

The graph runs `bind_customer` first. `app/main.py` also calls
`customer_id_from_token` so the session is loaded only for a signed-in customer.
"""

import jwt
from langchain_core.messages import AIMessage

from config import jwt_public_key
from state.agent_state import AgentState

# Shown when the token is missing, expired, not a customer, or has no user id.
SIGN_IN_REPLY = "Please sign in to use the shop assistant."


# Called by main.py for chat and end-session. Returns "" when the token is not a customer.
def customer_id_from_token(token: str) -> str:
    return _customer_id_from_token(token)


# First graph node. A missing customer writes the sign-in reply and leaves customer_id empty.
def bind_customer(state: AgentState) -> dict:
    customer_id = customer_id_from_token(state.get("access_token") or "")
    if not customer_id:
        return {
            "customer_id": "",
            "messages": [AIMessage(content=SIGN_IN_REPLY)],
        }
    return {"customer_id": customer_id}


# Accepts only a current RS256 customer token. Any other token is treated as signed out.
def _customer_id_from_token(token: str) -> str:
    if not token:
        return ""
    try:
        claims = jwt.decode(
            token,
            jwt_public_key(),
            algorithms=["RS256"],
            options={"require": ["exp"]},
        )
    except (jwt.PyJWTError, RuntimeError, OSError):
        return ""

    # Admin and store-manager tokens are valid for the shop API. This assistant is for customers.
    if claims.get("role") != "CUSTOMER":
        return ""
    user_id = claims.get("userId")
    if not isinstance(user_id, str) or not user_id.strip():
        return ""
    return user_id.strip()
