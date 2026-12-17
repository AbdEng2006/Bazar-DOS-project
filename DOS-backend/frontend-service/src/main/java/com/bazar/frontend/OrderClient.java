package com.bazar.frontend;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends purchase requests from the Frontend Service to the Order Service.
 */
public class OrderClient {

    private static final String ORDER_BASE_URL =
            System.getenv().getOrDefault(
                    "ORDER_URL",
                    "http://localhost:8092"
            );

    private static final String SECONDARY = System.getenv().getOrDefault("ORDER_SECONDARY_URL", ORDER_BASE_URL);
    private static final AtomicInteger NEXT = new AtomicInteger();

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
    public static HttpResponse<String> purchase(String id, String key)
            throws IOException, InterruptedException {

        String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8)
                .replace("+", "%20");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create((NEXT.getAndUpdate(i -> 1 - i) == 0 ? ORDER_BASE_URL : SECONDARY) + "/purchase/" + encodedId))
                .header("Idempotency-Key", key)
                .timeout(Duration.ofSeconds(20))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }
}