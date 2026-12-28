package com.cartgenie.dto;

import com.cartgenie.entity.AgentTurn;
import java.time.Instant;
import java.util.UUID;

/**
 * One assistant turn with its full record.
 *
 * @param turnId id created by the agent
 * @param customerId customer who chatted
 * @param sessionId chat visit id
 * @param turnTime when the turn happened, according to the agent
 * @param createdAt when it was saved here
 * @param record the stored JSON, returned as a string
 */
public record AgentTurnResponse(
        UUID turnId,
        UUID customerId,
        String sessionId,
        Instant turnTime,
        Instant createdAt,
        String record
) {

    /**
     * Builds the response from a saved turn.
     *
     * @param turn turn to convert
     * @return the response
     */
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
