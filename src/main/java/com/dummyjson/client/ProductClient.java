package com.dummyjson.client;

import com.dummyjson.client.ProductResult.Outcome;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

/**
 * A small client for GET /products/{id} — the "app code" that the tests check.
 *
 * Rules (this is what "graceful handling" means here):
 *  - never throws: every failure becomes a ProductResult with an Outcome
 *  - each request has a time limit (default 2 s)
 *  - a 5xx is retried once after a short pause; 4xx and timeouts are not retried
 *  - a 200 with a broken body is MALFORMED, not OK
 */
public class ProductClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String baseUrl;
    private final Duration timeout;
    private final int maxAttempts;
    private final Duration retryPause;
    private final HttpClient http;

    public ProductClient(String baseUrl) {
        this(baseUrl, Duration.ofSeconds(2), 2, Duration.ofMillis(200));
    }

    public ProductClient(String baseUrl, Duration timeout, int maxAttempts, Duration retryPause) {
        this.baseUrl = baseUrl.replaceAll("/$", "");
        this.timeout = timeout;
        this.maxAttempts = maxAttempts;
        this.retryPause = retryPause;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    public ProductResult getProduct(int id) {
        return fetch("/products/" + id);
    }

    /** Any product path, e.g. "/products/1?delay=3000" for the real API's slow mode. */
    public ProductResult fetch(String path) {
        long start = System.currentTimeMillis();
        int attempt = 0;
        ProductResult last = null;

        while (attempt < maxAttempts) {
            attempt++;
            last = tryOnce(path, attempt, start);
            if (last.outcome() != Outcome.SERVER_ERROR) return last;
            if (attempt < maxAttempts) pause();
        }
        return last;
    }

    private ProductResult tryOnce(String path, int attempt, long start) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            String body = response.body();

            if (status >= 500) return result(Outcome.SERVER_ERROR, null, "HTTP " + status, attempt, start);
            if (status == 404) return result(Outcome.NOT_FOUND, null, messageFrom(body), attempt, start);
            if (status != 200) return result(Outcome.SERVER_ERROR, null, "Unexpected HTTP " + status, attempt, start);

            return parse(body, attempt, start);

        } catch (HttpTimeoutException e) {
            return result(Outcome.TIMEOUT, null, "No response within " + timeout.toMillis() + " ms", attempt, start);
        } catch (IOException e) {
            return result(Outcome.NETWORK_ERROR, null, e.getClass().getSimpleName() + ": " + e.getMessage(), attempt, start);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return result(Outcome.NETWORK_ERROR, null, "Interrupted", attempt, start);
        }
    }

    private ProductResult parse(String body, int attempt, long start) {
        try {
            Product product = JSON.readValue(body, Product.class);
            if (product == null || !product.hasRequiredFields()) {
                return result(Outcome.MALFORMED, null, "Missing required fields (id, title, price)", attempt, start);
            }
            return result(Outcome.OK, product, null, attempt, start);
        } catch (JsonProcessingException e) {
            return result(Outcome.MALFORMED, null, "Body is not valid JSON: " + e.getOriginalMessage(), attempt, start);
        }
    }

    /** DummyJSON sends {"message": "..."} on errors. Fall back to the raw body if it doesn't. */
    private static String messageFrom(String body) {
        try {
            JsonNode node = JSON.readTree(body);
            if (node != null && node.hasNonNull("message")) return node.get("message").asText();
        } catch (JsonProcessingException ignored) {
            // not JSON, use the text as it is
        }
        return body == null ? "" : body;
    }

    private void pause() {
        try {
            Thread.sleep(retryPause.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ProductResult result(Outcome outcome, Product product, String detail, int attempts, long start) {
        return new ProductResult(outcome, product, detail, attempts, System.currentTimeMillis() - start);
    }
}
