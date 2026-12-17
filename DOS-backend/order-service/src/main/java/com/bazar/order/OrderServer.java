package com.bazar.order;

import static spark.Spark.*;
import java.sql.SQLException;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import spark.Request;
import spark.Response;
import com.bazar.order.OrderDatabase.Entry;
import com.google.gson.Gson;
import java.util.Locale;
import java.util.Map;

public class OrderServer {

    private static final Gson GSON = new Gson();

    private enum ReplicaRole { STANDALONE, PRIMARY, BACKUP }

    private record ReplicaConfig(ReplicaRole role, URI peerUrl) {
        static ReplicaConfig fromEnvironment() {
            String roleName = System.getenv().getOrDefault("REPLICA_ROLE", "STANDALONE");
            ReplicaRole role;
            try {
                role = ReplicaRole.valueOf(roleName.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("REPLICA_ROLE must be STANDALONE, PRIMARY or BACKUP");
            }

            String url = System.getenv("REPLICA_URL");
            if (role == ReplicaRole.STANDALONE) {
                return new ReplicaConfig(role, null);
            }
            if (url == null || url.isBlank()) {
                throw new IllegalArgumentException("REPLICA_URL is required for " + role);
            }

            // A peer address is a base URL. Replication routes will supply the path.
            URI peer;
            try {
                peer = new URI(url.strip());
            } catch (URISyntaxException e) {
                throw new IllegalArgumentException("Invalid REPLICA_URL syntax");
            }
            if (!("http".equalsIgnoreCase(peer.getScheme()) || "https".equalsIgnoreCase(peer.getScheme()))
                    || peer.getHost() == null || peer.getUserInfo() != null
                    || peer.getPort() == 0 || peer.getPort() > 65535 || peer.getAuthority().endsWith(":")
                    || !("".equals(peer.getPath()) || "/".equals(peer.getPath()))
                    || peer.getQuery() != null || peer.getFragment() != null) {
                throw new IllegalArgumentException("REPLICA_URL must be an HTTP(S) base URL such as http://order-2:8092");
            }
            return new ReplicaConfig(role, peer);
        }
    }

    public static void main(String[] args) {
        ReplicaConfig replica = ReplicaConfig.fromEnvironment();

        try {
            OrderDatabase.initialize();
            System.out.println("Order database initialized successfully!");
        } catch (SQLException e) {
            System.err.println(
                    "Cannot initialize order database: " + e.getMessage()
            );
            return;
        }

        port(8092);

        get("/health", (req, res) -> {
            res.type("application/json");
            return GSON.toJson(Map.of("status", "UP", "service", "order", "role", replica.role()));
        });



        var purchases = new OrderServer(replica);
        post("/purchase/:id", purchases::purchase);
        put("/internal/replicate/orders", purchases::receive);
        awaitInitialization();
        if (replica.role() == ReplicaRole.PRIMARY) {
            Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(
                    purchases::recover, 0, 5, TimeUnit.SECONDS);
        }
    }

    private final ReplicaConfig replica;
    private final String token = System.getenv().getOrDefault("REPLICATION_TOKEN", "");
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private boolean syncPending = true;

    private OrderServer(ReplicaConfig replica) {
        this.replica = replica;
    }

    private String receive(Request request, Response response) throws SQLException {
        response.type("application/json");
        if (replica.role() != ReplicaRole.BACKUP || token.isBlank()
                || !token.equals(request.headers("X-Replication-Token"))) {
            return error(response, 403, "FORBIDDEN");
        }
        try {
            Entry entry = GSON.fromJson(request.body(), Entry.class);
            if (entry == null || entry.orderId() <= 0 || entry.bookId() <= 0 || entry.createdAt() == null
                    || (entry.key() != null && (entry.title() == null || entry.remaining() == null
                    || entry.remaining() < 0))) return error(response, 400, "INVALID_ORDER");
            return GSON.toJson(OrderDatabase.store(entry));
        } catch (com.google.gson.JsonParseException e) {
            return error(response, 400, "INVALID_ORDER");
        } catch (SQLException e) {
            return error(response, 409, "ORDER_CONFLICT");
        }
    }

