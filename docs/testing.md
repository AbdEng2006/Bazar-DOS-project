
# Concurrency and Purchase Testing

This document records manual concurrency and purchase tests for the Bazar.com DOS Lab project.

The original tests were performed with the Java services running locally, before Docker integration. They cover concurrent inventory updates, concurrent purchase requests, and purchases through the Next.js storefront.

The original local results are preserved below. The Docker results are recorded separately under [Docker Concurrency Testing](#docker-concurrency-testing).

## Local Testing Environment

The original tests used the following configuration:

- Catalog Service: `http://localhost:8091`
- Order Service: `http://localhost:8092`
- Java Frontend Service: `http://localhost:8090`
- Next.js GUI: `http://localhost:3000`
- SQLite database files stored locally, outside Docker volumes.

## Catalog concurrency check

### Setup

Use the local Catalog SQLite database. Record the original quantity so it can be restored after the check, then set the quantity to one.

```sql
SELECT quantity FROM books WHERE id = 2;
UPDATE books SET quantity = 1 WHERE id = 2;
```

Save the change and start `CatalogServer`. Confirm that `GET http://localhost:8091/info/2` returns `quantity: 1`.

### Procedure

In PowerShell, start two requests before waiting for either response.

```powershell
Add-Type -AssemblyName System.Net.Http
$client = [System.Net.Http.HttpClient]::new()
$client.Timeout = [TimeSpan]::FromSeconds(15)
$url = 'http://localhost:8091/books/2/decrement'
try {
    $first = $client.PostAsync($url, $null)
    $second = $client.PostAsync($url, $null)

    foreach ($pending in @($first, $second)) {
        $response = $pending.GetAwaiter().GetResult()
        $body = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        "HTTP $([int]$response.StatusCode) $body"
    }
} finally {
    $client.Dispose()
}
```

Check `GET http://localhost:8091/info/2` again and restore the original quantity after the check.

### Observed result

One request returned HTTP `200` and the other returned HTTP `409`. The final stock for book 2 was `0`. The check passed in one manual run.

## Order Service concurrency check

This manual integration check verifies that two purchase requests competing for the last copy produce one saved order.

1. Start `CatalogServer` on port `8091` and `OrderServer` on port `8092`. Use the setup above to give book 2 one copy and confirm it through `GET /info/2` on Catalog.
2. Run [OrderCountCheck](../DOS-backend/order-service/src/main/java/com/bazar/order/OrderCountCheck.java) and record the total. Use the same working directory as `OrderServer` for the default `orders.db`, or set `ORDER_DB_PATH` to the same absolute file path for both.
3. Run the PowerShell procedure above with `$url = 'http://localhost:8092/purchase/2'`. It starts both purchase requests before waiting for either response.
4. Check the remaining stock through `GET /info/2` on Catalog, then run `OrderCountCheck` again with the same settings.

In one manual run, one purchase returned HTTP `201` and the other returned HTTP `409`. The final stock was `0`, and the number of saved orders increased by exactly one.

## Storefront purchase check

1. Start Frontend Service on port `8090`, Catalog Service on `8091`, and Order Service on `8092`. Set `BOOKSTORE_API_URL=http://localhost:8090` in `DOS-GUI/.env.local`, then start or restart Next.js.
2. Set the stock for book 2 to one copy in the local Catalog database. Open the book in the storefront and confirm its stock matches `GET http://localhost:8090/info/2`.
3. Record the total from `OrderCountCheck` using the same working directory as `OrderServer`. Click the purchase button once and check the receipt and the HTTP status of `POST /api/purchase/2` in the browser's Network tab.
4. Reload the book details and run `OrderCountCheck` again with the same settings.

In one manual run, the purchase returned HTTP `201`, and the storefront displayed an order ID. The final stock was `0`, and the number of saved orders increased by exactly one.

## Docker Concurrency Testing

One manual run used the four existing Docker Compose containers on November 15, 2026. Catalog, Order, Java Frontend, and the Next.js GUI were published on ports `8091`, `8092`, `8090`, and `3000`, respectively. The requests went directly to Catalog and Order.

Catalog used `/data/catalog.db` on `bazar-catalog-db-data`. Order used `/data/orders.db` on `bazar-order-data`. Using SQLite JDBC from the existing service JARs, a temporary Java helper ran `VACUUM INTO` to create these backups in the corresponding volumes:

- `/data/catalog-pre-docker-concurrency-20261115-010017.db`
- `/data/orders-pre-docker-concurrency-20261115-010017.db`

Both snapshots returned `ok` from `PRAGMA integrity_check`. Book 2 had five copies and Order had two records in both the snapshots and live databases. The older Catalog copy was retained.

### Procedure

These commands record the run. The temporary helper was compiled with JDK 24 and copied to `/tmp` in the existing containers before being launched with the SQLite JDBC driver bundled in each `/app/app.jar`.

```powershell
docker compose exec -T catalog java --enable-native-access=ALL-UNNAMED -cp /tmp:/app/app.jar BazarConcurrencyDb stock
docker compose exec -T catalog java --enable-native-access=ALL-UNNAMED -cp /tmp:/app/app.jar BazarConcurrencyDb set 5 1
docker compose exec -T order java --enable-native-access=ALL-UNNAMED -cp /tmp:/app/app.jar BazarConcurrencyDb orders
Invoke-RestMethod 'http://127.0.0.1:8091/info/2'
```

The helper is a test utility outside the repository. Its database checks read `SELECT quantity FROM books WHERE id=2` and count orders while recording each `order_id:book_id` pair. Stock changes used a parameterized `UPDATE books SET quantity=? WHERE id=2 AND quantity=?`, requiring exactly one matching row. Before Test B the helper ran `set 0 1`. SQLite and the Catalog info endpoint both confirmed stock of one before each request pair.

For each URL below, the PowerShell procedure from the local test started both `HttpClient.PostAsync($url, $null)` calls before waiting for either response. The Docker run used a 20-second HTTP client timeout.

```powershell
# Test A
$url = 'http://127.0.0.1:8091/books/2/decrement'
# Test B, after resetting stock to one and recording the order count
$url = 'http://127.0.0.1:8092/purchase/2'
# Test C, after recording Test B's final stock and order rows
docker compose restart catalog order frontend-service gui
```

After restarting, the three Java `/health` endpoints and the GUI home page each returned HTTP `200`. The Catalog info request and both database checks were repeated before restoring stock.

### Observed results

| Test | Expected behavior | Observed HTTP and database results |
| --- | --- | --- |
| A — Catalog concurrency | One decrement succeeds and one is rejected as out of stock. Final stock is zero. | HTTP `200` with `{"title":"RPCs for Noobs","price":50.0,"quantity":0}` and HTTP `409` with `OUT_OF_STOCK`. SQLite and `GET /info/2` both showed `0`. **Passed.** |
| B — Order concurrency | One purchase succeeds, stock decreases once, and one order is saved. | HTTP `201` with `{"orderId":3,"title":"RPCs for Noobs","quantity":0}` and HTTP `409` with `OUT_OF_STOCK`. SQLite and `GET /info/2` showed `0`. Order count increased from `2` to `3`. **Passed.** |
| C — Docker persistence | Inventory and order rows survive a restart with the volumes attached. | SQLite and `GET /info/2` still showed `0` after restart. The same three order IDs and book IDs were present. **Passed.** |

Both `409` responses contained `{"code":"OUT_OF_STOCK","message":"Book is out of stock."}`. The successful responses and final reads showed no negative quantity. Catalog's SQLite schema also has a `CHECK (quantity >= 0)` constraint.

The cleanup ran `BazarConcurrencyDb set 0 5`. SQLite and `GET /info/2` both confirmed book 2 was back at `5`. Existing orders `1` and `2` (both for book `1`) were preserved. Test order `3` for book `2` was intentionally retained. The final `docker compose ps -a` showed all four services running.

This was one pair of requests per concurrency scenario and one restart of the existing containers. The run did not exercise sustained load, container recreation, or a failure between stock decrement and order storage.

## Catalog Update Integration Checks

From the repository root, package all three Java services with JDK 24. The script uses the existing local `bazar-catalog`, `bazar-order`, and `bazar-frontend` images. If they are unavailable, build them after packaging with `docker compose build catalog order frontend-service`.

```powershell
mvn -f DOS-backend/catalog-service/pom.xml package
mvn -f DOS-backend/order-service/pom.xml package
mvn -f DOS-backend/frontend-service/pom.xml package
./DOS-backend/catalog-service/test-catalog-updates.ps1
```

If Docker is outside the shell's PATH, pass its executable path with `-Docker`. The script mounts all three freshly built JARs read-only in temporary containers on an isolated network with dynamically assigned loopback ports. Both SQLite files live on temporary in-memory mounts. The script stops its containers at the end and leaves the Compose databases and saved orders untouched.

The first isolated Catalog and Order run on November 15, 2026 verified:

- Invalid IDs and bodies returned HTTP `400`, missing books returned `404`, and a stock increase that would overflow returned `409 STOCK_LIMIT_EXCEEDED`. Rejected mutations preserved the original price and stock.
- Concurrent increases of two and three copies and a price update to `12.75` all returned `200`. The final stock was `10` and the price was `12.75`. A subsequent update to a zero price preserved stock.
- The existing decrement reduced stock one copy at a time. Two Order requests competed for the final copy and returned one `201` and one `409 OUT_OF_STOCK`. The receipt reported zero remaining copies, a further decrement was rejected, and the isolated SQLite order count went from zero to one.

The final lab review repeated these checks and sent search, info, and both purchase requests through the Java Frontend from a host PowerShell client. Search and info returned `200`, a missing-book purchase returned `404`, and the competing purchases returned `201` and `409`. The script checked that exactly one purchase was saved and logged. See [captured program output](lab-output.md).

## Catalog Management GUI

Use a disposable backend with fresh SQLite files. The verification run mounted the packaged Java JARs read-only into three temporary containers on a separate network. Catalog and Order used in-memory mounts for their databases. Java Frontend was published on `127.0.0.1:18090`. Next.js was built with `BOOKSTORE_API_URL=http://127.0.0.1:18090` and served on port `13000`. Existing Compose containers and volumes were outside the test.

1. Open the storefront, then choose **Manage catalog**. Check that all four cards display live prices and stock.
2. On book 2, submit a fractional stock quantity and a negative price. Verify that the page reports validation errors without sending write requests.
3. Add three copies and set the price to `12.75`. Verify that both actions on the book are disabled during the pending request, that success feedback appears, and that the displayed stock and price reflect the successful responses.
4. Send invalid and missing-book requests directly to the same-origin management API to verify that Next.js and Java Frontend preserve Catalog's `400` and `404` responses.
5. Search the customer catalog and purchase book 2. Confirm that the purchase succeeds and management reads show the reduced stock.
6. Stop only the disposable Catalog container. Verify that an update returns `503 CATALOG_UNAVAILABLE` and that the page displays the error without showing an unconfirmed update.

The isolated run observed stock `5 → 8` and price `50 → 12.75` in the management page. The customer purchase returned `201` and reduced stock to `7`. Browser checks also covered validation before sending a request, disabled controls during a pending update, and the Catalog outage message.
