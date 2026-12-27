import os

import jwt

AGENT_AUDIENCE = "refund-mcp"


class TokenRefused(Exception):
    """The AGENT token cannot be used. The message must not include the token."""


def jwt_secret() -> str:
    secret = os.environ.get("JWT_SECRET", "").strip()
    if not secret:
        raise TokenRefused("JWT secret is missing")
    return secret


def check_agent_token(token: str | None) -> dict:
    if not token or not str(token).strip():
        raise TokenRefused("AGENT token is missing")
    try:
        claims = jwt.decode(
            str(token).strip(),
            jwt_secret(),
            algorithms=["HS256"],
            audience=AGENT_AUDIENCE,
            options={"require": ["exp", "sub"]},
        )
    except jwt.PyJWTError as exc:
        raise TokenRefused("AGENT token was refused") from exc
    if claims.get("role") != "AGENT":
        raise TokenRefused("AGENT token was refused")
    user_id = claims.get("userId")
    if not isinstance(user_id, str) or not user_id.strip():
        raise TokenRefused("AGENT token was refused")
    return claims
