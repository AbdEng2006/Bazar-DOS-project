package com.bazar.order;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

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
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS receipts (
                        request_id TEXT PRIMARY KEY, book_id INTEGER NOT NULL,
                        order_id INTEGER UNIQUE, title TEXT, remaining INTEGER
                    )
                    """);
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

    record Entry(long orderId, int bookId, String createdAt, String key, String title, Integer remaining) {}

    private static final String HISTORY = """
            SELECT o.order_id, o.book_id, o.created_at, r.request_id, r.title, r.remaining
            FROM orders o LEFT JOIN receipts r ON o.order_id = r.order_id
            """;

    private static Entry entry(ResultSet row) throws SQLException {
        return new Entry(row.getLong(1), row.getInt(2), row.getString(3), row.getString(4),
                row.getString(5), (Integer) row.getObject(6));
    }

    static List<Entry> history() throws SQLException {
        var orders = new ArrayList<Entry>();
        try (var db = getConnection(); var s = db.createStatement(); var rows = s.executeQuery(HISTORY)) {
            while (rows.next()) orders.add(entry(rows));
        }
        return orders;
    }

    static Entry lookup(String key) throws SQLException {
        try (var db = getConnection(); var q = db.prepareStatement(HISTORY + " WHERE r.request_id=?")) {
            q.setString(1, key);
            try (var rows = q.executeQuery()) {
                return rows.next() ? entry(rows) : null;
            }
        }
    }

    // A NULL order_id records an in-flight purchase before contacting Catalog.
    static boolean reserve(String key, int book) throws SQLException {
        try (var db = getConnection();
             var q = db.prepareStatement("""
                    INSERT INTO receipts(request_id, book_id) VALUES (?,?)
                    ON CONFLICT(request_id) DO UPDATE SET request_id=excluded.request_id
                    WHERE book_id=excluded.book_id
                    """)) {
            q.setString(1, key);
            q.setInt(2, book);
            return q.executeUpdate() == 1;
        }
    }

    static void cancel(String key) throws SQLException {
        try (var db = getConnection();
             var q = db.prepareStatement("DELETE FROM receipts WHERE request_id=? AND order_id IS NULL")) {
            q.setString(1, key);
            q.executeUpdate();
        }
    }

    // Explicit IDs and timestamps make replay safe and keep historical Lab 1 orders intact.
    static Entry store(Entry order) throws SQLException {
        try (var db = getConnection()) {
            db.setAutoCommit(false);
            try {
                long id = order.orderId();
                try (var insert = db.prepareStatement("""
                        INSERT INTO orders(order_id, book_id, created_at)
                        VALUES (NULLIF(?,0),?,COALESCE(?,CURRENT_TIMESTAMP))
                        ON CONFLICT(order_id) DO NOTHING RETURNING order_id
                        """)) {
                    insert.setLong(1, id);
                    insert.setInt(2, order.bookId());
                    insert.setString(3, order.createdAt());
                    try (var rows = insert.executeQuery()) {
                        if (rows.next()) id = rows.getLong(1);
                    }
                }
                if (order.key() != null) {
                    try (var save = db.prepareStatement("""
                            INSERT INTO receipts VALUES(?,?,?,?,?)
                            ON CONFLICT(request_id) DO UPDATE SET
                                order_id=excluded.order_id,title=excluded.title,remaining=excluded.remaining
                            WHERE receipts.order_id IS NULL AND receipts.book_id=excluded.book_id
                            """)) {
                        save.setString(1, order.key());
                        save.setInt(2, order.bookId());
                        save.setLong(3, id);
                        save.setString(4, order.title());
                        save.setInt(5, order.remaining());
                        save.executeUpdate();
                    }
                }
                Entry stored;
                try (var q = db.prepareStatement(HISTORY + " WHERE o.order_id=?")) {
                    q.setLong(1, id);
                    try (var row = q.executeQuery()) {
                        if (!row.next()) throw new SQLException("Order missing");
                        stored = entry(row);
                    }
                }
                if (order.orderId() > 0 && !stored.equals(order)) throw new SQLException("Order conflict");
                db.commit();
                return stored;
            } catch (SQLException e) {
                db.rollback();
                throw e;
            }
        }
    }
}
