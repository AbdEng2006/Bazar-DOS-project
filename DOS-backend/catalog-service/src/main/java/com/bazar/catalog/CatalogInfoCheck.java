package com.bazar.catalog;

import java.sql.SQLException;
import java.util.Optional;

/**
 * Manually checks book lookup without starting the HTTP server.
 */
public class CatalogInfoCheck {

    /**
     * Prints details for an existing book and checks a missing book.
     *
     * @param args command-line arguments; not used
     * @throws SQLException if a database query fails
     */
    public static void main(String[] args) throws SQLException {
        Optional<BookInfo> existingBook = CatalogDatabase.info(2);

        if (existingBook.isPresent()) {
            BookInfo book = existingBook.get();

            System.out.println("Title: " + book.title());
            System.out.println("Price: " + book.price());
            System.out.println("Quantity: " + book.quantity());
        } else {
            System.out.println("Book 2 was not found.");
        }

        Optional<BookInfo> missingBook = CatalogDatabase.info(999);

        System.out.println("Book 999 exists: " + missingBook.isPresent());
    }
}