package com.bazar.order;

import static spark.Spark.*;

public class OrderServer {

    public static void main(String[] args) {

        port(8092);

        get("/health", (req, res) -> {
            res.type("application/json");
            return "{\"status\":\"UP\",\"service\":\"order\"}";
        });

        awaitInitialization();
        System.out.println("OrderServer started successfully!");
    }
}
