package com.cartgenie.dto;

import com.cartgenie.entity.AgentTurn;
import java.time.Instant;
import java.util.UUID;

public record AgentTurnResponse(
        UUID turnId,
        UUID customerId,
        String sessionId,
        Instant turnTime,
        Instant createdAt,
        String record
) {

    public static AgentTurnResponse from(AgentTurn turn) {
        return new AgentTurnResponse(
                turn.getTurnId(),
                turn.getCustomerId(),
                turn.getSessionId(),
                turn.getTurnTime(),
                turn.getCreatedAt(),
                turn.getRecord()
        );
    }
}
