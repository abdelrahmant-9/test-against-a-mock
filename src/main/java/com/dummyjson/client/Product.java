package com.dummyjson.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The fields of a product that the client actually uses.
 * The API sends ~20 more fields; they are ignored on purpose, so a new field on the server does not break us.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Product(Integer id, String title, Double price, Integer stock, String category) {

    /** A product without these fields is useless to the app, so it counts as a malformed response. */
    public boolean hasRequiredFields() {
        return id != null && title != null && !title.isBlank() && price != null;
    }
}
