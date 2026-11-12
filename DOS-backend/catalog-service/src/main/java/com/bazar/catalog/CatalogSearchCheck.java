package com.bazar.catalog;

import java.sql.SQLException;
import java.util.List;

/**
 * Manual console check for catalog searches, independent of the HTTP server.
 * Uses an existing initialized database in the configured working directory.
 * This helper prints results; it does not perform automated assertions.
 */
public class CatalogSearchCheck {

    /**
     * Searches for the hard-coded topic and prints the result count and books.
     *
     * @param args command-line arguments; not used
     * @throws SQLException if the database cannot be queried
     */
    public static void main(String[] args) throws SQLException {
        List<SearchHit> books =
                CatalogDatabase.search("history");

        System.out.println("Number of books: " + books.size());

        for (SearchHit book : books) {
            System.out.println(book.id() + " | " + book.title());
        }
    }
}
