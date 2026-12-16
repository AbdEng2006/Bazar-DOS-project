package com.bazar.catalog;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.*;
import spark.Route;

/** One writer orders updates. A failed acknowledgement leaves the latest snapshot available for retry. */
final class CatalogReplication {
    private final URI peer;
    private final String token;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final Gson gson = new Gson();
    private boolean needsSync = true;

    CatalogReplication(URI peer, String token) {
        this.peer = peer;
        this.token = token;
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws IOException, InterruptedException {
        return client.send(builder.timeout(Duration.ofSeconds(3)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private void replicate(CatalogDatabase.Snapshot book) throws IOException, InterruptedException {
        var reply = send(HttpRequest.newBuilder(peer.resolve("/internal/replicate/books/" + book.id()))
                .header("X-Replication-Token", token).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(book))));
        if (reply.statusCode() != 200) {
            throw new IOException("Book " + book.id() + " replication HTTP " + reply.statusCode());
        }
    }

    private void synchronizeAll() throws Exception {
        if (token == null || token.isBlank()) throw new IOException("Missing replication token");
        for (var book : CatalogDatabase.snapshots(0)) {
            replicate(book);
        }
        needsSync = false;
    }

    // Reconcile on startup and after an uncertain write, including a lost HTTP reply.
    void start() {
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(() -> {
            synchronized (this) {
                if (!needsSync) return;
                try {
                    synchronizeAll();
                } catch (Exception e) {
                    System.err.println("Catalog sync pending: " + e.getMessage());
                }
            }
        }, 0, 3, TimeUnit.SECONDS);
    }

    synchronized Object write(int id, spark.Request req, spark.Response res, Route handler) throws Exception {
        if (id == 0) return handler.handle(req, res);
        try {
            if (needsSync) synchronizeAll();
            // Refuse a new debit if the backup is already offline.
            var health = send(HttpRequest.newBuilder(peer.resolve("/health")).GET());
            if (health.statusCode() != 200 || !health.body().contains("BACKUP")) {
                throw new IOException("Catalog backup is unavailable");
            }
            Object response = handler.handle(req, res);
            if (res.status() == 200) {
                for (var book : CatalogDatabase.snapshots(id)) replicate(book);
            }
            return response;
        } catch (Exception e) {
            needsSync = true;
            System.err.println("Catalog write not confirmed: " + e.getMessage());
            res.type("application/json");
            res.status(503);
            return gson.toJson(java.util.Map.of("code", "SYNC_PENDING", "message", "Write not confirmed."));
        }
    }
}
