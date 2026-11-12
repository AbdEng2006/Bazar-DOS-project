package com.bazar.catalog;

import java.util.Optional;

/**
 * Contains the outcome of a stock decrement attempt.
 *
 * @param status the outcome of the operation
 * @param book the updated book details on success; empty otherwise
 */
public record DecrementResult(
        DecrementStatus status,
        Optional<BookInfo> book
) {
}
