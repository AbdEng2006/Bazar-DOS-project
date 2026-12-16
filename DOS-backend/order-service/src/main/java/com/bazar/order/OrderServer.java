package com.bazar.order;

import static spark.Spark.*;
import java.sql.SQLException;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpResponse;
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



        post("/purchase/:id", (req, res) -> {
            res.type("application/json");

            int bookId;

            try {
                bookId = Integer.parseInt(req.params(":id"));

                if (bookId <= 0) {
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
                HttpResponse<String> catalogResponse =
                        CatalogClient.decrementStock(bookId);

                int catalogStatus = catalogResponse.statusCode();

                if (catalogStatus == 404 || catalogStatus == 409) {
                    res.status(catalogStatus);
                    return catalogResponse.body();
                }

                if (catalogStatus != 200) {
                    res.status(502);
                    return GSON.toJson(Map.of(
                            "code", "CATALOG_ERROR",
                            "message", "Catalog could not process the purchase."
                    ));
                }

                // Stock was successfully decremented in Catalog.
                // Read the updated book details returned by Catalog.

                // Catalog successfully decremented the stock.
                // Validate its response before saving the order.
                com.google.gson.JsonObject book;
                String title;
                int remainingQuantity;

                try {
                    book = GSON.fromJson(
                            catalogResponse.body(),
                            com.google.gson.JsonObject.class
                    );

                    if (book == null
                            || !book.has("title")
                            || !book.has("quantity")
                            || book.get("title").isJsonNull()
                            || book.get("quantity").isJsonNull()) {

                        throw new IllegalStateException(
                                "Catalog response is missing required fields."
                        );
                    }

                    title = book.get("title").getAsString();
                    remainingQuantity = book.get("quantity").getAsInt();

                    if (title.isBlank() || remainingQuantity < 0) {
                        throw new IllegalStateException(
                                "Catalog returned invalid book data."
                        );
                    }

                } catch (RuntimeException e) {
                    System.err.println(
                            "Invalid Catalog response: " + e.getMessage()
                    );

                    res.status(502);
                    return GSON.toJson(Map.of(
                            "code", "INVALID_CATALOG_RESPONSE",
                            "message", "Catalog returned invalid book data."
                    ));
                }

                // Save the order only after validating the response.
                long orderId = OrderDatabase.saveOrder(bookId);
                System.out.println("bought book " + title);

                res.status(201);
                return GSON.toJson(Map.of(
                        "orderId", orderId,
                        "title", title,
                        "quantity", remainingQuantity
                ));

            } catch (IOException e) {
                System.err.println(
                        "Catalog communication failed: " + e.getMessage()
                );

                res.status(503);
                return GSON.toJson(Map.of(
                        "code", "CATALOG_UNAVAILABLE",
                        "message", "Catalog Service is unavailable."
                ));

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                res.status(503);
                return GSON.toJson(Map.of(
                        "code", "REQUEST_INTERRUPTED",
                        "message", "Purchase request was interrupted."
                ));

            } catch (SQLException e) {
                System.err.println(
                        "Order save failed: " + e.getMessage()
                );

                res.status(500);
                return GSON.toJson(Map.of(
                        "code", "ORDER_SAVE_FAILED",
                        "message", "Could not save the order."
                ));
            }
        });



        awaitInitialization();
        System.out.println("OrderServer started successfully!");
    }
}
