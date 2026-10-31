package com.bazar.frontend;

import static spark.Spark.*;

public class FrontendServer {

    public static void main(String[] args) {

        System.out.println("Starting FrontendServer...");

        try {
            port(8090);

            get("/health", (req, res) -> {
                res.type("application/json");
                return "{\"status\":\"UP\",\"service\":\"frontend\"}";
            });

            awaitInitialization();
            System.out.println("FrontendServer started successfully!");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
