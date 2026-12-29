import os
from pathlib import Path

import jwt

AGENT_AUDIENCE = "refund-mcp"


class TokenRefused(Exception):
    """The AGENT token cannot be used. The message must not include the token."""


def jwt_public_key() -> str:
    path = os.environ.get("JWT_PUBLIC_KEY_PATH", "").strip()
    if not path:
        raise TokenRefused("JWT public key is missing")
    file = Path(path)
    if not file.is_file():
        raise TokenRefused("JWT public key is missing")
    return file.read_text(encoding="utf-8")


def check_agent_token(token: str | None) -> dict:
    if not token or not str(token).strip():
        raise TokenRefused("AGENT token is missing")
    try:
        claims = jwt.decode(
            str(token).strip(),
            jwt_public_key(),
            algorithms=["RS256"],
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
