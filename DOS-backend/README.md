# Bazar.com Backend

Java-based backend foundation for the Bazar.com Distributed Operating Systems (DOS) Lab project.

The backend consists of three independent Maven services using Spark Java. Each service runs as a separate HTTP server with its own port and provides a basic health-check endpoint.

The backend implements book search, book information retrieval, and purchase processing through HTTP REST APIs. The services communicate with each other using configurable service URLs, while SQLite databases provide persistent storage for catalog information and purchase records. Docker Compose runs each backend service in a separate container.

## Prerequisites

- Java JDK 24, matching the source and target levels configured in each POM.
- Maven, either installed separately or provided by the IDE. No Maven version is pinned in the project files.
- IntelliJ IDEA for the run instructions below. The backend does not require the Ultimate edition.

The manually recorded development environment used JDK 24.0.2, IntelliJ IDEA's bundled Maven 3.9.16, and IntelliJ IDEA Ultimate for development and manual testing. This environment was not rechecked during this review.

Stack: Java 24, Maven, Spark Java 2.9.4, SLF4J Simple 1.7.36, and embedded Jetty. Jetty is a transitive dependency of Spark Java; the locally cached Spark 2.9.4 POM specifies Jetty `9.4.48.v20220622`.

Catalog and Order also use SQLite JDBC `3.54.1.0` and Gson `2.13.2`.

## Project structure

```text
DOS-backend/
├── frontend-service/
│   ├── pom.xml
│   └── src/main/java/com/bazar/frontend/
│       └── FrontendServer.java
├── catalog-service/
│   ├── pom.xml
│   └── src/main/java/com/bazar/catalog/
│       └── CatalogServer.java
├── order-service/
│   ├── pom.xml
│   └── src/main/java/com/bazar/order/
│       └── OrderServer.java
└── README.md
```

Each service is configured as an independent Maven project with its own dependencies and entry point. There is no parent POM in `DOS-backend/` or Maven wrapper in the backend projects.


## Services and ports

The backend consists of three independent Java services communicating through HTTP REST APIs.

| Service | Port | Responsibility |
| --- | --- | --- |
| Frontend Service | 8090 | Receives API requests and forwards them to Catalog or Order |
| Catalog Service | 8091 | Retrieves book information, searches by topic, and updates inventory |
| Order Service | 8092 | Processes purchases and stores order records |

### API Endpoints

| Service | Method | Endpoint | Description |
| --- | --- | --- | --- |
| Frontend | GET | `/health` | Service health check |
| Frontend | GET | `/search/:topic` | Search books by topic |
| Frontend | GET | `/info/:id` | Retrieve book details |
| Frontend | POST | `/purchase/:id` | Purchase one book |
| Frontend | POST | `/books/:id/increment` | Forward a stock increase to Catalog |
| Frontend | PUT | `/books/:id/price` | Forward a price update to Catalog |
| Catalog | GET | `/health` | Service health check |
| Catalog | GET | `/search/:topic` | Search books by topic |
| Catalog | GET | `/info/:id` | Retrieve book details |
| Catalog | POST | `/books/:id/decrement` | Decrease stock by one copy |
| Catalog | POST | `/books/:id/increment` | Add stock with a JSON `quantity` |
| Catalog | PUT | `/books/:id/price` | Set the price with a JSON `price` |
| Order | GET | `/health` | Service health check |
| Order | POST | `/purchase/:id` | Process and record a purchase |

The Java Frontend Service is separate from the optional Next.js GUI located in [DOS-GUI](../DOS-GUI/).

The service ports are defined in their Java server classes.

