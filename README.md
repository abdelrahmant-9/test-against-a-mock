# Test Against A Mock You Built

A mock server built with WireMock, used to test the failures a real API won't produce on demand: server errors, timeouts and broken responses. The same contract tests then run against the real API to show where the mock and reality differ.

**Real API:** [DummyJSON](https://dummyjson.com) `GET /products/{id}` · **Stack:** Java 17 · Maven · TestNG · WireMock 3 · REST Assured · GitHub Actions

## Results

| Suite | Target | Command | Result |
|---|---|---|---|
| Resilience tests (8) | Mock | `mvn test` | ✅ 8/8 |
| Contract tests (4) | Mock | `mvn test` | ✅ 4/4 |
| Contract tests (4) + real timeout (1) | Real API | `mvn test -Dgroups=real` | ✅ 5/5 |
| Mock vs real comparison | Both | `mvn test -Dgroups=compare` | Report: [`reports/mock-vs-real.md`](reports/mock-vs-real.md) |

**Main findings** ([full notes](docs/mock-vs-reality.md)):

- **4 of the 5 failure modes can only be tested on the mock.** The real API never sends a 500, a broken body, a flaky 503 or a dropped connection.
- **The timeout is confirmed by reality.** DummyJSON's `?delay=3000` makes the client give up at 2 s, the same as the mock's 5 s stub.
- **The mock hid a client bug.** The real API rate-limits (`x-ratelimit-limit: 100`), but the mock never sends a 429. The client would retry a 429 straight away and make the rate limiting worse.

## What is tested

The code under test is a small API client, [`ProductClient`](src/main/java/com/dummyjson/client/ProductClient.java). It never throws: every response becomes a `ProductResult` with one outcome, and the tests check that each failure lands on the right one:

| Failure mode | Mock stub | Expected outcome | Also checked |
|---|---|---|---|
| Success | `/products/1`, body recorded from the real API | `OK` | parsed id, title, price |
| **500 server error** | `/products/9500` | `SERVER_ERROR` | retried exactly once (`verify(2, …)`) |
| **Timeout** | `/products/9504`, 5 s delay | `TIMEOUT` | gives up in under 3 s, not retried |
| **Malformed body** (cut JSON) | `/products/9422` | `MALFORMED` | no exception |
| **Malformed body** (missing fields) | `/products/9423` | `MALFORMED` | — |
| 404 | `/products/0` | `NOT_FOUND` | server message passed on, not retried |
| Flaky (503, then 200) | `/products/9503`, WireMock scenario | `OK` | recovered on attempt 2 |
| Connection reset | `/products/9000`, WireMock fault | `NETWORK_ERROR` | no exception |

The stubs are plain JSON files in [`src/test/resources/wiremock/mappings`](src/test/resources/wiremock/mappings). You can also run them as a standalone mock server:

```bash
java -jar wiremock-standalone-3.13.2.jar --root-dir src/test/resources/wiremock --port 8089
curl -i localhost:8089/products/9500
```

## Run it

Requires Java 17+ and Maven.

```bash
mvn test                       # mock only: fast, works offline
mvn test -Dgroups=real         # same contract against https://dummyjson.com
mvn test -Dgroups=compare      # writes reports/mock-vs-real.md
```

## Project layout

```
src/main/java/com/dummyjson/client/
├── ProductClient.java          the client: timeout, one retry on 5xx, never throws
├── ProductResult.java          outcome + product + detail + attempts + time
└── Product.java                the fields the client needs
src/test/java/com/dummyjson/tests/
├── MockServer.java             starts WireMock with the stub files
├── ResilienceTests.java        one test per failure mode          (group: mock)
├── ContractTests.java          shared checks: schema, 404, client  (abstract)
├── MockContractTests.java      ContractTests against the mock      (group: mock)
├── RealContractTests.java      ContractTests against the real API  (group: real)
└── MockVsRealComparisonTest    same requests to both, writes diff  (group: compare)
src/test/resources/
├── wiremock/mappings/          9 stub files
├── wiremock/__files/           product-1.json recorded from the real API
└── schemas/product.schema.json
docs/mock-vs-reality.md         where the mock and reality diverged, and what to do about it
.github/workflows/tests.yml     mock on every push, real API every Monday
```

## Design decisions

- **Test a client, not just the server.** The card says "assert graceful handling", and handling happens in the client. So the project includes a small client with clear rules (2 s timeout, one retry on 5xx only, never throw), and the tests check those rules.
- **The success body was recorded from the real API**, not typed by hand. The comparison test then proves it is still identical.
- **Magic ids for failures** (9500, 9504, 9422 …) instead of changing stubs inside each test. Every failure is visible as a file, and the standalone mock server behaves the same as the one in the tests.
- **One contract, two targets.** `ContractTests` is abstract, and the mock and real subclasses only change the base URL. If a contract test passes on the mock and fails on the real API, the mock has drifted.
- **Drift is checked on a schedule.** GitHub Actions runs the real-API tests and the comparison every Monday, not only when someone remembers.

## Limitations

- DummyJSON is a public demo API, so "reality" here is still someone else's test server, not a production system.
- The 429 gap is documented but not fixed in the client yet (next step: add a 429 stub and stop retrying).
- Only `GET /products/{id}` is covered.
