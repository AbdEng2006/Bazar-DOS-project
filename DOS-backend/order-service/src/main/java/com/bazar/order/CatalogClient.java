package com.bazar.order;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Handles HTTP communication between the Order Service
 * and the Catalog Service.
 */
public class CatalogClient {

    private static final String CATALOG_BASE_URL =
            System.getenv().getOrDefault(
                    "CATALOG_URL",
                    "http://localhost:8091"
            );


    private static final HttpClient HTTP_CLIENT =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

    /**
     * Requests the Catalog Service to decrement a book's
     * stock by one.
     *
     * Returns the HTTP response without modifying its
     * status code or JSON body.
     *
     * @param bookId the ID of the book to purchase
     * @return the HTTP response from the Catalog Service
     * @throws IOException if HTTP communication fails
     * @throws InterruptedException if the request is interrupted
     */
    public static HttpResponse<String> decrementStock(int bookId, String key)
            throws IOException, InterruptedException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        CATALOG_BASE_URL
                                + "/books/"
                                + bookId
                                + "/decrement"
                ))
                .header("Idempotency-Key", key)
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        return HTTP_CLIENT.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
