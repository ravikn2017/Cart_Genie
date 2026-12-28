package com.cartgenie.exception;

/** Another product already uses this SKU. Returned as 409. */
public class DuplicateSkuException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param sku SKU that is already in use
     */
    public DuplicateSkuException(String sku) {
        super("SKU already exists: " + sku);
    }
}
