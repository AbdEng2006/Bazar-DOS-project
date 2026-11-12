package com.bazar.catalog;
import java.sql.SQLException;
import static spark.Spark.*;
import com.google.gson.Gson;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runs the catalog HTTP service on port 8091.
 * Provides health, topic search, and book details endpoints with JSON responses.
 */
public class CatalogServer {

    private static final Gson GSON = new Gson();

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

        try {
            CatalogDatabase.initialize();
            System.out.println("Catalog database initialized successfully!");
        } catch (SQLException e) {
            System.err.println(
                    "Cannot initialize catalog database: " + e.getMessage()
            );
            return;
        }
        port(8091);

        get("/health", (req, res) -> {
            res.type("application/json");
            return "{\"status\":\"UP\",\"service\":\"catalog\"}";
        });

        get("/search/:topic", (req, res) -> {
            res.type("application/json");

            String topic = req.params(":topic");

            try {
                List<SearchHit> books = CatalogDatabase.search(topic);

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




        post("/books/:id/decrement", (req, res) -> {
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
                DecrementResult result = CatalogDatabase.decrement(id);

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
        });
        awaitInitialization();
        System.out.println("CatalogServer started successfully!");
    }
}
