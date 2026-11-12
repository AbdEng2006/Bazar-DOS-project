package com.bazar.catalog;

import java.sql.SQLException;

/**
 * Manually checks successful, out-of-stock, and missing-book outcomes.
 * Requires book 2 to have exactly one copy before execution.
 * This check changes stock and does not create an order or reset test data.
 * Printed results must be checked manually; no automated assertions are made.
 */
public class CatalogDecrementCheck {

    /**
     * Runs three stock decrement attempts and prints their outcomes.
     * Uses the database in the application's working directory.
     *
     * @param args command-line arguments; not used
     * @throws SQLException if a database operation fails
     */
    public static void main(String[] args) throws SQLException {
        DecrementResult first = CatalogDatabase.decrement(2);
        System.out.println("First attempt: " + first);

        DecrementResult second = CatalogDatabase.decrement(2);
        System.out.println("Second attempt: " + second);

        DecrementResult missing = CatalogDatabase.decrement(999);
        System.out.println("Missing book: " + missing);

        System.out.println("Book 2 after checks: " + CatalogDatabase.info(2));
    }
}
