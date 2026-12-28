package com.cartgenie.dto;

import com.cartgenie.entity.AgentTurn;
import java.time.Instant;
import java.util.UUID;

/**
 * One row of the admin turn list. The full record is left out.
 *
 * @param turnId id created by the agent
 * @param customerId customer who chatted
 * @param sessionId chat visit id
 * @param turnTime when the turn happened, according to the agent
 * @param createdAt when it was saved here
 * @param customerMessage what the customer asked, or an empty string if it cannot be read
 */
public record AgentTurnSummaryResponse(
        UUID turnId,
        UUID customerId,
        String sessionId,
        Instant turnTime,
        Instant createdAt,
        String customerMessage
) {

    /**
     * Builds the row from a saved turn.
     *
     * @param turn turn to convert
     * @param customerMessage message read from the stored record
     * @return the response
     */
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
