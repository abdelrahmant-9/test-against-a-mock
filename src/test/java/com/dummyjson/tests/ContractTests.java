package com.dummyjson.tests;

import com.dummyjson.client.ProductClient;
import com.dummyjson.client.ProductResult;
import com.dummyjson.client.ProductResult.Outcome;
import org.testng.annotations.Test;

import static io.restassured.RestAssured.given;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;

/**
 * The same checks, run against the mock AND against the real API.
 * If a test passes on the mock but fails on the real API, the mock has drifted.
 * Subclasses only say which base URL to use.
 */
public abstract class ContractTests {

    protected abstract String baseUrl();

    @Test(description = "GET /products/1 returns 200 JSON that matches the product schema")
    public void productMatchesSchema() {
        given().baseUri(baseUrl())
                .when().get("/products/1")
                .then()
                .statusCode(200)
                .contentType(containsString("application/json"))
                .body(matchesJsonSchemaInClasspath("schemas/product.schema.json"))
                .body("id", equalTo(1))
                .body("title", equalTo("Essence Mascara Lash Princess"));
    }

    @Test(description = "GET /products/0 returns 404 with a message field")
    public void unknownProductReturns404Message() {
        given().baseUri(baseUrl())
                .when().get("/products/0")
                .then()
                .statusCode(404)
                .body("message", equalTo("Product with id '0' not found"));
    }

    @Test(description = "The client reads product 1 as OK")
    public void clientReadsProduct() {
        ProductResult result = new ProductClient(baseUrl()).getProduct(1);
        assertEquals(result.outcome(), Outcome.OK, String.valueOf(result));
        assertEquals(result.product().category(), "beauty");
    }

    @Test(description = "The client reports product 0 as NOT_FOUND with the server's message")
    public void clientReportsNotFound() {
        ProductResult result = new ProductClient(baseUrl()).getProduct(0);
        assertEquals(result.outcome(), Outcome.NOT_FOUND);
        assertEquals(result.detail(), "Product with id '0' not found");
    }
}
