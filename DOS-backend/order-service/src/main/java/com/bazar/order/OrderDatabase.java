package com.bazar.order;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * Opens SQLite connections and initializes the orders database.
 * The database file is resolved relative to the application's
 * working directory.
 */
public class OrderDatabase {


    private static final String DATABASE_URL =
            "jdbc:sqlite:" + System.getenv().getOrDefault(
                    "ORDER_DB_PATH",
                    "orders.db"
            );

    /**
     * Opens a new connection to the orders database,
     * creating the database file if it does not exist.
     * The caller is responsible for closing the connection.
     *
     * @return a new connection to the orders database
     * @throws SQLException if the database cannot be opened
     */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DATABASE_URL);
    }

    /**
     * Creates the orders table if it does not already exist.
     * Existing orders are preserved.
     * This method does not migrate an existing table
     * to a different schema.
     *
     * @throws SQLException if table creation fails
     */
    public static void initialize() throws SQLException {

        String sql = """
                CREATE TABLE IF NOT EXISTS orders (
                    order_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    book_id INTEGER NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                );
                """;

        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate(sql);
        }
    }

    /**
     * Saves a new order for one copy of the specified book.
     * The order ID is generated automatically by SQLite.
     *
     * This method must only be called after the catalog
     * successfully decrements the book's stock.
     *
     * @param bookId the ID of the purchased book
     * @return the generated order ID
     * @throws SQLException if the order cannot be saved
     */
    public static long saveOrder(int bookId) throws SQLException {

        String sql = """
            INSERT INTO orders (book_id)
            VALUES (?);
            """;

        try (Connection connection = getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setInt(1, bookId);

            int insertedRows = statement.executeUpdate();

            if (insertedRows != 1) {
                throw new SQLException("Order insertion failed.");
            }

            try (Statement keyStatement = connection.createStatement();
                 ResultSet keys = keyStatement.executeQuery(
                         "SELECT last_insert_rowid();")) {

                if (keys.next()) {
                    return keys.getLong(1);
                }

                throw new SQLException("Could not retrieve order ID.");
            }
        }
    }
}
