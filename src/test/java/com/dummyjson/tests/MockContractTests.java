package com.dummyjson.tests;

import org.testng.annotations.Test;

/** The contract checks against the WireMock server. */
@Test(groups = "mock")
public class MockContractTests extends ContractTests {

    @Override
    protected String baseUrl() {
        return MockServer.baseUrl();
    }
}
