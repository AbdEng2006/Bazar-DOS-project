package com.bazar.catalog;

import static spark.Spark.*;

public class CatalogServer {

    public static void main(String[] args) {

        port(8091);

        get("/health", (req, res) -> {
            res.type("application/json");
            return "{\"status\":\"UP\",\"service\":\"catalog\"}";
        });

        awaitInitialization();
        System.out.println("CatalogServer started successfully!");
    }
}
