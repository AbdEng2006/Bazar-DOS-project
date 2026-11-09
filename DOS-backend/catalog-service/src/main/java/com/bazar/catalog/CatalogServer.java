package com.bazar.catalog;
import java.sql.SQLException;
import static spark.Spark.*;
import com.google.gson.Gson;
import java.util.List;
import java.util.Map;

/**
 * Runs the catalog HTTP service on port 8091.
 * Provides a static health response and topic search results as JSON.
 */
public class CatalogServer {

    private static final Gson GSON = new Gson();

    /**
     * Initializes the database before registering routes and starting HTTP service.
     * A database initialization failure is logged and stops startup. Search query
     * failures return HTTP 500 with a JSON error, without exposing SQL details.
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

        awaitInitialization();
        System.out.println("CatalogServer started successfully!");
    }
}
