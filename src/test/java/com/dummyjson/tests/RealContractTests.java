package com.dummyjson.tests;

import com.dummyjson.client.ProductClient;
import com.dummyjson.client.ProductResult;
import com.dummyjson.client.ProductResult.Outcome;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/**
 * The same contract checks against the real API (https://dummyjson.com),
 * plus the one failure mode the real API CAN produce on demand: a slow response.
 *
 * Run with: mvn test -Dgroups=real
 */
@Test(groups = "real")
public class RealContractTests extends ContractTests {

    static final String REAL_API = System.getProperty("realApi", "https://dummyjson.com");

    @Override
    protected String baseUrl() {
        return REAL_API;
    }

    @Test(description = "Real API with ?delay=3000 answers late, so the client reports TIMEOUT just like with the mock")
    public void realSlowResponseBecomesTimeout() {
        ProductResult result = new ProductClient(REAL_API).fetch("/products/1?delay=3000");

        assertEquals(result.outcome(), Outcome.TIMEOUT, String.valueOf(result));
        assertEquals(result.attempts(), 1);
        assertTrue(result.millis() < 3000, "Client waited " + result.millis() + " ms");
    }
}
