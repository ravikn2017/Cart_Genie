package com.cartgenie.exception;

public class DuplicateAgentTurnException extends RuntimeException {

    public DuplicateAgentTurnException() {
        super("This turn is already saved");
    }
}
