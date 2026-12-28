package com.cartgenie.exception;

/** The user already reviewed this product. Returned as 409. */
public class DuplicateReviewException extends RuntimeException {

    public DuplicateReviewException() {
        super("You already reviewed this product");
    }
}
