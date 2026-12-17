# Lab 2 | Cache performance

![Mean response times](latency.svg)

All values below are milliseconds. A negative change means the request was faster with caching. Each row compares 40 requests per mode.

| Operation | Mean off | Mean on | Median off | Median on | Mean change |
| --- | ---: | ---: | ---: | ---: | ---: |
| Warm book detail | 17.17 | 9.88 | 14.97 | 7.75 | -42.5% |
| Warm topic search | 17.58 | 9.70 | 16.75 | 7.98 | -44.8% |
| Purchase | 111.41 | 117.97 | 108.88 | 117.86 | +5.9% |
| Detail after purchase | 18.92 | 16.06 | 20.12 | 14.31 | -15.1% |
| Price update | 53.83 | 66.77 | 51.64 | 65.19 | +24.0% |
| Detail after price edit | 17.58 | 17.98 | 16.22 | 16.48 | +2.3% |

## Consistency costs

Each row averages 40 writes with caching enabled. Values are milliseconds. The total sums the three synchronous HTTP callbacks per write before rounding.

| Operation | Begin | Backup eviction | End | Total |
| --- | ---: | ---: | ---: | ---: |
| Purchase | 4.84 | 5.46 | 4.70 | 15.01 |
| Price update | 4.50 | 5.48 | 4.72 | 14.70 |

The primary evicts and marks the book busy, the backup evicts before applying its snapshot, then the primary releases the book. These timers exclude database operations, replication transport and Order processing. All callbacks are skipped when caching is disabled. The first lookup after each purchase (16.06 ms) or price update (17.98 ms) missed and returned the new value.

## Interpretation

With caching enabled, mean latency changed by -42.5% for book details, -44.8% for search and +5.9% for purchases. Hits avoid a backend HTTP request and SQLite read. Purchase medians were 108.88 ms off and 117.86 ms on. Purchases still reach both services. Scheduling, storage and network variability affect the observed write differences.

## Method and scope

Run [the benchmark](../../tests/benchmark.py) on a local Docker Desktop installation after building all three Java services. The measured host used Windows, Docker Linux containers with 12 logical CPUs available and about 7.6 GiB allocated, Java 24 and SQLite. The client ran on the host and opened a fresh HTTP connection per invocation. Timings include HTTP transport and JSON decoding. No browser rendering is included.

Four fresh five-container stacks ran in order off, on, on, off. Each trial added 50 copies of book 2, warmed up for five cycles, then measured 20 sequential cycles. Each cycle searched distributed systems, fetched book 2, bought it, fetched it again, changed the price and fetched the new price. The script checks HTTP results, cache outcomes, updated values and the final state of both catalogs. Disabled trials bypass storage and skip cache callbacks. Replication remains enabled throughout.

The [raw CSV](timings.csv) contains 480 client timings, 240 individual callback timings and 80 calculated totals. This single-client trial measures repeated keys on one host. See [test output](output.md) for concurrency checks.
