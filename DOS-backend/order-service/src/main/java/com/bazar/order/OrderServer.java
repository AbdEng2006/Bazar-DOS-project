package com.bazar.order;

import static spark.Spark.*;
import java.sql.SQLException;

public class OrderServer {

    public static void main(String[] args) {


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
            return "{\"status\":\"UP\",\"service\":\"order\"}";
        });


        post("/purchase/:id", (req, res) -> {
            String bookId = req.params(":id");

            res.type("application/json");
            res.status(501);

            return "{\"code\":\"NOT_IMPLEMENTED\",\"message\":\"Purchase processing is not implemented yet.\"}";
        });


        awaitInitialization();
        System.out.println("OrderServer started successfully!");
    }
}
