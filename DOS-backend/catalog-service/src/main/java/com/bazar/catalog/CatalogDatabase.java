package com.bazar.catalog;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Opens SQLite connections and provides catalog initialization, queries, and stock updates.
 * The database file is resolved relative to the application's working directory.
 */
public class CatalogDatabase {


    private static final String DATABASE_URL =
            "jdbc:sqlite:" + System.getenv()
                    .getOrDefault("CATALOG_DB_PATH", "catalog.db");


    /**
     * Opens a new connection, creating the database file if it does not exist.
     * The caller is responsible for closing the returned connection.
     *
     * @return a new connection to the catalog database
     * @throws SQLException if the database cannot be opened
     */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DATABASE_URL);
    }

    /**
     * Creates the books table if needed and inserts missing initial books.
     * Existing book IDs are skipped, preserving their current prices and stock.
     * This method does not migrate an existing table to a different schema.
     *
     * @throws SQLException if table creation or initial data insertion fails
     */
    public static void initialize() throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS books (
                id INTEGER PRIMARY KEY,
                title TEXT NOT NULL,
                topic TEXT NOT NULL,
                price REAL NOT NULL CHECK (price >= 0),
                quantity INTEGER NOT NULL CHECK (quantity >= 0)
            );
            """;

        String seedSql = """
        INSERT INTO books (id, title, topic, price, quantity)
        VALUES
            (1, 'How to get a good grade in DOS in 40 minutes a day',
                'distributed systems', 35, 4),
            (2, 'RPCs for Noobs',
                'distributed systems', 50, 5),
            (3, 'Xen and the Art of Surviving Undergraduate School',
                'undergraduate school', 40, 3),
            (4, 'Cooking for the Impatient Undergrad',
                'undergraduate school', 25, 2),
            (5, 'How to finish Project 3 on time',
                'distributed systems', 30, 5),
            (6, 'Why theory classes are so hard.',
                'undergraduate school', 35, 4),
            (7, 'Spring in the Pioneer Valley',
                'undergraduate school', 20, 6)
        ON CONFLICT(id) DO NOTHING;
        """;



        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
            statement.executeUpdate(seedSql);
        }
    }

    /**
     * Finds books whose topic exactly matches the supplied value, ordered by ID.
     * The topic is used as supplied, without trimming or case normalization.
     * All JDBC resources opened by this method are closed before it returns.
     *
     * @param topic the topic to match
     * @return matching book IDs and titles, or an empty list if none match
     * @throws SQLException if the database query fails
     */
    public static List<SearchHit> search(String topic) throws SQLException {
        String sql = """
            SELECT id, title
            FROM books
            WHERE topic = ?
            ORDER BY id;
            """;

        List<SearchHit> results = new ArrayList<>();

        try (Connection connection = getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, topic);

            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    SearchHit book = new SearchHit(
                            rows.getInt("id"),
                            rows.getString("title")
                    );

                    results.add(book);
                }
            }
        }

        return results;
    }

    /**
     * Finds the details of a book by its ID.
     *
     * @param id the book ID to look up
     * @return the book details, or an empty Optional if the book does not exist
     * @throws SQLException if the database query fails
     */
    public static Optional<BookInfo> info(int id) throws SQLException {
        String sql = """
                SELECT title, price, quantity
                FROM books
                WHERE id = ?;
                """;

        try (Connection connection = getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, id);

            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    BookInfo book = new BookInfo(
                            rows.getString("title"),
                            rows.getDouble("price"),
                            rows.getInt("quantity")
                    );

                    return Optional.of(book);
                }

                return Optional.empty();
            }
        }
    }


    static Optional<BookInfo> increment(int id, int quantity) throws SQLException {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive.");
        }
        return updateBook("""
                UPDATE books
                SET quantity = quantity + ?1
                WHERE id = ?2 AND quantity <= 2147483647 - ?1
                RETURNING title, price, quantity;
                """, id, quantity);
    }

    static Optional<BookInfo> updatePrice(int id, double price) throws SQLException {
        if (!Double.isFinite(price) || price < 0) {
            throw new IllegalArgumentException("Price must be finite and non-negative.");
        }
        return updateBook("""
                UPDATE books
                SET price = ?1
                WHERE id = ?2
                RETURNING title, price, quantity;
                """, id, price);
    }

    private static Optional<BookInfo> updateBook(String sql, int id, Number value)
            throws SQLException {
        try (Connection connection = getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, value);
            statement.setInt(2, id);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                return Optional.of(new BookInfo(
                        rows.getString("title"),
                        rows.getDouble("price"),
                        rows.getInt("quantity")
                ));
            }
        }
    }

    /**
     * Attempts to reduce a book's stock by one.
     * The conditional update and result lookup use the same transaction.
     * A result is returned only after commit succeeds; failures trigger rollback.
     *
     * @param id the book ID
     * @return the outcome and updated book details on success
     * @throws SQLException if the operation cannot be completed
     */
    public static DecrementResult decrement(int id) throws SQLException {
        String updateSql = """
                UPDATE books
                SET quantity = quantity - 1
                WHERE id = ? AND quantity > 0;
                """;

        String selectSql = """
                SELECT title, price, quantity
                FROM books
                WHERE id = ?;
                """;

        try (Connection connection = getConnection()) {
            connection.setAutoCommit(false);

            try {
                int updatedRows;

                try (PreparedStatement statement =
                             connection.prepareStatement(updateSql)) {
                    statement.setInt(1, id);
                    updatedRows = statement.executeUpdate();
                }

                DecrementResult result;

                try (PreparedStatement statement =
                             connection.prepareStatement(selectSql)) {
                    statement.setInt(1, id);

                    try (ResultSet rows = statement.executeQuery()) {
                        if (!rows.next()) {
                            if (updatedRows == 1) {
                                throw new SQLException(
                                        "Updated book could not be read."
                                );
                            }

                            result = new DecrementResult(
                                    DecrementStatus.BOOK_NOT_FOUND,
                                    Optional.empty()
                            );
                        } else if (updatedRows == 0) {
                            result = new DecrementResult(
                                    DecrementStatus.OUT_OF_STOCK,
                                    Optional.empty()
                            );
                        } else {
                            BookInfo book = new BookInfo(
                                    rows.getString("title"),
                                    rows.getDouble("price"),
                                    rows.getInt("quantity")
                            );

                            result = new DecrementResult(
                                    DecrementStatus.SUCCESS,
                                    Optional.of(book)
                            );
                        }
                    }
                }

                connection.commit();
                return result;

            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }

                throw e;
            }
        }
    }
}
