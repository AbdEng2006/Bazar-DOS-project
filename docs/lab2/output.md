# Lab 2 | Captured program output

These excerpts are from the December 17, 2026 local verification. The existing Compose databases and the disposable test databases have different starting stock. See [API and tests](testing.md) to repeat the checks.

## Compose deployment

`docker compose ps --format '{{.Service}} {{.Status}}'` after applying the default cache settings

```text
catalog Up 11 seconds
catalog-2 Up 10 seconds
frontend-service Up 8 seconds
gui Up 2 days
order Up 38 seconds
order-2 Up 36 seconds
```

HTTP health checks on the published Java ports

```text
8090 {"status":"UP","service":"frontend"}
8091 {"status":"UP","ready":true,"service":"catalog","role":"PRIMARY"}
8092 {"service":"order","role":"PRIMARY","status":"UP"}
8093 {"status":"UP","ready":true,"service":"catalog","role":"BACKUP"}
8094 {"status":"UP","role":"BACKUP","service":"order"}
```

Earlier December 16 migration check, before and after row comparison on the existing volumes, excluding the newly added version column from the old-row projection

```text
catalog 7 7 preserved True
catalog-2 7 7 preserved True
catalog copies equal True
order 1 1 preserved True
order-2 1 1 preserved True
order copies equal True
versions [(1,), (1,), (1,), (1,), (1,), (1,), (1,)]
```

## Load balancing and caching

With caching disabled, `python tests/round_robin.py` used invalid IDs for write routing and 40 concurrent reads.

```text
Order rotation and primary-only inventory writes OK. Sequential reads: ['catalog:8091', 'catalog-2:8091', 'catalog:8091', 'catalog-2:8091']
Concurrent reads: Counter({'catalog:8091': 20, 'catalog-2:8091': 20})
```

With caching restored, two calls to `GET /info/5` through 8090 and one to `GET /api/info/5` through 3000 returned the following. All three lines include the X-Cache and X-Backend headers.

```text
MISS catalog:8091 {"title":"How to finish Project 3 on time","price":30.0,"quantity":5}
HIT frontend-cache {"title":"How to finish Project 3 on time","price":30.0,"quantity":5}
HIT frontend-cache {"title":"How to finish Project 3 on time","price":30.0,"quantity":5}
```

## Version handling and write permissions

`ReplicationCheck` on an isolated database

```text
PASS: newer, duplicate, stale, conflicts, missing book and invalid input
PASS: concurrent versions 4 and 5, version 5 survives reinitialization
```

`python tests/catalog_replication.py` with a configured backup, an unconfigured backup, a primary with no reachable peer and a standalone server

```text
PASS backup reads work and all direct writes are blocked without changing the book
PASS backup validation, authentication, version checks and readback
PASS missing server token
PASS primary refuses writes without its backup
PASS STANDALONE rejects replication and accepts regular updates
```

## Upgrade and replacement

`python tests/bootstrap.py` with disposable databases

```text
PASS backup with no snapshot blocks search and info
PASS migrated four-book primary wins over version-one seeds and book 2 stays writable
PASS identical debit receipt on both catalogs
PASS identical debit receipt on both catalogs
PASS replacement backup caught up without a write and no seed stock was served
```

A first startup attempt timed out. The repeat completed. After a backup restart the recovery check waits for readiness before issuing a restock. A health response alone can precede synchronization and the write can return 503.

## Purchases, invalidation and recovery

`python tests/consistency.py` in a disposable Docker network. The last-copy statuses are sorted. The first three orders cover a replay, a purchase to leave one copy and a single successful buyer in the race. The next order tests cache eviction. With the Catalog backup offline, a failed purchase leaves four matching orders and no extra receipt. Retrying the key after recovery produces the fifth order.

```text
PASS same key via both order servers: {'quantity': 3, 'title': 'How to get a good grade in DOS in 40 minutes a day', 'orderId': 1}
PASS last copy race: [201, 409, 409, 409, 409, 409, 409, 409]
PASS both databases match including IDs, timestamps and receipts: 3 orders
price invalidation microseconds 9818
/info/5 MISS catalog:8091 {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 5}
/info/05 HIT frontend-cache {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 5}
increment invalidation microseconds 9575
/info/5 MISS catalog-2:8091 {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 8}
/info/05 HIT frontend-cache {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 8}
decrement invalidation microseconds 9893
/info/5 MISS catalog:8091 {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 7}
/info/05 HIT frontend-cache {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 7}
/info/5 MISS catalog-2:8091 {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 6}
/info/5 HIT frontend-cache {'title': 'How to finish Project 3 on time', 'price': 17.25, 'quantity': 6}
/search/distributed%20systems MISS catalog:8091 [{'id': 1, 'title': 'How to get a good grade in DOS in 40 minutes a day'}, {'id': 2, 'title': 'RPCs for Noobs'}, {'id': 5, 'title': 'How to finish Project 3 on time'}]
/search/distributed%20systems HIT frontend-cache [{'id': 1, 'title': 'How to get a good grade in DOS in 40 minutes a day'}, {'id': 2, 'title': 'RPCs for Noobs'}, {'id': 5, 'title': 'How to finish Project 3 on time'}]
/search/distributed%20systems HIT frontend-cache [{'id': 1, 'title': 'How to get a good grade in DOS in 40 minutes a day'}, {'id': 2, 'title': 'RPCs for Noobs'}, {'id': 5, 'title': 'How to finish Project 3 on time'}]
PASS invalid book ID cannot hit a cached search
PASS price, restock, debit, purchase, search and authorization
PASS offline backup refuses new inventory change
PASS both databases match including IDs, timestamps and receipts: 4 orders
PASS unconfirmed purchase leaves no unmatched receipt
PASS catalog backup recovery and subsequent restock
PASS both databases match including IDs, timestamps and receipts: 5 orders
PASS order backup recovery and single debit on retry
```

## Standalone regression check

`DOS-backend/catalog-service/test-catalog-updates.ps1` with the seven-book catalog

```text
PASS invalid inputs, nonexistent books, and stock overflow
PASS concurrent restocks and price updates
bought book RPCs for Noobs
PASS decrement, insufficient stock, and concurrent last-copy purchases
```

## Performance

The [four completed trials](performance.md) recorded 480 client timings and 240 callback timings. The [CSV](timings.csv) also includes 80 derived sums. Mean total callback time was 15.01 ms per purchase and 14.70 ms per price update.
