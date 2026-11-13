# Catalog concurrency check

This manual HTTP check tests two requests competing for the last copy of book 2.

## Setup

Use the local Catalog SQLite database. Record the original quantity so it can be restored after the check, then set the quantity to one.

```sql
SELECT quantity FROM books WHERE id = 2;
UPDATE books SET quantity = 1 WHERE id = 2;
```

Save the change and start `CatalogServer`. Confirm that `GET http://localhost:8091/info/2` returns `quantity: 1`.

## Procedure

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

## Observed result

One request returned HTTP `200` and the other returned HTTP `409`. The final stock for book 2 was `0`. The check passed in one manual run.

## Order Service concurrency check

This manual integration check verifies that two purchase requests competing for the last copy produce one saved order.

1. Start `CatalogServer` on port `8091` and `OrderServer` on port `8092`. Use the setup above to give book 2 one copy and confirm it through `GET /info/2` on Catalog.
2. Run `OrderCountCheck` and record the total. Use the same working directory as `OrderServer` so both open the same `orders.db`.
3. Run the PowerShell procedure above with `$url = 'http://localhost:8092/purchase/2'`. It starts both purchase requests before waiting for either response.
4. Check the remaining stock through `GET /info/2` on Catalog, then run `OrderCountCheck` again with the same settings.

In one manual run, one purchase returned HTTP `201` and the other returned HTTP `409`. The final stock was `0`, and the number of saved orders increased by exactly one.

## Storefront purchase check

1. Start Frontend Service on port `8090`, Catalog Service on `8091`, and Order Service on `8092`. Set `BOOKSTORE_API_URL=http://localhost:8090` in `DOS-GUI/.env.local`, then start or restart Next.js.
2. Set the stock for book 2 to one copy in the local Catalog database. Open the book in the storefront and confirm its stock matches `GET http://localhost:8090/info/2`.
3. Record the total from `OrderCountCheck` using the same working directory as `OrderServer`. Click the purchase button once and check the receipt and the HTTP status of `POST /api/purchase/2` in the browser's Network tab.
4. Reload the book details and run `OrderCountCheck` again with the same settings.

In one manual run, the purchase returned HTTP `201`, and the storefront displayed an order ID. The final stock was `0`, and the number of saved orders increased by exactly one.
