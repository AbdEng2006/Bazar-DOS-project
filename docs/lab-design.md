# Bazar.com Lab 1 Design

## Service layout

Bazar.com is a two-tier bookstore with three Java services. A client sends requests to the Frontend Service. The backend tier consists of Catalog and Order. Each service runs in its own process with Spark Java, publishes HTTP routes, and exchanges JSON. Docker Compose runs the three services in separate Linux containers and supplies service names for internal routing. The optional Next.js GUI provides a browser interface through Frontend.

Catalog seeds four books across distributed systems and undergraduate school. Each record has an ID, title, topic, price, and stock quantity. Catalog owns those records and handles lookups and updates. Order owns the purchase records and communicates with Catalog when fulfilling a purchase. Frontend routes requests and passes upstream status codes and JSON to the client.

## Requests and inventory

A search sends a topic to Frontend, which asks Catalog for matching IDs and titles. A details request sends a book ID and returns the title, price, and available quantity. An unmatched topic returns an empty list. An unknown book returns HTTP 404. The search and details examples follow the assignment appendix.

For a purchase, Frontend sends a bodyless POST to Order. Order asks Catalog to decrement stock by one. Catalog checks the available stock and performs the decrement together, in one transaction. This combines the lab's availability check and deduction while avoiding a separate read whose result could become stale. If two purchases compete for the last copy, one can succeed and the other receives HTTP 409. Once Catalog confirms the decrement, Order saves an order in its own database and returns HTTP 201 with a receipt. The receipt's quantity is the remaining stock. The Order process prints the purchased title after saving the order.

Incoming stock is added through Catalog's increment route. The route takes a positive whole-number quantity. Catalog also accepts a nonnegative price through a separate price route. Stock arithmetic happens in SQL so simultaneous increases do not overwrite each other. The increment guards the largest representable stock value and the decrement guards zero stock. The price operation updates only the price column so it cannot overwrite a stock change. The one-copy decrement is shared by direct Catalog requests and purchases. The assignment does not specify bulk removals or a scheduled arrival job. See the [API contract](api-contract.md#4-catalog-updates) for paths and errors.

## Persistence and deployment

Catalog and Order use separate SQLite files. SQLite keeps setup small and provides transactions and constraints, which would need to be implemented separately with CSV. Catalog creates its initial fixtures only when they are missing, preserving inventory and prices on restart. In Compose, the two SQLite files are stored on separate named volumes. The application also supports separate service hosts by configuring the Catalog and Order URLs.

Use JDK 24 and Maven to package the three Java services. From the repository root, run `docker compose up --build -d` after packaging. The Java services listen on ports 8090 through 8092, and the GUI is available on port 3000. For exact commands and volume details, see the [root README](../README.md#running-with-docker-compose).

The host PowerShell integration client starts three disposable containers, queries Frontend, submits Catalog updates, and verifies last-copy purchases. Its two databases use temporary mounts. See the [captured output](lab-output.md) and the [testing guide](testing.md#catalog-update-integration-checks), which also records the earlier local and Compose tests.

## Tradeoffs and known limits

The stock update and order save are separate operations on separate services. Catalog protects inventory from overselling, but a failure after decrement and before the order save can leave one fewer copy with no corresponding order. Recovery for that case is still open. A future design could use a purchase identifier with durable request state and a recovery process. Automatic retries after an uncertain purchase response can submit another purchase, so the GUI avoids them.

Catalog's update routes are exposed directly for the lab deployment. A deployment with untrusted clients would need authorization for inventory and price updates. Prices use the existing SQLite REAL representation. A system that requires exact monetary arithmetic could store amounts in integer minor units after agreeing on a currency and migration. The integration checks cover overlapping requests and last-copy behavior. They do not measure sustained throughput or simulate service crashes during a purchase.
