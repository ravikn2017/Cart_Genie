package com.cartgenie.exception;

public class DuplicateReviewException extends RuntimeException {

    public DuplicateReviewException() {
        super("You already reviewed this product");
    }
}
