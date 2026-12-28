package com.cartgenie.exception;

/** An order asks for more units than are in stock. Returned as 409. */
public class InsufficientStockException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param sku SKU that is short of stock
     */
    public InsufficientStockException(String sku) {
        super("Insufficient stock for " + sku);
    }
}
