package com.bazar.frontend;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Sends purchase requests from the Frontend Service to the Order Service.
 */
public class OrderClient {

    private static final String ORDER_BASE_URL =
            System.getenv().getOrDefault(
                    "ORDER_URL",
                    "http://localhost:8092"
            );

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * Forwards a purchase request and returns the Order Service response.
     *
     * @param id the book ID from the request path
     * @return the response from the Order Service
     * @throws IOException if HTTP communication fails
     * @throws InterruptedException if the request is interrupted
     */
    public static HttpResponse<String> purchase(String id)
            throws IOException, InterruptedException {

        String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8)
                .replace("+", "%20");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ORDER_BASE_URL + "/purchase/" + encodedId))
                .timeout(Duration.ofSeconds(20))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }
}