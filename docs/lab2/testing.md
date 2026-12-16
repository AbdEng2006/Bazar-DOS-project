# Lab 2 | API and verification

Follow the [build and startup instructions](../../README.md#running-with-docker-compose) first. Use the repository root. The tests use Python 3.10+ and its standard library. Docker Desktop must have access to the checkout. Build the Java packages again after editing Java. The isolated tests mount the resulting JARs read-only in the existing Docker images.

## Requests

| Method and path on port 8090 | Request | Expected result |
| --- | --- | --- |
| GET `/search/distributed%20systems` | No body | 200, array of IDs and titles |
| GET `/info/5` | No body | 200, title, price and quantity |
| POST `/purchase/5` | Optional `Idempotency-Key` header | 201, orderId, title and remaining quantity |
| POST `/books/5/increment` | `{"quantity":3}` | 200, updated book |
| PUT `/books/5/price` | `{"price":25.5}` | 200, updated book |

For a purchase, supply a fresh key for each intended sale. Reuse it only when retrying that sale. Keys accept 1–128 letters, digits or characters from `._:-`. The frontend generates a UUID if omitted and echoes the key. Reusing a completed key for another book returns 409. An out-of-stock purchase returns 409. Unknown books return 404. A 503 may indicate an unconfirmed write. Retry a purchase with the same key after recovery. Check the actual inventory before repeating an increment.

The frontend reports the serving backend in `X-Backend`. Read responses include `X-Cache` with HIT, MISS, BYPASS or DISABLED. Stock and price responses include `X-Invalidation-Us`, the primary's initial eviction round trip in microseconds, zero in the disabled experiment.

## Internal protocol

The following requests require `X-Replication-Token` from the shared Docker environment. Only use this on a trusted lab network. Backend ports are published for inspection and ordinary primary writes are not authenticated.

| Receiver | Request | Handling |
| --- | --- | --- |
| Catalog backup | PUT `/internal/replicate/books/:id` | JSON price, quantity and version. Newer snapshots and identical retries return 200. Stale or conflicting data returns 409. |
| Order backup | PUT `/internal/replicate/orders` | Primary sends the order ID, book ID, timestamp and receipt fields. Acknowledgement echoes the stored entry. |
| Frontend | POST `/internal/cache/:id/:phase` | `begin` evicts and marks an item busy, `evict` clears it before the backup write, `end` clears the mark and evicts again. |

## Isolated checks

Run each command separately. Each script creates temporary containers with new databases and removes its own containers on exit. Run without the Python optimization flag so assertions remain active.

```powershell
python tests/catalog_replication.py
python tests/lab_stack.py
python tests/purchases.py
python tests/consistency.py
python tests/benchmark.py
```

The first script checks permissions, validation and version handling. The second compares both catalogs after price changes, stock changes and repeated debits. The third compares SQLite tables and races eight buyers. The fourth adds cache checks and an offline backup. The benchmark overwrites `docs/lab2/timings.csv` progressively. Wait for all four trials before using its output.

The Java check exercises the database directly. Use a new file each time.

```powershell
$env:CATALOG_DB_PATH = Join-Path $env:TEMP ("check-" + [guid]::NewGuid() + ".db")
java -cp "DOS-backend/catalog-service/target/test-classes;DOS-backend/catalog-service/target/catalog-service-1.0-SNAPSHOT.jar" com.bazar.catalog.ReplicationCheck
Remove-Item Env:CATALOG_DB_PATH
```

On Linux and macOS use a colon between Java classpath entries. For the separate `python tests/round_robin.py` check, run the actual Compose stack with caching disabled and no other clients. Restore the default afterwards. The other scripts control their own cache mode.
