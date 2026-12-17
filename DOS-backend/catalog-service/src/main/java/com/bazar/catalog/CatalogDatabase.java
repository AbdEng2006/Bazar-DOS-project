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
     * Older catalogs gain a per-book version without resetting existing rows.
     *
     * @throws SQLException if table creation, migration or initial data insertion fails
     */
    public static void initialize() throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS books (
                id INTEGER PRIMARY KEY,
                title TEXT NOT NULL,
                topic TEXT NOT NULL,
                price REAL NOT NULL CHECK (price >= 0),
                quantity INTEGER NOT NULL CHECK (quantity >= 0),
                version INTEGER NOT NULL DEFAULT 1 CHECK (version >= 1)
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
            connection.setAutoCommit(false);
            try {
                statement.executeUpdate(sql);
                ensureVersionColumn(statement);
                statement.executeUpdate(seedSql);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS purchase_results (
                            request_id TEXT PRIMARY KEY, book_id INTEGER NOT NULL,
                            title TEXT NOT NULL, price REAL NOT NULL, quantity INTEGER NOT NULL
                        )
                        """);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    // CREATE TABLE IF NOT EXISTS leaves the schema of existing catalogs unchanged.
    private static void ensureVersionColumn(Statement statement) throws SQLException {
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(books)")) {
            while (columns.next()) {
                if ("version".equalsIgnoreCase(columns.getString("name"))) {
                    return;
                }
            }
        }
        statement.executeUpdate("""
                ALTER TABLE books ADD COLUMN version INTEGER NOT NULL DEFAULT 1 CHECK (version >= 1)
                """);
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


    record Snapshot(int id, double price, int quantity, long version) {}

    static List<Snapshot> snapshots(int id) throws SQLException {
        var books = new ArrayList<Snapshot>();
        try (var db = getConnection();
             var query = db.prepareStatement("SELECT id, price, quantity, version FROM books WHERE ?1 = 0 OR id = ?1")) {
            query.setInt(1, id);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    books.add(new Snapshot(rows.getInt(1), rows.getDouble(2), rows.getInt(3), rows.getLong(4)));
                }
            }
        }
        return books;
    }

    record Debit(String key, int bookId, String title, double price, int quantity) {}

    static List<Debit> receipts(String key) throws SQLException {
        var result = new ArrayList<Debit>();
        try (var db = getConnection();
             var query = db.prepareStatement(key == null ? "SELECT * FROM purchase_results"
                     : "SELECT * FROM purchase_results WHERE request_id=?")) {
            if (key != null) query.setString(1, key);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    result.add(new Debit(rows.getString("request_id"), rows.getInt("book_id"),
                            rows.getString("title"), rows.getDouble("price"), rows.getInt("quantity")));
                }
            }
        }
        return result;
    }

    // Same key and same outcome are replay-safe. A different outcome aborts the whole transaction.
    private static void mirrorReceipts(Connection db, List<Debit> receipts) throws SQLException {
        try (var save = db.prepareStatement("""
                INSERT INTO purchase_results(request_id, book_id, title, price, quantity)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(request_id) DO UPDATE SET request_id=excluded.request_id
                WHERE purchase_results.book_id=excluded.book_id AND purchase_results.title=excluded.title
                  AND purchase_results.price=excluded.price AND purchase_results.quantity=excluded.quantity
                """)) {
            for (Debit debit : receipts) {
                if (debit == null || debit.key() == null || debit.key().isBlank() || debit.bookId() <= 0
                        || debit.title() == null || debit.price() < 0 || !Double.isFinite(debit.price())
                        || debit.quantity() < 0) throw new IllegalArgumentException("Invalid receipt");
                save.setString(1, debit.key());
                save.setInt(2, debit.bookId());
                save.setString(3, debit.title());
                save.setDouble(4, debit.price());
                save.setInt(5, debit.quantity());
                if (save.executeUpdate() != 1) throw new SQLException("Conflicting purchase receipt");
            }
        }
    }

    record Seed(int id, String title, String topic, double price, int quantity, long version) {}

    static List<Seed> exportBooks() throws SQLException {
        var result = new ArrayList<Seed>();
        try (var db = getConnection(); var query = db.createStatement();
             var rows = query.executeQuery("SELECT id,title,topic,price,quantity,version FROM books ORDER BY id")) {
            while (rows.next()) {
                result.add(new Seed(rows.getInt(1), rows.getString(2), rows.getString(3),
                        rows.getDouble(4), rows.getInt(5), rows.getLong(6)));
            }
        }
        return result;
    }

    // Only authenticated bootstrap can replace a version-one seed with migrated Lab 1 data.
    // Never roll back a newer version or silently discard an unexpected local book.
    static void installBooks(List<Seed> books, List<Debit> receipts) throws SQLException {
        if (books == null || books.isEmpty()) throw new IllegalArgumentException("Missing catalog");
        String sql = """
                INSERT INTO books(id,title,topic,price,quantity,version) VALUES(?,?,?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET title=excluded.title, topic=excluded.topic,
                    price=excluded.price, quantity=excluded.quantity, version=excluded.version
                WHERE books.version < excluded.version OR books.version = 1 OR
                    (books.version=excluded.version AND books.title=excluded.title AND books.topic=excluded.topic
                     AND books.price=excluded.price AND books.quantity=excluded.quantity)
                """;
        try (var db = getConnection(); var upsert = db.prepareStatement(sql)) {
            db.setAutoCommit(false);
            try {
                var ids = new java.util.HashSet<Integer>();
                for (Seed book : books) {
                    if (book == null || book.id() <= 0 || !ids.add(book.id()) || book.version() <= 0
                            || book.title() == null || book.topic() == null || book.quantity() < 0
                            || book.price() < 0 || !Double.isFinite(book.price())) {
                        throw new IllegalArgumentException("Invalid catalog row");
                    }
                    upsert.setInt(1, book.id());
                    upsert.setString(2, book.title());
                    upsert.setString(3, book.topic());
                    upsert.setDouble(4, book.price());
                    upsert.setInt(5, book.quantity());
                    upsert.setLong(6, book.version());
                    if (upsert.executeUpdate() != 1) throw new SQLException("Divergent book " + book.id());
                }
                try (var count = db.createStatement(); var row = count.executeQuery("SELECT COUNT(*) FROM books")) {
                    if (!row.next() || row.getInt(1) != books.size()) throw new SQLException("Catalog size mismatch");
                }
                if (receipts == null || receipts.stream().anyMatch(r -> r == null || !ids.contains(r.bookId()))) {
                    throw new IllegalArgumentException("Invalid receipt set");
                }
                mirrorReceipts(db, receipts);
                try (var count = db.createStatement(); var row = count.executeQuery("SELECT COUNT(*) FROM purchase_results")) {
                    if (!row.next() || row.getInt(1) != receipts.size()) throw new SQLException("Receipt count mismatch");
                }
                db.commit();
            } catch (SQLException | RuntimeException e) {
                db.rollback();
                throw e;
            }
        }
    }

    enum ReplicationStatus { APPLIED, DUPLICATE, STALE, CONFLICT, BOOK_NOT_FOUND }

    /**
     * Applies a full snapshot of the mutable fields of one book on the backup.
     * Version gaps are safe because the snapshot includes both price and stock.
     */
    static ReplicationStatus applyReplicatedUpdate(int id, double price, int quantity, long version)
            throws SQLException {
        return applyReplicatedUpdate(id, price, quantity, version, null);
    }

    static ReplicationStatus applyReplicatedUpdate(int id, double price, int quantity, long version, Debit debit)
            throws SQLException {
        if (debit != null && debit.bookId() != id) throw new IllegalArgumentException("Receipt book mismatch");
        if (id <= 0 || version <= 0 || quantity < 0 || !Double.isFinite(price) || price < 0) {
            throw new IllegalArgumentException("Invalid book ID, version, quantity or price.");
        }

        // Compare and write in one statement so a delayed request cannot overwrite a newer one.
        String sql = """
                UPDATE books SET price = ?, quantity = ?, version = ?
                WHERE id = ? AND version < ?
                """;
        try (Connection connection = getConnection()) {
            connection.setAutoCommit(false);
            try {
                int changed;
                try (PreparedStatement update = connection.prepareStatement(sql)) {
                    update.setDouble(1, price);
                    update.setInt(2, quantity);
                    update.setLong(3, version);
                    update.setInt(4, id);
                    update.setLong(5, version);
                    changed = update.executeUpdate();
                }
                ReplicationStatus status = changed == 1 ? ReplicationStatus.APPLIED
                        : classifySkippedUpdate(connection, id, price, quantity, version);
                if (debit != null && (status == ReplicationStatus.APPLIED || status == ReplicationStatus.DUPLICATE)) {
                    mirrorReceipts(connection, List.of(debit));
                }
                connection.commit();
                return status;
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

    // Inspect the row in the same transaction as the guarded UPDATE.
    private static ReplicationStatus classifySkippedUpdate(Connection connection, int id,
            double price, int quantity, long version) throws SQLException {
        String sql = "SELECT price, quantity, version FROM books WHERE id = ?";
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            query.setInt(1, id);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    return ReplicationStatus.BOOK_NOT_FOUND;
                }
                if (row.getLong("version") > version) {
                    return ReplicationStatus.STALE;
                }
                return row.getDouble("price") == price && row.getInt("quantity") == quantity
                        ? ReplicationStatus.DUPLICATE : ReplicationStatus.CONFLICT;
            }
        }
    }

    static Optional<BookInfo> increment(int id, int quantity) throws SQLException {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive.");
        }
        return updateBook("""
                UPDATE books
                SET quantity = quantity + ?1, version = version + 1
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
                SET price = ?1, version = version + 1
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
        return decrement(id, null);
    }

    // The primary serializes stock writes. Save the receipt in the same transaction as the debit.
    static DecrementResult decrement(int id, String key) throws SQLException {
        String updateSql = """
                UPDATE books
                SET quantity = quantity - 1, version = version + 1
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
                if (key != null) {
                    try (PreparedStatement prior = connection.prepareStatement(
                            "SELECT * FROM purchase_results WHERE request_id = ?")) {
                        prior.setString(1, key);
                        try (ResultSet row = prior.executeQuery()) {
                            if (row.next()) {
                                if (row.getInt("book_id") != id) {
                                    throw new IllegalArgumentException("Purchase key reused for another book");
                                }
                                var book = new BookInfo(row.getString("title"), row.getDouble("price"),
                                        row.getInt("quantity"));
                                return new DecrementResult(DecrementStatus.SUCCESS, Optional.of(book));
                            }
                        }
                    }
                }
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

                if (key != null && result.status() == DecrementStatus.SUCCESS) {
                    try (PreparedStatement save = connection.prepareStatement(
                            "INSERT INTO purchase_results VALUES (?, ?, ?, ?, ?)")) {
                        BookInfo book = result.book().orElseThrow();
                        save.setString(1, key);
                        save.setInt(2, id);
                        save.setString(3, book.title());
                        save.setDouble(4, book.price());
                        save.setInt(5, book.quantity());
                        save.executeUpdate();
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
