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

The frontend reports the serving backend in `X-Backend`. Read responses include `X-Cache` with HIT, MISS, BYPASS or DISABLED. Stock and price responses include `X-Invalidation-Us`, the primary's initial eviction round trip in microseconds, zero in the disabled experiment. On fresh purchases and inventory writes, `X-Cache-Callbacks-Us` lists three comma-separated microsecond durations in execution order (begin, backup eviction, end). All three are zero with caching disabled. A receipt replay can skip the debit entirely.

## Internal protocol

The following requests require `X-Replication-Token` from the shared Docker environment. Only use this on a trusted lab network. Backend ports are published for inspection and ordinary primary writes are not authenticated.

| Receiver | Request | Handling |
| --- | --- | --- |
| Catalog backup | PUT `/internal/replicate/bootstrap` | Installs books and debit receipts in one transaction before accepting reads. |
| Catalog backup | PUT `/internal/replicate/books/:id` | JSON price, quantity, version and an optional keyed debit receipt. Newer snapshots and identical retries return 200. Stale or conflicting data returns 409. |
| Order backup | PUT `/internal/replicate/orders` | Primary sends the order ID, book ID, timestamp and receipt fields. Acknowledgement echoes the stored entry. |
| Frontend | POST `/internal/cache/:id/:phase` | `begin` evicts and marks an item busy, `evict` clears it before the backup write, `end` clears the mark and evicts again. A bootstrap uses `reset` to clear all entries. |

Catalog health reports `ready`. A backup can respond to health probes while still returning 503 for reads. The frontend retries those reads on the primary. The primary checks readiness before writes and every three seconds in the background. During initial synchronization the primary can replace version-one seed data with migrated values. A newer backup version or an inconsistent receipt blocks synchronization for inspection.

## Isolated checks

Run each command separately. Each script creates temporary containers with new databases and removes its own containers on exit. Run without the Python optimization flag so assertions remain active.

```powershell
python tests/bootstrap.py
python tests/catalog_replication.py
python tests/lab_stack.py
python tests/purchases.py
python tests/consistency.py
python tests/benchmark.py
```

The bootstrap test upgrades a modified four-book database, replaces a running backup and compares both SQLite debit histories. The replication test covers permissions, validation and versions. The stack test compares both catalogs after writes and repeated debits. The purchase test compares order tables and races eight buyers. The consistency test adds cache isolation, invalidation and recovery after stopping each backup. It compares both order databases during a Catalog outage. Order only writes a receipt with a confirmed order. Catalog records the debit key with the stock change so a retry can finish the order safely. The benchmark replaces `docs/lab2/timings.csv` after all four trials complete. Refresh the chart and report when publishing new measurements.

For the standalone regression check, run `./DOS-backend/catalog-service/test-catalog-updates.ps1` from PowerShell. It uses temporary containers and verifies the updated book list and one purchase log for the last copy.

The Java check exercises the database directly. Use a new file each time.

```powershell
$env:CATALOG_DB_PATH = Join-Path $env:TEMP ("check-" + [guid]::NewGuid() + ".db")
java -cp "DOS-backend/catalog-service/target/test-classes;DOS-backend/catalog-service/target/catalog-service-1.0-SNAPSHOT.jar" com.bazar.catalog.ReplicationCheck
Remove-Item Env:CATALOG_DB_PATH
```

On Linux and macOS use a colon between Java classpath entries. For the separate `python tests/round_robin.py` check, run the actual Compose stack with caching disabled and no other clients. Restore the default afterwards. The other scripts control their own cache mode.
