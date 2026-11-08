# Bazar.com — DOS Lab 1

A distributed online bookstore project for **Distributed and Operating Systems (Fall 2026)**.

## Project Overview

Bazar.com is a small bookstore that sells four books across two topics: **Distributed Systems** and **Undergraduate School**. The goal of this lab is to design, implement, deploy, and test a multi-tier application made of independent services communicating through HTTP REST APIs.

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

The Next.js GUI supports search, book details, and purchases using a Next.js mock API backed by static book fixtures. The backend uses three independent Java Maven projects; API contracts, persistence implementation, and Docker deployment remain future work.

## Collaboration

Work is coordinated through GitHub. We plan to use feature branches, clear commit messages, and pull requests for review before merging into `main`.

## Source

Course handout: *Lab 1 — Bazar.com: A Multi-tier Online Book Store*.

## Project Structure

Bazar.com is organized as a monorepo containing a separate GUI application and three independent backend services.

```text
DOS-Project/
├── DOS-GUI/                   # Next.js GUI foundation
├── DOS-backend/
│   ├── frontend-service/      # Handles incoming requests and routes them
│   ├── catalog-service/       # Manages book data and inventory
│   └── order-service/         # Processes purchases and records orders
├── docs/                      # Design documentation and test outputs (planned)
├── README.md
├── CONTRIBUTING.md
└── .gitignore
```

Each backend service is an independent Java Maven project with its own `pom.xml`. The services will communicate through HTTP REST APIs using JSON.

The Next.js GUI is an optional presentation layer above the required frontend service. It does not replace any of the three microservices.

**Current status:** The three backend Maven projects have been initialized. The GUI runs locally and can forward its requests to the Java frontend service once the backend REST endpoints and Docker deployment are ready.

## Running the GUI

See [DOS-GUI setup and validation instructions](DOS-GUI/README.md) for prerequisites, installation, development, production builds, and the student walkthrough.
