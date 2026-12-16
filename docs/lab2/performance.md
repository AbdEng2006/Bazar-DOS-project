# Lab 2 | Cache performance

![Mean response times](latency.svg)

All values below are milliseconds. A negative change means the request was faster with caching. Each row compares 40 requests per mode.

| Operation | Mean off | Mean on | Median off | Median on | Mean change |
| --- | ---: | ---: | ---: | ---: | ---: |
| Warm book detail | 33.89 | 28.79 | 31.79 | 29.10 | -15.0% |
| Warm topic search | 34.00 | 23.02 | 31.98 | 23.16 | -32.3% |
| Purchase | 194.67 | 241.09 | 182.70 | 210.81 | +23.8% |
| Detail after purchase | 32.55 | 36.82 | 32.61 | 36.39 | +13.1% |
| Price update | 88.41 | 130.08 | 81.85 | 122.85 | +47.1% |
| Detail after price edit | 33.84 | 33.84 | 33.67 | 31.30 | +0.0% |

## Interpretation

Repeated details saved 5.10 ms on average. Search saved 10.99 ms. Both skip a Java HTTP hop and a SQLite query. Purchase time increased by 46.42 ms on average with caching enabled. Each successful write coordinates eviction with the frontend and waits for replica acknowledgement. The increase includes scheduling and network variability, so it cannot all be attributed to a single eviction.

The initial primary-to-frontend eviction during 40 price updates averaged **8.26 ms** (median 7.50 ms). This timer excludes the database write, the backup eviction and the final release. The first read after a purchase averaged **36.82 ms**, and the first after a price change averaged **33.84 ms**. Both were verified cache misses and returned the new data. The no-cache column uses the same read positions with caching disabled.

## Method and scope

Run [the benchmark](../../tests/benchmark.py) on a local Docker Desktop installation after building all three Java services. The measured host used Windows, Docker Linux containers with 12 logical CPUs available and about 7.6 GiB allocated, Java 24 and SQLite. The client ran on the host and opened a fresh HTTP connection per invocation. Timings include HTTP transport and JSON decoding. No browser rendering is included.

Four fresh five-container stacks ran in order off, on, on, off. Each trial added 50 copies of book 2, warmed up for five cycles, then measured 20 sequential cycles. Each cycle searched distributed systems, fetched book 2, bought it, fetched it again, changed the price and fetched the new price. The script checks HTTP results, cache outcomes, updated values and the final state of both catalogs. Disabled trials bypass storage and skip cache callbacks. Replication remains enabled throughout.

The [raw CSV](timings.csv) contains 480 client round trips and 40 internal eviction measurements. All samples from the four complete trials are retained. An earlier interrupted attempt was discarded before restarting the four trials. This is a small single-client workload on one host. It measures latency for repeated keys, not throughput under many simultaneous users. The independent last-copy race is recorded in [test output](output.md).
