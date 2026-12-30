"""Check the AGENT token before a refund is sent to Java.

Java issues this token to the agent for one customer, and it lasts 5 minutes. Java
signs it with a private key. This server has only the public key, so it can check a
token but cannot create one.

A token is accepted only when all of these are true:
- the signature matches the public key, using RS256
- it has not expired
- `aud` is `refund-mcp`, so it was made for filing refunds
- `role` is `AGENT`, so a customer or staff login token does not work here
- `sub` and `userId` are present, so it names a customer

Java checks the token again when the refund arrives. This check stops a bad token
before any request is made.
"""

import os
from pathlib import Path

import jwt

# Must match AGENT_AUDIENCE in the backend's JwtService.java.
AGENT_AUDIENCE = "refund-mcp"


class TokenRefused(Exception):
    """The AGENT token cannot be used. The message must not include the token."""


# Reads the public key from the file named in JWT_PUBLIC_KEY_PATH. Without a key no token
# can be checked, so every refund is refused.
def jwt_public_key() -> str:
    path = os.environ.get("JWT_PUBLIC_KEY_PATH", "").strip()
    if not path:
        raise TokenRefused("JWT public key is missing")
    file = Path(path)
    if not file.is_file():
        raise TokenRefused("JWT public key is missing")
    return file.read_text(encoding="utf-8")


# Returns the token's contents if it is valid, or raises TokenRefused. server.py calls
# this before every refund.
def check_agent_token(token: str | None) -> dict:
    if not token or not str(token).strip():
        raise TokenRefused("AGENT token is missing")
    try:
        # decode checks the signature, expiry, and audience together.
        claims = jwt.decode(
            str(token).strip(),
            jwt_public_key(),
            # Fixed here, so the token cannot choose a weaker algorithm for itself.
            algorithms=["RS256"],
            audience=AGENT_AUDIENCE,
            # Without this, a token with no expiry would be accepted.
            options={"require": ["exp", "sub"]},
        )
    except jwt.PyJWTError as exc:
        # The same message for every failure, so the caller does not learn which check failed.
        raise TokenRefused("AGENT token was refused") from exc
    # The signature is good. Now check that it is the right kind of token.
    if claims.get("role") != "AGENT":
        raise TokenRefused("AGENT token was refused")
    user_id = claims.get("userId")
    if not isinstance(user_id, str) or not user_id.strip():
        raise TokenRefused("AGENT token was refused")
    return claims
