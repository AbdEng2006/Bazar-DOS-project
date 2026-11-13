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
