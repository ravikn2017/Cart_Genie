package com.cartgenie.exception;

/** A flight record with the same turn id is already saved. Returned as 409. */
public class DuplicateAgentTurnException extends RuntimeException {

    public DuplicateAgentTurnException() {
        super("This turn is already saved");
    }
}
