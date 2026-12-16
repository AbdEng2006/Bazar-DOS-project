package com.bazar.catalog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import static com.bazar.catalog.CatalogDatabase.ReplicationStatus.*;
import static com.bazar.catalog.CatalogDatabase.applyReplicatedUpdate;

/** Run with CATALOG_DB_PATH pointing to a new temporary SQLite file. */
public class ReplicationCheck {
    public static void main(String[] args) throws Exception {
        String path = System.getenv("CATALOG_DB_PATH");
        if (path == null || !Files.notExists(Path.of(path))) {
            throw new IllegalStateException("Supply a new CATALOG_DB_PATH for this test.");
        }
        CatalogDatabase.initialize();
        check(applyReplicatedUpdate(1, 29.5, 0, 3) == APPLIED);
        check(applyReplicatedUpdate(1, 29.5, 0, 3) == DUPLICATE);
        check(applyReplicatedUpdate(1, 99, 8, 2) == STALE);
        check(applyReplicatedUpdate(1, 29.5, 1, 3) == CONFLICT);
        check(applyReplicatedUpdate(1, 29, 0, 3) == CONFLICT);
        check(applyReplicatedUpdate(999, 29, 0, 4) == BOOK_NOT_FOUND);
        check(CatalogDatabase.info(999).isEmpty());
        invalid(0, 5, 1, 4);
        invalid(1, -1, 1, 4);
        invalid(1, Double.NaN, 1, 4);
        invalid(1, Double.POSITIVE_INFINITY, 1, 4);
        invalid(1, 5, -1, 4);
        invalid(1, 5, 1, 0);
        verifyRow(29.5, 0, 3);
        System.out.println("PASS: newer, duplicate, stale, conflicts, missing book and invalid input");

        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var older = pool.submit(() -> {
                start.await();
                return applyReplicatedUpdate(1, 40, 6, 4);
            });
            var newer = pool.submit(() -> {
                start.await();
                return applyReplicatedUpdate(1, 50, 2, 5);
            });
            start.countDown();
            var result = older.get();
            check(result == APPLIED || result == STALE);
            check(newer.get() == APPLIED);
        }
        CatalogDatabase.initialize();
        verifyRow(50, 2, 5);
        System.out.println("PASS: concurrent versions 4 and 5, version 5 survives reinitialization");
    }

    private static void invalid(int id, double price, int quantity, long version) throws Exception {
        try {
            applyReplicatedUpdate(id, price, quantity, version);
            throw new AssertionError("Accepted invalid input");
        } catch (IllegalArgumentException expected) {
            // Validation must reject the request before writing.
        }
    }

    private static void verifyRow(double price, int quantity, long version) throws Exception {
        try (var db = CatalogDatabase.getConnection();
             var statement = db.createStatement();
             var row = statement.executeQuery("SELECT price, quantity, version FROM books WHERE id = 1")) {
            check(row.next() && row.getDouble("price") == price
                    && row.getInt("quantity") == quantity && row.getLong("version") == version);
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
