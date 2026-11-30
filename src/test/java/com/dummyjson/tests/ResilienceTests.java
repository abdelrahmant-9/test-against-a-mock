package com.dummyjson.tests;

import com.dummyjson.client.ProductClient;
import com.dummyjson.client.ProductResult;
import com.dummyjson.client.ProductResult.Outcome;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * One test per failure mode: the client must turn each one into a clear outcome,
 * without throwing, and within its time limit.
 */
@Test(groups = "mock")
public class ResilienceTests {

    private WireMockServer mock;
    private ProductClient client;

    @BeforeClass(alwaysRun = true)
    public void startMock() {
        mock = MockServer.start();
        client = new ProductClient(mock.baseUrl());
    }

    @BeforeMethod(alwaysRun = true)
    public void resetMock() {
        mock.resetRequests();   // so verify() only counts this test's calls
        mock.resetScenarios();  // so the flaky stub starts from "fail first" again
    }

    @Test(description = "Success: 200 with a full product is parsed")
    public void successReturnsProduct() {
        ProductResult result = client.getProduct(1);

        assertEquals(result.outcome(), Outcome.OK);
        assertEquals(result.product().id(), 1);
        assertEquals(result.product().title(), "Essence Mascara Lash Princess");
        assertEquals(result.product().price(), 9.99);
        assertEquals(result.attempts(), 1);
    }

    @Test(description = "500: retried once, then reported as SERVER_ERROR, no exception")
    public void serverErrorIsRetriedOnceThenReported() {
        ProductResult result = client.getProduct(9500);

        assertEquals(result.outcome(), Outcome.SERVER_ERROR);
        assertEquals(result.detail(), "HTTP 500");
        assertNull(result.product());
        assertEquals(result.attempts(), 2);
        mock.verify(2, getRequestedFor(urlPathEqualTo("/products/9500")));
    }

    @Test(description = "Timeout: server answers after 5 s, client gives up at 2 s and does not retry")
    public void slowResponseBecomesTimeout() {
        ProductResult result = client.getProduct(9504);

        assertEquals(result.outcome(), Outcome.TIMEOUT);
        assertEquals(result.attempts(), 1);
        assertTrue(result.millis() < 3000, "Client waited " + result.millis() + " ms, limit is 2000 ms");
        mock.verify(1, getRequestedFor(urlPathEqualTo("/products/9504")));
    }

    @Test(description = "Malformed: 200 with a body cut in half is MALFORMED, not OK and not a crash")
    public void truncatedJsonIsMalformed() {
        ProductResult result = client.getProduct(9422);

        assertEquals(result.outcome(), Outcome.MALFORMED);
        assertTrue(result.detail().startsWith("Body is not valid JSON"), result.detail());
        assertNull(result.product());
    }

    @Test(description = "Malformed: valid JSON without title and price is MALFORMED")
    public void missingFieldsIsMalformed() {
        ProductResult result = client.getProduct(9423);

        assertEquals(result.outcome(), Outcome.MALFORMED);
        assertEquals(result.detail(), "Missing required fields (id, title, price)");
    }

    @Test(description = "404: not retried, the server's message is passed on")
    public void notFoundKeepsServerMessage() {
        ProductResult result = client.getProduct(0);

        assertEquals(result.outcome(), Outcome.NOT_FOUND);
        assertEquals(result.detail(), "Product with id '0' not found");
        assertEquals(result.attempts(), 1);
    }

    @Test(description = "Flaky: first call 503, second call 200, so the retry recovers")
    public void retryRecoversFromOneFailure() {
        ProductResult result = client.getProduct(9503);

        assertTrue(result.isOk(), "Expected OK after retry, got " + result);
        assertEquals(result.attempts(), 2);
        assertNotNull(result.product());
    }

    @Test(description = "Connection reset: reported as NETWORK_ERROR, no exception")
    public void droppedConnectionIsNetworkError() {
        ProductResult result = client.getProduct(9000);

        assertEquals(result.outcome(), Outcome.NETWORK_ERROR);
        assertFalse(result.isOk());
    }
}
