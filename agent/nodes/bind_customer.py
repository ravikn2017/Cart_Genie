import jwt
from langchain_core.messages import AIMessage

from config import jwt_secret
from state.agent_state import AgentState

SIGN_IN_REPLY = "Please sign in to use the shop assistant."


def customer_id_from_token(token: str) -> str:
    return _customer_id_from_token(token)


def bind_customer(state: AgentState) -> dict:
    customer_id = customer_id_from_token(state.get("access_token") or "")
    if not customer_id:
        return {
            "customer_id": "",
            "messages": [AIMessage(content=SIGN_IN_REPLY)],
        }
    return {"customer_id": customer_id}


def _customer_id_from_token(token: str) -> str:
    if not token:
        return ""
    try:
        claims = jwt.decode(
            token,
            jwt_secret(),
            algorithms=["HS256"],
            options={"require": ["exp"]},
        )
    except jwt.PyJWTError:
        return ""

    if claims.get("role") != "CUSTOMER":
        return ""
    user_id = claims.get("userId")
    if not isinstance(user_id, str) or not user_id.strip():
        return ""
    return user_id.strip()
