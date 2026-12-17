# Bazar.com — DOS Labs 1 and 2

A distributed online bookstore project for **Distributed and Operating Systems (Fall 2026)**.

## Project Overview

Bazar.com started with four books in Lab 1 and now has seven across two topics, **Distributed Systems** and **Undergraduate School**. The services communicate through HTTP REST APIs.

## Lab 2 submission

- [Design and run guide](docs/lab2/design.pdf) and [editable Word report](docs/lab2/design.docx)
- [Captured output](docs/lab2/output.md)
- [Performance measurements](docs/lab2/performance.md) and [raw timings](docs/lab2/timings.csv)
- [API and tests](docs/lab2/testing.md)

The Java frontend alternates catalog reads on cache misses and alternates purchase entry points independently. The Order backup forwards purchases to its primary. The Catalog primary serializes stock and price changes. Each primary waits for its peer before returning success. Each backend uses its own SQLite volume.

The in-memory frontend cache stores book details and topic lists. A catalog write evicts the book before the update. Requests arriving during an update bypass the cache and use the primary. The fixed catalog only changes prices and stock, so topic lists of IDs and titles stay valid.

### Lab 2 results

Four local trials measured 40 requests per operation in each cache mode. Warm book lookups averaged 17.17 ms without caching and 9.88 ms with caching. Topic searches dropped from 17.58 to 9.70 ms. Purchases rose from 111.41 to 117.97 ms. The three invalidation callbacks together averaged 15.01 ms per purchase and 14.70 ms per price edit. See the [comparison and methods](docs/lab2/performance.md).

### Verify the running store

After startup, check that the Catalog backup reports `ready: true`. Run these commands in PowerShell with caching enabled.

```powershell
Invoke-RestMethod http://localhost:8093/health
1..2 | ForEach-Object {
    $reply = Invoke-WebRequest -UseBasicParsing http://localhost:8090/info/5
    $reply.Headers['X-Cache']
    $reply.Headers['X-Backend']
}
```

A cold lookup returns `MISS` then `HIT`. A warm entry can return two hits. For isolated purchase, recovery and consistency checks run `python tests/consistency.py`. Run `python tests/benchmark.py` to measure both cache modes and all three invalidation callbacks. See [test instructions](docs/lab2/testing.md) before refreshing the published results.

The primaries are fixed. Retry an interrupted purchase with its original `Idempotency-Key`. If replacing Order 2 with an empty database, restart Order 1 to replay historical orders.

## Lab 1 archive

See the [original design](docs/lab-design.md), [API contract](docs/api-contract.md), [output](docs/lab-output.md) and [tests](docs/testing.md) for the earlier single-replica implementation.

## Project Structure

Bazar.com is organized as a monorepo containing a separate GUI application and three independent backend services.

```text
Bazar-DOS-project/
├── DOS-GUI/                   # Next.js GUI
├── DOS-backend/
│   ├── frontend-service/      # Routes requests to backend services
│   ├── catalog-service/       # Manages book data and inventory
│   └── order-service/         # Processes purchases and records orders
├── docs/                      # API contract and manual test results
├── compose.yaml               # Docker Compose configuration
├── README.md
├── CONTRIBUTING.md
└── .gitignore
```

The services communicate through HTTP REST APIs using JSON.
The Next.js GUI is an optional presentation layer above the required frontend service. It does not replace any of the three microservices.


## Running with Docker Compose

### Prerequisites

- Docker Desktop with Docker Compose.
- Java JDK 24 and Maven to package the backend services.
- Node.js is not required on the host when running the GUI through Docker.
- Python 3.10+ for setup, tests and benchmarks.

### Configure the lab

From the repository root run `python setup_lab.py` once (or `py setup_lab.py` on Windows). It writes a random shared token to the ignored local `.env` file. Keep this file private. Alternatively set `CATALOG_REPLICATION_TOKEN` in the shell. Compose requires a non-empty value. This setup assumes a trusted local Docker network.

### Build the Java Services

Before building the Docker images, package each Java backend service using Maven:

```powershell
cd DOS-backend/catalog-service
mvn package

cd ../order-service
mvn package

cd ../frontend-service
mvn package

cd ../..
```

Alternatively, use the Maven `package` lifecycle goal for each service in IntelliJ IDEA.

The Maven Shade Plugin generates executable JAR files in each service's `target/` directory. The backend Dockerfiles copy these JAR files into their images.

### Start the Application

From the repository root, run:

```powershell
docker compose up --build -d
```

Docker Compose starts six containers for Lab 2. Each pair of replicas uses the same image.

| Component | Port | Description |
| --- | --- | --- |
| Next.js GUI | 3000 | Customer interface |
| Frontend Service | 8090 | Routes API requests |
| Catalog Service | 8091 | Book catalog and inventory |
| Order Service | 8092 | Purchase processing |
| Catalog 2 | 8093 | Independent catalog, internal port 8091 |
| Order 2 | 8094 | Forwards purchases to Order 1, which debits Catalog 1 |

Use the Java frontend on port 8090 for normal client calls. The internal Docker ports of the second replicas match the first pair. To compare caching modes set `CACHE_ENABLED=false` or `true` in the root `.env` and run `docker compose up -d` again. The default is enabled. See [the lab checks](docs/lab2/testing.md) for reproducible tests.

Open [http://localhost:3000](http://localhost:3000) to access the application.

### Check Container Status

```powershell
docker compose ps
foreach ($port in 8090..8094) {
    Invoke-RestMethod "http://localhost:$port/health"
}
```

### View Logs

```powershell
docker compose logs
```

To follow logs in real time:

```powershell
docker compose logs -f
```

### Persistent Storage

The Catalog and Order services use SQLite databases stored in named Docker volumes:

- `bazar-catalog-db-data` stores Catalog's `/data/catalog.db`.
- `bazar-order-data` stores Order's `/data/orders.db`.
- `bazar-catalog-2-data` stores the second catalog's `/data/catalog.db`.
- `bazar-order-2-data` stores the second order service's `/data/orders.db`.

Docker Compose creates these volumes automatically when needed. Existing volumes with the same names are reused.

The database files remain available after containers are stopped or recreated.

### Stop the Application

```powershell
docker compose down
```

This stops and removes the Compose containers and network without deleting the database volumes.

Do not use `docker compose down -v` if you want to preserve stored data.

### Rebuild After Changes

After modifying Java source code, run Maven `package` again for the affected service before rebuilding its Docker image.

```powershell
docker compose up --build -d
```

For additional details, see the [backend README](DOS-backend/README.md) and [GUI README](DOS-GUI/README.md).

## Running the GUI

See [DOS-GUI setup and validation instructions](DOS-GUI/README.md) for prerequisites, installation, development, production builds, and the student walkthrough.
