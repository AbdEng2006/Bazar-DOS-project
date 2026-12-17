package com.bazar.catalog;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import static spark.Spark.*;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import spark.Request;
import spark.Response;
import spark.Route;

/**
 * Runs the catalog HTTP service on port 8091.
 * Provides health, topic search, book details, and catalog updates over HTTP.
 */
public class CatalogServer {

    private static final Gson GSON = new Gson();
    private static final Gson REQUEST_JSON = new GsonBuilder()
            .setStrictness(Strictness.STRICT)
            .create();

    // Process-local on purpose. A restarted backup must obtain a fresh snapshot before serving reads.
    private static volatile boolean ready;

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
                throw new IllegalArgumentException("REPLICA_URL must be an HTTP(S) base URL such as http://catalog-2:8091");
            }
            return new ReplicaConfig(role, peer);
        }
    }

    /**
     * Initializes the database before registering routes and starting HTTP service.
     * A database initialization failure is logged and stops startup.
     *
     * <p>Search returns HTTP 200, including when no books match.
     * Book lookup returns HTTP 200 for an existing book, 404 for a missing book,
     * and 400 when the ID is not a positive integer representable as a Java int.
     * Database query failures return HTTP 500 with a JSON error, without exposing
     * SQL details.
     *
     * <p>
     * The health route reports service availability, not a live database check.
     *
     * @param args command-line arguments; not used
     */
    public static void main(String[] args) {
        ReplicaConfig replica = ReplicaConfig.fromEnvironment();

        try {
            CatalogDatabase.initialize();
            System.out.println("Catalog database initialized successfully!");
        } catch (SQLException e) {
            System.err.println(
                    "Cannot initialize catalog database: " + e.getMessage()
            );
            return;
        }
        var sync = replica.role() == ReplicaRole.PRIMARY
                ? new CatalogReplication(replica.peerUrl(), System.getenv("REPLICATION_TOKEN")) : null;
        ready = replica.role() != ReplicaRole.BACKUP;
        port(8091);

        get("/health", (req, res) -> {
            res.type("application/json");
            return GSON.toJson(Map.of("status", "UP", "service", "catalog", "role", replica.role(), "ready", ready));
        });

        before((req, res) -> {
            if (!ready && "GET".equals(req.requestMethod()) && !"/health".equals(req.pathInfo())) {
                res.type("application/json");
                halt(503, error(res, 503, "RECOVERING", "Waiting for the primary snapshot."));
            }
        });

        get("/search/:topic", (req, res) -> {
            res.type("application/json");

            String topic = req.params(":topic");

            try {
                List<SearchHit> books = CatalogDatabase.search(topic);
                System.out.println("Catalog search returned " + books.size() + " books");

                res.status(200);
                return GSON.toJson(books);
            } catch (SQLException e) {
                System.err.println("Catalog search failed: " + e.getMessage());

                res.status(500);
                return GSON.toJson(Map.of(
                        "code", "INTERNAL_ERROR",
                        "message", "Could not search books."
                ));
            }
        });



        get("/info/:id", (req, res) -> {
            res.type("application/json");

            int id;

            try {
                id = Integer.parseInt(req.params(":id"));

                if (id <= 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                res.status(400);
                return GSON.toJson(Map.of(
                        "code", "INVALID_BOOK_ID",
                        "message", "Book ID must be a positive integer."
                ));
            }

            try {
                Optional<BookInfo> result = CatalogDatabase.info(id);

                if (result.isPresent()) {
                    System.out.println("Catalog returned details for book " + id);
                    res.status(200);
                    return GSON.toJson(result.get());
                }

                res.status(404);
                return GSON.toJson(Map.of(
                        "code", "BOOK_NOT_FOUND",
                        "message", "Book not found."
                ));
            } catch (SQLException e) {
                System.err.println("Catalog info failed: " + e.getMessage());

                res.status(500);
                return GSON.toJson(Map.of(
                        "code", "INTERNAL_ERROR",
                        "message", "Could not retrieve book details."
                ));
            }
        });




        post("/books/:id/decrement", directWrite(replica.role(), sync, (req, res) -> {
            res.type("application/json");

            int id;

            try {
                id = Integer.parseInt(req.params(":id"));

                if (id <= 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                res.status(400);
                return GSON.toJson(Map.of(
                        "code", "INVALID_BOOK_ID",
                        "message", "Book ID must be a positive integer."
                ));
            }

            try {
                String key = req.headers("Idempotency-Key");
                if (key != null && !key.matches("[a-zA-Z0-9._:-]{1,128}")) {
                    return error(res, 400, "INVALID_KEY", "Invalid idempotency key.");
                }
                DecrementResult result = CatalogDatabase.decrement(id, key);
                if (key != null) req.attribute("debitKey", key);

                switch (result.status()) {
                    case SUCCESS -> {
                        res.status(200);
                        return GSON.toJson(result.book().orElseThrow());
                    }

                    case BOOK_NOT_FOUND -> {
                        res.status(404);
                        return GSON.toJson(Map.of(
                                "code", "BOOK_NOT_FOUND",
                                "message", "Book not found."
                        ));
                    }

                    case OUT_OF_STOCK -> {
                        res.status(409);
                        return GSON.toJson(Map.of(
                                "code", "OUT_OF_STOCK",
                                "message", "Book is out of stock."
                        ));
                    }

                    default -> throw new IllegalStateException(
                            "Unexpected decrement status."
                    );
                }

            } catch (IllegalArgumentException e) {
                return error(res, 409, "KEY_CONFLICT", "Purchase key belongs to another book.");
            } catch (SQLException e) {
                System.err.println(
                        "Catalog decrement failed: " + e.getMessage()
                );

                res.status(500);
                return GSON.toJson(Map.of(
                        "code", "INTERNAL_ERROR",
                        "message", "Could not update book stock."
                ));
            }
        }));
        post("/books/:id/increment", directWrite(replica.role(), sync, CatalogServer::increment));
        put("/books/:id/price", directWrite(replica.role(), sync, CatalogServer::updatePrice));
        String token = System.getenv("REPLICATION_TOKEN");
        put("/internal/replicate/bootstrap", (req, res) -> {
            String rejection = authorizeReplica(req, res, replica.role(), token);
            if (rejection != null) return rejection;
            return bootstrap(req, res);
        });
        put("/internal/replicate/books/:id", (req, res) ->
                replicateBook(req, res, replica.role(), token));

        awaitInitialization();
        if (sync != null) sync.start();
        System.out.println("CatalogServer started successfully!");
    }

    // Choose the handler at startup. A backup never runs ordinary write handlers.
    private static Route directWrite(ReplicaRole role, CatalogReplication sync, Route handler) {
        if (sync != null) {
            return (req, res) -> sync.write(updateBookId(req), req, res, handler);
        }
        if (role != ReplicaRole.BACKUP) {
            return handler;
        }
        return (req, res) -> {
            res.type("application/json");
            return error(res, 403, "BACKUP_READ_ONLY", "Send catalog writes to the primary.");
        };
    }

    private static String authorizeReplica(Request request, Response response, ReplicaRole role, String token) {
        response.type("application/json");
        if (role != ReplicaRole.BACKUP) {
            return error(response, 403, "NOT_BACKUP", "Only a backup can receive snapshots.");
        }
        if (token == null || token.isBlank()) {
            return error(response, 503, "REPLICATION_DISABLED", "Replication token is not configured.");
        }
        String supplied = request.headers("X-Replication-Token");
        if (supplied == null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            return error(response, 403, "FORBIDDEN", "Invalid replication credentials.");
        }
        return null;
    }

    private static synchronized String bootstrap(Request request, Response response) {
        try {
            var image = REQUEST_JSON.fromJson(request.body(), CatalogReplication.Bootstrap.class);
            if (image == null) throw new IllegalArgumentException();
            ready = false;
            CatalogReplication.invalidate(0, "reset");
            CatalogDatabase.installBooks(image.books(), image.receipts());
            ready = true;
            return GSON.toJson(Map.of("status", "READY"));
        } catch (IllegalArgumentException | JsonParseException e) {
            return error(response, 400, "INVALID_BOOTSTRAP", "Invalid initial snapshot.");
        } catch (SQLException e) {
            System.err.println("Bootstrap refused: " + e.getMessage());
            return error(response, 409, "BOOTSTRAP_CONFLICT", "Check replica contents.");
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return error(response, 503, "CACHE_UNAVAILABLE", "Cannot clear stale entries.");
        }
    }

    private static synchronized String replicateBook(Request request, Response response, ReplicaRole role, String token) {
        String rejection = authorizeReplica(request, response, role, token);
        if (rejection != null) return rejection;
        if (!ready) return error(response, 503, "RECOVERING", "Waiting for the primary snapshot.");
        int id = updateBookId(request);
        if (id == 0) {
            return error(response, 400, "INVALID_BOOK_ID", "Book ID must be a positive integer.");
        }

        try {
            JsonElement payload = REQUEST_JSON.fromJson(request.body(), JsonElement.class);
            double price = readPrice(payload);
            int quantity = numericField(payload, "quantity").intValueExact();
            long version = numericField(payload, "version").longValueExact();
            if (quantity < 0 || version < 1) throw new IllegalArgumentException();
            long eviction = CatalogReplication.invalidate(id, "evict");
            response.header("X-Backup-Eviction-Us", Long.toString(eviction));
            var debit = REQUEST_JSON.fromJson(payload.getAsJsonObject().get("debit"), CatalogDatabase.Debit.class);
            var status = CatalogDatabase.applyReplicatedUpdate(id, price, quantity, version, debit);
            return switch (status) {
                case APPLIED, DUPLICATE -> {
                    response.status(200);
                    yield GSON.toJson(Map.of("status", status, "id", id, "version", version));
                }
                case STALE -> error(response, 409, "STALE", "Backup already has a newer version.");
                case CONFLICT -> error(response, 409, "CONFLICT", "Different data for the same version.");
                case BOOK_NOT_FOUND -> error(response, 404, "BOOK_NOT_FOUND", "Book not found.");
            };
        } catch (IllegalArgumentException | ArithmeticException | JsonParseException e) {
            return error(response, 400, "INVALID_SNAPSHOT",
                    "Expected a non-negative price, non-negative integer quantity and positive integer version.");
        } catch (SQLException e) {
            System.err.println("Catalog replication failed: " + e.getMessage());
            return error(response, 500, "INTERNAL_ERROR", "Could not apply book snapshot.");
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return error(response, 503, "CACHE_UNAVAILABLE", "Could not invalidate cached data.");
        }
    }

    private static String increment(Request request, Response response) {
        response.type("application/json");
        int id = updateBookId(request);
        if (id == 0) {
            return error(response, 400, "INVALID_BOOK_ID", "Book ID must be a positive integer.");
        }

        int quantity;
        try {
            quantity = numericField(REQUEST_JSON.fromJson(request.body(), JsonElement.class), "quantity").intValueExact();
            if (quantity <= 0) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException | ArithmeticException | JsonParseException e) {
            return error(response, 400, "INVALID_QUANTITY",
                    "Quantity must be a positive 32-bit integer.");
        }

        try {
            Optional<BookInfo> updated = CatalogDatabase.increment(id, quantity);
            if (updated.isPresent()) {
                return GSON.toJson(updated.get());
            }
            // Catalog has no book deletion operation. A failed guarded update
            // for an existing ID means the requested increase exceeded the limit.
            if (CatalogDatabase.info(id).isPresent()) {
                return error(response, 409, "STOCK_LIMIT_EXCEEDED",
                        "The increase would exceed the maximum stock quantity.");
            }
            return error(response, 404, "BOOK_NOT_FOUND", "Book not found.");
        } catch (SQLException e) {
            System.err.println("Catalog increment failed: " + e.getMessage());
            return error(response, 500, "INTERNAL_ERROR", "Could not update book stock.");
        }
    }

    private static String updatePrice(Request request, Response response) {
        response.type("application/json");
        int id = updateBookId(request);
        if (id == 0) {
            return error(response, 400, "INVALID_BOOK_ID", "Book ID must be a positive integer.");
        }

        double price;
        try {
            price = readPrice(REQUEST_JSON.fromJson(request.body(), JsonElement.class));
        } catch (IllegalArgumentException | JsonParseException e) {
            return error(response, 400, "INVALID_PRICE",
                    "Price must be a non-negative number representable by the catalog.");
        }

        try {
            Optional<BookInfo> updated = CatalogDatabase.updatePrice(id, price);
            if (updated.isPresent()) {
                return GSON.toJson(updated.get());
            }
            return error(response, 404, "BOOK_NOT_FOUND", "Book not found.");
        } catch (SQLException e) {
            System.err.println("Catalog price update failed: " + e.getMessage());
            return error(response, 500, "INTERNAL_ERROR", "Could not update book price.");
        }
    }

    private static int updateBookId(Request request) {
        try {
            return Math.max(0, Integer.parseInt(request.params(":id")));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double readPrice(JsonElement payload) {
        BigDecimal value = numericField(payload, "price");
        double price = value.doubleValue();
        if (value.signum() < 0 || !Double.isFinite(price) || (price == 0 && value.signum() != 0)) {
            throw new IllegalArgumentException();
        }
        return price;
    }

    private static BigDecimal numericField(JsonElement payload, String name) {
        JsonElement field = payload != null && payload.isJsonObject()
                ? payload.getAsJsonObject().get(name)
                : null;
        if (field == null || !field.isJsonPrimitive() || !field.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected a JSON number for " + name);
        }
        return field.getAsBigDecimal();
    }

    private static String error(Response response, int status, String code, String message) {
        response.status(status);
        return GSON.toJson(Map.of("code", code, "message", message));
    }
}
