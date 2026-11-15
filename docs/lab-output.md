# Bazar.com Lab 1 Program Output

Captured on November 15, 2026 from the [isolated integration run](testing.md#catalog-update-integration-checks). The host PowerShell client used freshly packaged Java services in three temporary Linux Docker containers. This excerpt includes the formatted client output, application messages, and assertion results. Spark and JVM startup diagnostics are omitted.

```text
1: How to get a good grade in DOS in 40 minutes a day
2: RPCs for Noobs
RPCs for Noobs: price 50, in stock 5
PASS invalid inputs, nonexistent books, and stock overflow
PASS concurrent restocks and price updates
bought book RPCs for Noobs
Catalog search returned 2 books
Frontend search returned HTTP 200
Frontend info returned HTTP 200
Frontend purchase returned HTTP 404
Frontend purchase returned HTTP 409
Frontend purchase returned HTTP 201
PASS decrement, insufficient stock, and concurrent last-copy purchases
```