The GUI management page sends stock increases and price updates through Frontend. Catalog validates and saves the updates. These routes are not access-controlled in the lab prototype. See the [Catalog update API](../docs/api-contract.md#4-catalog-updates) for request bodies and errors.

## Configuration

### Service Communication

The Frontend Service forwards search and book information requests to the Catalog Service. Purchase requests are forwarded to the Order Service, which communicates with the Catalog Service to update inventory.

Service addresses can be configured through environment variables:

| Variable | Used by | Docker Compose value |
| --- | --- | --- |
| `CATALOG_URL` | Frontend, Order | `http://catalog:8091` |
| `ORDER_URL` | Frontend | `http://order:8092` |

When these variables are not set, the Java clients use `http://localhost:8091` for Catalog and `http://localhost:8092` for Order.


### Database Configuration

The Catalog and Order services use SQLite databases. Database file locations can be configured using environment variables.

| Variable | Service | Default value | Docker Compose value |
| --- | --- | --- | --- |
| `CATALOG_DB_PATH` | Catalog | `catalog.db` | `/data/catalog.db` |
| `ORDER_DB_PATH` | Order | `orders.db` | `/data/orders.db` |

When running locally without these environment variables, the database files are created relative to each service's working directory.

In Docker Compose, both services store their database files under `/data`. Catalog mounts `bazar-catalog-db-data` and Order mounts `bazar-order-data`.

This allows inventory updates and purchase records to remain available after container restarts or recreation.

## Install and run

The backend services can run locally using IntelliJ IDEA or inside Docker containers using Docker Compose.

### Option 1: Run locally using IntelliJ IDEA

1. Open the repository in IntelliJ IDEA.
2. Configure the project and Maven runner to use JDK 24.
3. Import each service's `pom.xml` as a Maven project.
4. Reload Maven dependencies.
5. Run each service's main Java class:
   - `com.bazar.catalog.CatalogServer`
   - `com.bazar.order.OrderServer`
   - `com.bazar.frontend.FrontendServer`

Maven may need network access to download dependencies and build plugins. Each main class must run with its own service's Maven dependency classpath.

The three services use separate ports (8090, 8091, and 8092), allowing them to run simultaneously.

For local development, start the Catalog and Order services before sending requests through the Frontend Service. The Frontend Service can start independently, but requests to unavailable backend services will not complete successfully.

To stop a service, use the Stop button in IntelliJ IDEA.

### Option 2: Run using Docker Compose

Docker Compose runs six containers. One Java frontend routes requests to two Catalog replicas and two Order replicas. The Next.js GUI connects to the Java frontend.

**Prerequisites:**
- Docker Desktop with Docker Compose.
- JDK 24 and Maven for building the Java JAR files.

From the repository root, package each backend service:

```powershell
cd DOS-backend/catalog-service
mvn package

cd ../order-service
mvn package

cd ../frontend-service
mvn package

cd ../..
```

If Maven is not available from the terminal, use the Maven `package` lifecycle goal in IntelliJ IDEA for each service.

The Maven Shade Plugin produces executable JAR files that are copied into the Docker images.

From the repository root, [initialize the shared token](../README.md#configure-the-lab) before starting Compose.

```powershell
python setup_lab.py
docker compose up --build -d
```

Check the running containers:

```powershell
docker compose ps
```

View backend logs:

```powershell
docker compose logs frontend-service catalog order
```

Stop the application:

```powershell
docker compose down
```

The Catalog and Order SQLite databases are stored in named Docker volumes and remain available after containers are stopped or recreated.

Avoid `docker compose down -v` when you want to preserve the database contents.

For the complete Docker setup and application ports, see the [root README](../README.md).

## Health-check endpoints

After starting the services, open the following URLs in a browser. Each endpoint handles `GET /health` and normally returns HTTP 200 with `Content-Type: application/json`.

**Frontend Server**

[http://localhost:8090/health](http://localhost:8090/health)

Expected response:

```json
{
  "status": "UP",
  "service": "frontend"
}
```

**Catalog Server**

[http://localhost:8091/health](http://localhost:8091/health)

Expected response:

```json
{
  "status": "UP",
  "service": "catalog",
  "role": "PRIMARY",
  "ready": true
}
```

**Order Server**

[http://localhost:8092/health](http://localhost:8092/health)

Expected response:

```json
{
  "status": "UP",
  "service": "order",
  "role": "PRIMARY"
}
```

These examples show the Compose primaries. Port 8093 serves the Catalog backup and 8094 serves the Order backup. Both report `"role": "BACKUP"`. Running a backend without replica settings selects `STANDALONE`.

`UP` confirms the HTTP route responds. A recovering Catalog backup returns `"ready": false` until it has installed the primary snapshot. Its reads return 503 during that window, and the frontend retries on the primary. Order health describes its role and does not verify replication progress.

## Logging

Spark and Jetty use SLF4J for framework logging, with SLF4J Simple configured as the console logging implementation in each service's POM.

Spark Java 2.9.4 declares `slf4j-api`. Its own `slf4j-simple` dependency is test-scoped and is not supplied transitively to these services.

SLF4J Simple 1.7.36 provides the logging binding needed to avoid a missing `StaticLoggerBinder` warning when the Maven dependencies are present on the runtime classpath.

Application startup messages currently use `System.out.println`, rather than an SLF4J logger. The Frontend Server also catches initialization exceptions and writes their stack traces using `printStackTrace()`.

Manual validation during backend foundation setup recorded successful SLF4J logging on all three backend services (Frontend, Catalog, and Order), including Spark and Jetty initialization messages and no missing `StaticLoggerBinder` warnings. These checks were not re-executed during this review.


## Validation

The project has been manually tested during backend development and Docker integration.

### Backend Foundation Testing

The following results were recorded during the initial backend setup:

- All three Maven services compiled and started successfully in IntelliJ IDEA.
- All three `/health` endpoints returned the expected JSON responses.
- All three services ran simultaneously on separate ports.
- The Frontend Service started successfully on port 8090 after resolving a local port 8080 conflict.
- SLF4J logging was verified on all three backend services without missing `StaticLoggerBinder` warnings.

### Docker and End-to-End Testing

The following manual tests were completed during Docker integration:

- Successfully built executable Java JAR files using Maven.
- Built Docker images for the three Java services and the Next.js GUI.
- Started all four application containers using Docker Compose.
- Verified HTTP communication between the Frontend, Catalog, and Order services.
- Verified book searches and book information retrieval through the GUI.
- Successfully processed purchases through the GUI and backend services.
- Confirmed that successful purchases decreased the available book quantity.
- Confirmed that purchase records were stored in the Order SQLite database.
- Stopped and restarted the Docker Compose application.
- Verified that catalog inventory changes and order records persisted after restarting the containers.

The [Docker concurrency run](../docs/testing.md#docker-concurrency-testing) recorded one successful decrement and one out-of-stock response, then one successful purchase and one out-of-stock response. It also verified that the resulting stock and order records persisted across a restart.

### Testing Limitations

These results come from manual testing, not an automated test suite.

The backend POMs do not include a Maven-managed test suite. The [Catalog update integration script](catalog-service/test-catalog-updates.ps1) exercises the three Java services with disposable SQLite databases. It prints formatted search and info results from the host client and verifies the Order service's `bought book <title>` log after a successful purchase. See [how to run the checks](../docs/testing.md#catalog-update-integration-checks).

The health-check endpoints confirm that each HTTP server is responding, but they do not independently verify database connectivity or communication with other services.

The previous dependency security findings are documented separately below. No new security scan was performed during Docker integration.

## Dependency security review

The previous IntelliJ IDEA dependency analysis identified security warnings associated with Spark Java 2.9.4 and its transitive Jetty dependencies (`9.4.48.v20220622` in Spark's POM). The findings below are recorded results from that analysis, not a current security scan. No supporting scan report, scan date, or CVE list is included in the repository.

The initial analysis reported 18 dependency warnings across the three Maven projects, with six findings per service.

The recorded warnings included multiple reported CVEs with different severity levels. The analysis was not rerun during this review, so the recorded counts and severity classifications have not been reassessed.

The warnings were recorded as unresolved at the time of the previous analysis; no new scan was performed to establish their current status. Future updates should evaluate compatible library versions, review security advisories, and retest all three services after any dependency changes.

Security scan results may change as new advisories become available.

## Main files

- [frontend-service/pom.xml](frontend-service/pom.xml): Frontend Server Maven configuration and dependencies.
- [FrontendServer.java](frontend-service/src/main/java/com/bazar/frontend/FrontendServer.java): Frontend Server entry point and health endpoint.
- [catalog-service/pom.xml](catalog-service/pom.xml): Catalog Server Maven configuration and dependencies.
- [CatalogServer.java](catalog-service/src/main/java/com/bazar/catalog/CatalogServer.java): Catalog Server entry point and health endpoint.
- [order-service/pom.xml](order-service/pom.xml): Order Server Maven configuration and dependencies.
- [OrderServer.java](order-service/src/main/java/com/bazar/order/OrderServer.java): Order Server entry point and health endpoint.


## Scope

The backend currently implements the core functionality required for the Bazar.com DOS Lab project.

### Implemented Features

- Three independent Java backend services using Spark Java.
- HTTP REST APIs for book searches and book information retrieval.
- Purchase processing through the Order Service.
- Inventory updates through the Catalog Service.
- SQLite database integration for catalog and order data.
- HTTP communication between backend services.
- Configurable service URLs using environment variables.
- Integration with the Next.js GUI.
- Docker containerization of all three backend services.
- Docker Compose deployment alongside the Next.js GUI.
- Persistent SQLite storage using named Docker volumes.
- Manual end-to-end testing of purchases, inventory updates, and database persistence.

### Current Limitations

- The Catalog update integration script runs separately from Maven. GUI end-to-end checks are manual.
- The health-check endpoints do not verify downstream services or database connectivity.
- Dependency security warnings identified during the previous review have not been reassessed.
- Recovery after stock is reduced but before the order is saved is an open design decision. The concurrency checks cover competing purchases for the last copy. See the [API contract](../docs/api-contract.md#decision-still-needed-during-implementation-design).

The Next.js GUI can forward requests to the Java Frontend Service through `BOOKSTORE_API_URL`. The Java Frontend Service runs on port 8090.

For GUI configuration, mock mode, and development instructions, see the [GUI README](../DOS-GUI/README.md).
