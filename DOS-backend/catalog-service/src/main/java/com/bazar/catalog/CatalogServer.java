package com.bazar.catalog;
import java.sql.SQLException;
import static spark.Spark.*;

public class CatalogServer {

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

        awaitInitialization();
        System.out.println("CatalogServer started successfully!");
    }
}
