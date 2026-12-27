package com.cartgenie.dto;

import com.cartgenie.entity.AgentTurn;
import java.time.Instant;
import java.util.UUID;

public record AgentTurnSummaryResponse(
        UUID turnId,
        UUID customerId,
        String sessionId,
        Instant turnTime,
        Instant createdAt,
        String customerMessage
) {

    public static AgentTurnSummaryResponse from(AgentTurn turn, String customerMessage) {
        return new AgentTurnSummaryResponse(
                turn.getTurnId(),
                turn.getCustomerId(),
                turn.getSessionId(),
                turn.getTurnTime(),
                turn.getCreatedAt(),
                customerMessage
        );
    }
}
