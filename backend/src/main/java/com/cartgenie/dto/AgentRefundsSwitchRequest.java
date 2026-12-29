package com.cartgenie.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Admin request to turn assistant refunds on or off.
 *
 * @param enabled true to allow new agent refunds
 * @param reason why the switch is changing. Required
 */
public record AgentRefundsSwitchRequest(
        @NotNull(message = "enabled is required")
        Boolean enabled,
        @NotBlank(message = "A reason is required")
        @Size(max = 500, message = "Reason must be at most 500 characters")
        String reason
) {
}
