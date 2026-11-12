package com.bazar.catalog;

/**
 * Describes the outcome of an attempt to reduce book stock.
 */
public enum DecrementStatus {
    SUCCESS,
    BOOK_NOT_FOUND,
    OUT_OF_STOCK
}
