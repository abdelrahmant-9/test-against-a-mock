package com.dummyjson.client;

/**
 * What the client returns instead of throwing.
 * The app can show a proper message for every outcome, and never crashes on a bad response.
 */
public record ProductResult(Outcome outcome, Product product, String detail, int attempts, long millis) {

    public enum Outcome {
        OK,             // 200 with a valid product
        NOT_FOUND,      // 404, the server's message is in detail
        SERVER_ERROR,   // 5xx, still failing after the retry
        TIMEOUT,        // no answer within the time limit
        MALFORMED,      // 200 but the body is not valid JSON or misses required fields
        NETWORK_ERROR   // connection refused / reset
    }

    public boolean isOk() {
        return outcome == Outcome.OK;
    }
}