    private void replicate(Entry entry) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(replica.peerUrl().resolve("/internal/replicate/orders"))
                .header("Content-Type", "application/json").header("X-Replication-Token", token)
                .timeout(Duration.ofSeconds(3)).PUT(HttpRequest.BodyPublishers.ofString(GSON.toJson(entry))).build();
        var reply = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (reply.statusCode() != 200 || !entry.equals(GSON.fromJson(reply.body(), Entry.class))) {
            throw new IOException("Order replication not acknowledged");
        }
    }

    private synchronized void recover() {
        if (!syncPending) return;
        try {
            if (token.isBlank()) throw new IOException("Missing replication token");
            for (Entry entry : OrderDatabase.history()) replicate(entry);
            syncPending = false;
        } catch (Exception e) {
            System.err.println("Order sync pending: " + e.getMessage());
        }
    }

    private String purchase(Request req, Response res) {
        res.type("application/json");
        int id;
        try {
            id = Integer.parseInt(req.params(":id"));
            if (id <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            return error(res, 400, "INVALID_BOOK_ID");
        }
        String key = req.headers("Idempotency-Key");
        if (key == null) key = UUID.randomUUID().toString();
        if (!key.matches("[a-zA-Z0-9._:-]{1,128}")) return error(res, 400, "INVALID_KEY");
        res.header("Idempotency-Key", key);
        try {
            // Either replica can accept a purchase. Only the primary allocates order IDs.
            if (replica.role() == ReplicaRole.BACKUP) {
                var request = HttpRequest.newBuilder(replica.peerUrl().resolve("/purchase/" + id))
                        .header("Idempotency-Key", key).timeout(Duration.ofSeconds(18))
                        .POST(HttpRequest.BodyPublishers.noBody()).build();
                var reply = client.send(request, HttpResponse.BodyHandlers.ofString());
                forwardTimings(reply, res);
                res.status(reply.statusCode());
                return reply.body();
            }
            return process(id, key, res);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            System.err.println("Unconfirmed purchase: " + e.getMessage());
            return error(res, 503, "ORDER_UNCONFIRMED");
        }
    }

    private synchronized String process(int id, String key, Response res) throws Exception {
        boolean primary = replica.role() == ReplicaRole.PRIMARY;
        if (primary) {
            recover();
            if (syncPending) return error(res, 503, "SYNC_PENDING");
            var health = HttpRequest.newBuilder(replica.peerUrl().resolve("/health"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            var peer = client.send(health, HttpResponse.BodyHandlers.ofString());
            if (peer.statusCode() != 200 || !peer.body().contains("BACKUP")) {
                return error(res, 503, "BACKUP_UNAVAILABLE");
            }
        }
        // process() serializes purchases. Catalog durably binds the key to its debit.
        // Write the order and its receipt together only after a confirmed debit.
        if (!OrderDatabase.matchesKey(key, id)) return error(res, 409, "KEY_CONFLICT");
        Entry order = OrderDatabase.lookup(key);
        boolean newOrder = order == null;
        if (newOrder) {
            var debit = CatalogClient.decrementStock(id, key);
            if (debit.statusCode() == 404 || debit.statusCode() == 409) {
                res.status(debit.statusCode());
                return debit.body();
            }
            if (debit.statusCode() != 200) return error(res, 503, "CATALOG_UNCONFIRMED");
            forwardTimings(debit, res);
            var book = GSON.fromJson(debit.body(), com.google.gson.JsonObject.class);
            String title = book.get("title").getAsString();
            int remaining = book.get("quantity").getAsInt();
            if (title.isBlank() || remaining < 0) return error(res, 502, "INVALID_CATALOG_RESPONSE");
            order = OrderDatabase.store(new Entry(0, id, null, key, title, remaining));
        }
        if (primary) {
            syncPending = true;
            replicate(order);
            syncPending = false;
        }
        if (newOrder) System.out.println("bought book " + order.title());
        res.status(201);
        return GSON.toJson(Map.of("orderId", order.orderId(), "title", order.title(), "quantity", order.remaining()));
    }

    private static void forwardTimings(HttpResponse<String> reply, Response res) {
        reply.headers().firstValue("X-Cache-Callbacks-Us")
                .ifPresent(value -> res.header("X-Cache-Callbacks-Us", value));
    }

    private static String error(Response res, int status, String code) {
        res.status(status);
        return GSON.toJson(Map.of("code", code, "message", code.replace('_', ' ')));
    }
}
