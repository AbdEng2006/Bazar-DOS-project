package com.bazar.catalog;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.util.HashSet;
import java.util.Set;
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
    private final Set<Integer> pending = new HashSet<>();
    private static final String FRONTEND = System.getenv("FRONTEND_URL");
    private static final boolean CACHE = Boolean.parseBoolean(System.getenv("CACHE_ENABLED"));
    private static final HttpClient PUSH = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    static long invalidate(int id, String phase) throws IOException, InterruptedException {
        if (!CACHE) return 0;
        if (FRONTEND == null) throw new IOException("Missing FRONTEND_URL");
        long start = System.nanoTime();
        var request = HttpRequest.newBuilder(URI.create(FRONTEND + "/internal/cache/" + id + "/" + phase))
                .header("X-Replication-Token", System.getenv("REPLICATION_TOKEN"))
                .timeout(Duration.ofSeconds(3)).POST(HttpRequest.BodyPublishers.noBody()).build();
        if (PUSH.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() != 200) {
            throw new IOException("Frontend invalidation not acknowledged");
        }
        return (System.nanoTime() - start) / 1000;
    }

    CatalogReplication(URI peer, String token) {
        this.peer = peer;
        this.token = token;
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws IOException, InterruptedException {
        return client.send(builder.timeout(Duration.ofSeconds(3)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private long replicate(CatalogDatabase.Snapshot book, String key) throws Exception {
        var payload = gson.toJsonTree(book).getAsJsonObject();
        if (key != null) {
            var results = CatalogDatabase.receipts(key);
            if (results.size() != 1) throw new IOException("Missing debit receipt");
            payload.add("debit", gson.toJsonTree(results.getFirst()));
        }
        var reply = send(HttpRequest.newBuilder(peer.resolve("/internal/replicate/books/" + book.id()))
                .header("X-Replication-Token", token).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(payload))));
        if (reply.statusCode() != 200) {
            throw new IOException("Book " + book.id() + " replication HTTP " + reply.statusCode());
        }
        // Missing telemetry must not turn an acknowledged write into a failed purchase.
        return reply.headers().firstValueAsLong("X-Backup-Eviction-Us").orElse(-1);
    }

    record Health(String role, boolean ready) {}
    record Bootstrap(java.util.List<CatalogDatabase.Seed> books, java.util.List<CatalogDatabase.Debit> receipts) {}

    private boolean ready() throws IOException, InterruptedException {
        var response = send(HttpRequest.newBuilder(peer.resolve("/health")).GET());
        Health health = gson.fromJson(response.body(), Health.class);
        if (response.statusCode() != 200 || health == null || !"BACKUP".equals(health.role())) {
            throw new IOException("Invalid catalog peer");
        }
        return health.ready();
    }

    private void synchronizeAll() throws Exception {
        if (token == null || token.isBlank()) throw new IOException("Missing replication token");
        var snapshot = new Bootstrap(CatalogDatabase.exportBooks(), CatalogDatabase.receipts(null));
        var reply = send(HttpRequest.newBuilder(peer.resolve("/internal/replicate/bootstrap"))
                .header("X-Replication-Token", token).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(snapshot))));
        if (reply.statusCode() != 200) throw new IOException("Bootstrap HTTP " + reply.statusCode());
        invalidate(0, "reset");
        for (int id : pending) invalidate(id, "end");
        pending.clear();
        needsSync = false;
    }

    // Reconcile on startup and after an uncertain write, including a lost HTTP reply.
    void start() {
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(() -> {
            synchronized (this) {
                try {
                    if (needsSync || !ready()) synchronizeAll();
                } catch (Exception e) {
                    System.err.println("Catalog sync pending: " + e.getMessage());
                }
            }
        }, 0, 3, TimeUnit.SECONDS);
    }

    synchronized Object write(int id, spark.Request req, spark.Response res, Route handler) throws Exception {
        if (id == 0) return handler.handle(req, res);
        try {
            if (needsSync || !ready()) synchronizeAll();
            pending.add(id);
            long micros = invalidate(id, "begin");
            long backup = -1;
            Object response = handler.handle(req, res);
            if (res.status() == 200) {
                String key = req.attribute("debitKey");
                for (var book : CatalogDatabase.snapshots(id)) backup = replicate(book, key);
            }
            // Reads in the write window bypass the cache and go to the primary.
            long release = invalidate(id, "end");
            if (backup >= 0) {
                res.header("X-Cache-Callbacks-Us", micros + "," + backup + "," + release);
            }
            pending.remove(id);
            res.header("X-Invalidation-Us", Long.toString(micros));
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
