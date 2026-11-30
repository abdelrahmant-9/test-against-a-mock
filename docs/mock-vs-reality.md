# Mock vs Reality: Where They Diverged

**Compared on:** 30 Nov 2026 · **Real API:** https://dummyjson.com · **Raw output:** [`reports/mock-vs-real.md`](../reports/mock-vs-real.md) (from `mvn test -Dgroups=compare`)

The mock exists to produce failures the real API will not give me on demand. So some differences are the whole point. Others are gaps, where the mock is simpler than reality and could hide a bug. This page sorts every difference I found into one of the two.

## 1. What matches (the contract)

The same 4 contract tests pass on both the mock and the real API (`MockContractTests` and `RealContractTests`):

| Check | Mock | Real |
|---|---|---|
| `GET /products/1`: 200, JSON, matches `product.schema.json` | ✅ | ✅ |
| Body of `/products/1` | identical (recorded from the real API) | |
| `GET /products/0`: 404 with `{"message": "Product with id '0' not found"}` | ✅ | ✅ |
| Client reads product 1 as `OK` | ✅ | ✅ |
| Client reports product 0 as `NOT_FOUND` with the server's message | ✅ | ✅ |

## 2. Failure modes: can the real API reproduce them?

| Failure | Mock stub | Real API | Verdict |
|---|---|---|---|
| **500 server error** | `/products/9500` → 500 | `/products/9500` → **404** "not found" | ❌ Real cannot produce a 500 on demand. **Only the mock can test this.** |
| **Timeout** | `/products/9504` → 5 s delay | `?delay=3000` → answered in ~3.3 s | ✅ Real **can** be slow on purpose. The client gives `TIMEOUT` on both, so the mock's timeout behaviour is confirmed by reality. |
| **Malformed body** | `/products/9422` → cut JSON; `/products/9423` → missing fields | always valid JSON | ❌ **Only the mock can test this.** |
| **Flaky (503 then 200)** | `/products/9503` (WireMock scenario) | not reproducible | ❌ Only the mock. |
| **Connection reset** | `/products/9000` → fault | not reproducible | ❌ Only the mock. |

**Conclusion:** 4 of the 5 failure modes exist **only** in the mock. That is exactly why the mock is needed: without it, none of `ResilienceTests` could run.

## 3. Gaps: where the mock is simpler than reality

These are the dangerous differences: a test passes on the mock, but the real world behaves differently.

| # | Difference | Why it matters | Action |
|---|---|---|---|
| G1 | **Latency.** Mock answers in 3–50 ms, real in ~150–700 ms. | A client with a very tight timeout (say 200 ms) would pass every mock test and fail in production. | Keep the client limit (2 s) well above real latency. Could add a small random delay to the success stub. |
| G2 | **Rate limit.** Real sends `x-ratelimit-limit: 100`, so it can answer **429 Too Many Requests**. The mock never does. | The client treats any unexpected status as `SERVER_ERROR` and **retries a 429 after 200 ms**, which makes the rate limiting worse. The mock hid this. | **Found bug in the client.** Next step: add a 429 stub and make the client stop (or wait for `x-ratelimit-reset`) instead of retrying. |
| G3 | **Query parameters ignored.** `?delay=3000` is slow on real but instant on the mock, because the stubs match the path only. | A test that relies on a query parameter (sorting, paging, delay) would get the wrong answer from the mock without anyone noticing. | Stubs that care about a query must use `queryParameters` matching. |
| G4 | **Unknown routes.** `/products?limit=1` → real 200 JSON list, mock **404 with an HTML/text body** ("Request was not matched"). | If the client called a route nobody stubbed, the mock answer would look like a "not found" product. | Fine for this client (it only calls `/products/{id}`). Rule for the future: every route the client uses needs a stub. |
| G5 | **Headers.** Real sends 20 more headers (`etag`, `cache-control`, `cf-*`, `x-ratelimit-*`, security headers). The mock sends only `content-type` plus WireMock's own `matched-stub-*`. | The client ignores headers today. If it ever uses `etag` caching or rate-limit headers, the mock must be updated. | Recorded in this note; the weekly comparison will show new headers. |
| G6 | **Unknown ids.** Real returns 404 for **every** missing id. The mock answers ids 9000–9504 with failures. | The magic ids only mean something on the mock. Tests that use them must never run against the real API. | They live in `ResilienceTests` (group `mock`) only. |
| G7 | **Recorded body can go stale.** `product-1.json` was copied from the real API on 30 Nov 2026. Today it is identical. | If DummyJSON changes product 1 (price, stock, reviews), the mock keeps the old one. | The weekly comparison flags "different values in: …" when this happens. |

## 4. Keeping the mock honest

> A mock that never drifts from reality doesn't exist.

So drift is checked on a schedule, not by memory. The GitHub Actions workflow ([`.github/workflows/tests.yml`](../.github/workflows/tests.yml)):

- **Every push:** resilience + contract tests against the mock (fast, offline).
- **Every Monday 06:00 UTC:** the same contract tests against the **real** API, plus the comparison report, uploaded as a build artifact.

If the weekly real-API job fails while the mock job passes, the mock has drifted and needs re-recording.
