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
 * Sends HTTP requests from the Frontend Service to the Catalog Service.
 */
public class CatalogClient {


    private static final String CATALOG_BASE_URL =
            System.getenv().getOrDefault(
                    "CATALOG_URL",
                    "http://localhost:8091"
            );

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * Searches the catalog and returns its HTTP status and response body.
     *
     * @param topic the topic as plain text
     * @return the response from the Catalog Service
     * @throws IOException if HTTP communication fails
     * @throws InterruptedException if the request is interrupted
     */
    public static HttpResponse<String> search(String topic)
            throws IOException, InterruptedException {

        String encodedTopic = URLEncoder.encode(topic, StandardCharsets.UTF_8)
                .replace("+", "%20");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(CATALOG_BASE_URL + "/search/" + encodedTopic))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }


    /**
     * Requests book details and returns the Catalog Service response.
     *
     * @param id the book ID as received from the request path
     * @return the response from the Catalog Service
     * @throws IOException if HTTP communication fails
     * @throws InterruptedException if the request is interrupted
     */
    public static HttpResponse<String> info(String id)
            throws IOException, InterruptedException {

        String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8)
                .replace("+", "%20");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(CATALOG_BASE_URL + "/info/" + encodedId))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    static HttpResponse<String> update(String id, String operation, String method, String body)
            throws IOException, InterruptedException {
        String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(CATALOG_BASE_URL + "/books/" + encodedId + "/" + operation))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
