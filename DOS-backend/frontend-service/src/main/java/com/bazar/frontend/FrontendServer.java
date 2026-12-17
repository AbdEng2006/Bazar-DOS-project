package com.bazar.frontend;
import java.io.IOException;
import java.net.http.HttpResponse;
import static spark.Spark.*;
import spark.Request;
import spark.Response;

public class FrontendServer {

    public static void main(String[] args) {

        System.out.println("Starting FrontendServer...");

        try {
            port(8090);

            get("/health", (req, res) -> {
                res.type("application/json");
                return "{\"status\":\"UP\",\"service\":\"frontend\"}";
            });

            var cache = new BookCache();
            String token = System.getenv().getOrDefault("REPLICATION_TOKEN", "");
            post("/internal/cache/:id/:phase", (req, res) -> {
                res.type("application/json");
                if (token.isBlank() || !token.equals(req.headers("X-Replication-Token"))) {
                    res.status(403);
                    return "{\"code\":\"FORBIDDEN\"}";
                }
                String phase = req.params(":phase");
                if (!java.util.Set.of("begin", "end", "evict", "reset").contains(phase)) {
                    res.status(400);
                    return "{\"code\":\"INVALID_PHASE\"}";
                }
                cache.invalidate(req.params(":id"), phase);
                return "{\"status\":\"OK\"}";
            });

            get("/search/:topic", (req, res) -> {
                res.type("application/json");

                String topic = req.params(":topic");

                try {
                    return cache.read(topic, true, res);
                } catch (IOException e) {
                    System.err.println("Catalog search request failed: " + e.getMessage());

                    res.status(503);
                    return """
                {"code":"CATALOG_UNAVAILABLE","message":"Catalog Service is unavailable."}
                """;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();

                    res.status(503);
                    return """
                {"code":"REQUEST_INTERRUPTED","message":"Search request was interrupted."}
                """;
                }
            });

            get("/info/:id", (req, res) -> {
                res.type("application/json");

                String id = req.params(":id");

                try {
                    return cache.read(id, false, res);
                } catch (IOException e) {
                    System.err.println("Catalog info request failed: " + e.getMessage());

                    res.status(503);
                    return """
                {"code":"CATALOG_UNAVAILABLE","message":"Catalog Service is unavailable."}
                """;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();

                    res.status(503);
                    return """
                {"code":"REQUEST_INTERRUPTED","message":"Book info request was interrupted."}
                """;
                }
            });

            post("/purchase/:id", (req, res) -> {
                res.type("application/json");

                String id = req.params(":id");

                try {
                    String key = req.headers("Idempotency-Key");
                    if (key == null) key = java.util.UUID.randomUUID().toString();
                    res.header("Idempotency-Key", key);
                    HttpResponse<String> orderResponse = OrderClient.purchase(id, key);
                    return forwardResponse(res, orderResponse);
                } catch (IOException e) {
                    System.err.println("Order purchase request failed: " + e.getMessage());

                    res.status(503);
                    return """
                {"code":"ORDER_UNAVAILABLE","message":"Could not confirm the purchase outcome."}
                """;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();

                    res.status(503);
                    return """
                {"code":"REQUEST_INTERRUPTED","message":"Could not confirm the purchase outcome."}
                """;
                }
            });

            post("/books/:id/increment", (req, res) -> forwardCatalogUpdate(req, res, "increment"));
            put("/books/:id/price", (req, res) -> forwardCatalogUpdate(req, res, "price"));

            awaitInitialization();
            System.out.println("FrontendServer started successfully!");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String forwardResponse(Response response, HttpResponse<String> upstream) {
        // Report the actual responding service without advancing the read counter.
        response.header("X-Backend", upstream.uri().getAuthority());
        System.out.printf("%s %s -> %s HTTP %d%n", upstream.request().method(),
                upstream.uri().getRawPath(), upstream.uri().getAuthority(), upstream.statusCode());
        upstream.headers().firstValue("X-Invalidation-Us")
                .ifPresent(value -> response.header("X-Invalidation-Us", value));
        upstream.headers().firstValue("X-Cache-Callbacks-Us")
                .ifPresent(value -> response.header("X-Cache-Callbacks-Us", value));
        response.status(upstream.statusCode());
        return upstream.body();
    }

    private static String forwardCatalogUpdate(Request request, Response response, String operation) {
        response.type("application/json");
        try {
            HttpResponse<String> upstream = CatalogClient.update(
                    request.params(":id"), operation, request.requestMethod(), request.body());
            return forwardResponse(response, upstream);
        } catch (IOException e) {
            System.err.println("Catalog " + operation + " request failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        response.status(503);
        return """
                {"code":"CATALOG_UNAVAILABLE","message":"Could not confirm the catalog update. Check the current values before trying again."}
                """;
    }
}
