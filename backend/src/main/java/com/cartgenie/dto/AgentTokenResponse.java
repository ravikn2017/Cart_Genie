package com.cartgenie.dto;

import java.time.Instant;

/**
 * Short AGENT token issued to the shopping assistant.
 *
 * @param token signed JWT. It can only file a refund for the customer on the login token
 * @param expiresAt when the token stops working
 */
public record AgentTokenResponse(
        String token,
        Instant expiresAt
) {
}
