package com.dummyjson.tests;

import com.github.tomakehurst.wiremock.WireMockServer;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

/**
 * Starts WireMock with the stub files in src/test/resources/wiremock/mappings.
 * One server for the whole run, on a free port.
 */
public final class MockServer {

    private static WireMockServer server;

    private MockServer() {
    }

    public static synchronized WireMockServer start() {
        if (server == null) {
            server = new WireMockServer(options()
                    .dynamicPort()
                    .usingFilesUnderClasspath("wiremock"));
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        }
        return server;
    }

    public static String baseUrl() {
        return start().baseUrl();
    }
}
