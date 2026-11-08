# Bazar.com Backend

Java-based backend foundation for the Bazar.com Distributed Operating Systems (DOS) Lab project.

The backend consists of three independent Maven services using Spark Java. Each service runs as a separate HTTP server with its own port and provides a basic health-check endpoint.

The current implementation establishes the backend infrastructure only. Book searches, book details, purchases, database operations, and communication between services are not yet implemented.

## Prerequisites

- Java JDK 24, matching the source and target levels configured in each POM.
- Maven, either installed separately or provided by the IDE. No Maven version is pinned in the project files.
- IntelliJ IDEA for the run instructions below. The backend does not require the Ultimate edition.

The manually recorded development environment used JDK 24.0.2, IntelliJ IDEA's bundled Maven 3.9.16, and IntelliJ IDEA Ultimate for development and manual testing. This environment was not rechecked during this review.

Stack: Java 24, Maven, Spark Java 2.9.4, SLF4J Simple 1.7.36, and embedded Jetty. Jetty is a transitive dependency of Spark Java; the locally cached Spark 2.9.4 POM specifies Jetty `9.4.48.v20220622`.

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

| Service | Port | Endpoint |
| --- | --- | --- |
| Frontend Server | 8090 | `/health` |
| Catalog Server | 8091 | `/health` |
| Order Server | 8092 | `/health` |

The Java Frontend Server is separate from the optional Next.js GUI located in [DOS-GUI](../DOS-GUI/). The service ports are hardcoded in their Java main classes.

## Install and run

Open the repository in IntelliJ IDEA.

1. Configure the project and Maven runner to use JDK 24.
2. Import each service's `pom.xml` as a Maven project.
3. Reload Maven dependencies.
4. Run each service's main Java class:
    - `com.bazar.frontend.FrontendServer`
    - `com.bazar.catalog.CatalogServer`
    - `com.bazar.order.OrderServer`

Maven may need network access to download dependencies and build plugins. Each main class must run with its own service's Maven dependency classpath.

The three services can run simultaneously because each uses a different port. Ensure ports 8090, 8091, and 8092 are available before starting them. The current services do not call each other, so no startup order is required.

To stop a service, use the Stop button in IntelliJ IDEA.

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
  "service": "catalog"
}
```

**Order Server**

[http://localhost:8092/health](http://localhost:8092/health)

Expected response:

```json
{
  "status": "UP",
  "service": "order"
}
```

Each endpoint returns a fixed JSON response containing the service name and `"status": "UP"`. This confirms that the server can respond to the health route; it does not check storage, other services, or bookstore functionality. The examples are formatted for readability; the code returns compact JSON.

## Logging

Spark and Jetty use SLF4J for framework logging, with SLF4J Simple configured as the console logging implementation in each service's POM.

Spark Java 2.9.4 declares `slf4j-api`. Its own `slf4j-simple` dependency is test-scoped and is not supplied transitively to these services.

SLF4J Simple 1.7.36 provides the logging binding needed to avoid a missing `StaticLoggerBinder` warning when the Maven dependencies are present on the runtime classpath.

Application startup messages currently use `System.out.println`, rather than an SLF4J logger. The Frontend Server also catches initialization exceptions and writes their stack traces using `printStackTrace()`.

Manual validation during backend foundation setup recorded successful SLF4J logging on all three backend services (Frontend, Catalog, and Order), including Spark and Jetty initialization messages and no missing `StaticLoggerBinder` warnings. These checks were not re-executed during this review.

## Validation

The following manual results were recorded during backend foundation setup and were not re-executed during this review:

- All three Maven services compiled and started successfully in IntelliJ IDEA.
- All three `/health` endpoints returned the expected JSON responses.
- All three services ran simultaneously on separate ports.
- The Frontend Server started successfully on port 8090 after resolving a local port 8080 conflict.
- SLF4J logging was successfully verified on all three backend services.

These are recorded manual validation results, not automated test results. The backend projects contain no test sources or explicit test dependencies. No new builds, runtime checks, or tests were executed as part of this documentation update.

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

This stage covers backend foundation setup only.

The following features are not yet implemented:

- Book search and catalog information APIs.
- Purchase and order-processing APIs.
- SQLite database integration.
- HTTP communication between backend services.
- Working end-to-end integration with the Next.js GUI.
- Docker containerization and distributed deployment.

The GUI already supports forwarding bookstore requests through `BOOKSTORE_API_URL`, but the corresponding Java search, information, and purchase endpoints are not implemented. The actual Java Frontend Server uses port 8090; the GUI documentation and environment example use port 8080 as an example. See the [GUI README](../DOS-GUI/README.md) for its mock mode and forwarding setup.

These features are outside the current backend implementation.
