# Bazar.com — DOS Labs 1 and 2

A distributed online bookstore project for **Distributed and Operating Systems (Fall 2026)**.

## Project Overview

Bazar.com started with four books in Lab 1 and now has seven across two topics, **Distributed Systems** and **Undergraduate School**. The services communicate through HTTP REST APIs.

## Required Architecture

| Service | Responsibility |
| --- | --- |
| Frontend | Receives client requests and exposes search, info, and purchase operations |
| Catalog | Stores book details (topic, price, quantity) and supports queries and updates |
| Order | Processes purchases, consults the catalog, adjusts stock, and records orders |

The three services must run independently in **three Linux Docker containers**, managed by **Docker Compose**. Services must be able to communicate via HTTP REST calls, and responses use JSON.

## Core Operations

- `search(topic)` — list books matching a topic.
- `info(item_number)` — retrieve information about a book.
- `purchase(item_number)` — attempt to buy one copy, if available.

The catalog must support query-by-topic, query-by-item, and updates to price or stock. The order service must keep a persistent record of orders.

## Lab Requirements

- Support concurrent requests.
- Persist catalog and order data on disk.
- Use a lightweight implementation and a simple data store (e.g., CSV or SQLite).
- Run and demonstrate the three services using Docker Compose.
- Test requests and capture relevant output/logs.
- Maintain meaningful Git history with multiple descriptive commits.
- Submit source code, output samples, and a 2–3 page design report (in `docs/`).

A GUI is **optional** according to the lab specification.


## Project Status

Bazar.com currently includes three Java backend services and a Next.js GUI.

The backend supports book searches, book information retrieval, and purchase processing through HTTP REST APIs. The Catalog and Order services use SQLite databases for persistent storage.

Catalog also supports direct stock increases, one-copy decrements, and price updates. See the [Catalog update API](docs/api-contract.md#4-catalog-updates), [isolated integration checks](docs/testing.md#catalog-update-integration-checks), and [lab design report](docs/lab-design.md).

The Next.js GUI is integrated with the Java frontend service and supports searching for books, viewing book details, and purchasing available books.

All four application components are containerized and can run together using Docker Compose. Named Docker volumes preserve Catalog and Order database files across container restarts and recreation.

Manual end-to-end testing covered service communication, purchases, and inventory updates. Separate Docker checks verified last-copy concurrency and persistence across a restart. See [Concurrency and Purchase Testing](docs/testing.md).

## Collaboration

Work is coordinated through GitHub. We plan to use feature branches, clear commit messages, and pull requests for review before merging into `main`.

## Source

Course handout: *Lab 1 — Bazar.com: A Multi-tier Online Book Store*.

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
| Order 2 | 8094 | Uses catalog-2 on internal port 8091 |

In Phase 3, the frontend alternates search and info requests between both catalogs. Purchases go to the first order service. Stock and price changes go to the first catalog. The second catalog can return stale data after a write until replication is implemented. Compose does not copy existing Lab 1 data to new volumes automatically.

To check routing, run `python tests/round_robin.py` with Python 3 while other clients are idle. It checks the frontend's `X-Backend` response header for sequential and concurrent reads and sends invalid book IDs to check write routing without changing data.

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
