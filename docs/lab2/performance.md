# Lab 2 | Cache performance

![Mean response times](latency.svg)

All values below are milliseconds. A negative change means the request was faster with caching. Each row compares 40 requests per mode.

| Operation | Mean off | Mean on | Median off | Median on | Mean change |
| --- | ---: | ---: | ---: | ---: | ---: |
| Warm book detail | 24.05 | 13.36 | 21.11 | 8.08 | -44.4% |
| Warm topic search | 26.87 | 16.64 | 23.95 | 21.64 | -38.1% |
| Purchase | 206.01 | 141.05 | 141.72 | 145.09 | -31.5% |
| Detail after purchase | 30.75 | 21.91 | 22.61 | 18.00 | -28.8% |
| Price update | 79.38 | 80.29 | 70.96 | 77.44 | +1.1% |
| Detail after price edit | 25.43 | 21.54 | 23.65 | 19.46 | -15.3% |

## Interpretation

Warm book latency changed by -44.4%, warm search by -38.1% and purchase latency by -31.5% with caching enabled. Cache hits skip a backend HTTP request and SQLite lookup. The mean purchase difference was -64.96 ms. Writes coordinate eviction and wait for replication. The measured difference includes host scheduling and network variability. Median purchase latency rose from 141.72 to 145.09 ms despite the lower mean. Slow observations in the disabled trials influence the mean. The experiment does not establish that caching speeds up purchases.

The initial eviction during 40 price updates averaged **5.22 ms** (median 4.76 ms). This excludes the database write, backup eviction and final release. A first lookup after a purchase averaged **21.91 ms** and one after a price change averaged **21.54 ms**. Both returned fresh values on verified misses. The disabled trials used the same positions in each cycle.

## Method and scope

Run [the benchmark](../../tests/benchmark.py) on a local Docker Desktop installation after building all three Java services. The measured host used Windows, Docker Linux containers with 12 logical CPUs available and about 7.6 GiB allocated, Java 24 and SQLite. The client ran on the host and opened a fresh HTTP connection per invocation. Timings include HTTP transport and JSON decoding. No browser rendering is included.

Four fresh five-container stacks ran in order off, on, on, off. Each trial added 50 copies of book 2, warmed up for five cycles, then measured 20 sequential cycles. Each cycle searched distributed systems, fetched book 2, bought it, fetched it again, changed the price and fetched the new price. The script checks HTTP results, cache outcomes, updated values and the final state of both catalogs. Disabled trials bypass storage and skip cache callbacks. Replication remains enabled throughout.

The [raw CSV](timings.csv) contains 480 client round trips and 40 internal eviction measurements. All samples from the four complete trials are retained. This is a small single-client workload on one host. It measures latency for repeated keys, not throughput under many simultaneous users. The independent last-copy race is recorded in [test output](output.md).
