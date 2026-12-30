package com.cartgenie.exception;

/** Agent refunds are switched off. Returned as 403 with code {@link #CODE}. */
public class AgentRefundsOffException extends RuntimeException {

    /** Error code the agent reads to tell this refusal from any other 403. */
    public static final String CODE = "AGENT_REFUNDS_OFF";

    /** Creates the exception. */
    public AgentRefundsOffException() {
        super("Agent refunds are turned off");
    }
}
