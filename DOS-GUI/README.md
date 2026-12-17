# Bazar.com bookstore client

This Next.js App Router application provides the graphical user interface for the Bazar.com Distributed Operating Systems (DOS) Lab project.

The GUI supports three main customer operations: searching for books by topic, viewing book information, and purchasing books.

The application supports two operating modes:

- **Mock Mode:** Next.js handles API requests using the sample catalog defined in `src/lib/mock-store.ts`. This mode is useful for local development and demonstrations without running the Java backend.
- **Backend Mode:** Next.js forwards API requests to the Java Frontend Service, which communicates with the Catalog and Order services. These services use SQLite databases for persistent storage.

The GUI can run locally using Node.js and npm or inside a Docker container managed by Docker Compose alongside the backend services.


## Run the client

The GUI can run locally using Node.js and npm or as part of the complete application using Docker Compose.

### Option 1: Run locally using Node.js

**Prerequisites:**
- Node.js 24 for local development (the Docker image uses Node.js 22)
- npm

From the repository root in PowerShell on Windows:

```powershell
cd DOS-GUI
npm.cmd ci
npm.cmd run dev
```

Open [http://localhost:3000](http://localhost:3000) or the address printed by Next.js.

By default, the application runs in Mock Mode when `BOOKSTORE_API_URL` is not configured.

To connect to the Java backend locally, configure `BOOKSTORE_API_URL` as explained in the [Connect the lab services](#connect-the-lab-services) section.

For a production build, stop the development server and run:

```powershell
npm.cmd run lint
npm.cmd run build
npm.cmd start
```

### Option 2: Run using Docker Compose

Docker Compose runs the Next.js GUI together with the three Java backend services.

**Prerequisites:**
- Docker Desktop with Docker Compose
- JDK 24 and Maven to package the Java backend services

Before building the Docker images, [package each Java backend service using Maven](../README.md#build-the-java-services).

From the repository root, [initialize the shared token](../README.md#configure-the-lab) before starting Compose.

```powershell
python setup_lab.py
docker compose up --build -d
```

Open [http://localhost:3000](http://localhost:3000).

In Docker Compose, the GUI uses Backend Mode and communicates with the Java Frontend Service through:

```text
http://frontend-service:8090
```

The `BOOKSTORE_API_URL` environment variable is configured during the Docker image build.

Check the containers:

```powershell
docker compose ps
```

Stop the application:

```powershell
docker compose down
```

The SQLite databases are stored in persistent Docker volumes. Avoid using `docker compose down -v` if you want to preserve existing catalog and order data.

For complete backend packaging instructions and Docker configuration, see the [root README](../README.md).


## Manage the catalog

Run the GUI in Backend Mode, then choose **Manage catalog** in the header or open `/manage`. Each book card displays its current stock and price.

- Enter a positive whole-number quantity and select **Add Stock**.
- Enter a finite, nonnegative price and select **Update Price**. A price of zero is allowed.
- A successful response refreshes both displayed values on the affected card. While a request is pending, both actions on that card are disabled.
- If an update fails or its outcome cannot be confirmed, check the message and reload the book details before trying again.

Next.js forwards these requests to Java Frontend, which calls Catalog. The page requires the Java services in Backend Mode. It is separate from customer search and purchase. **Management actions are not access-controlled in this lab prototype.** Anyone who can reach the application can use them. See the [Catalog update API](../docs/api-contract.md#4-catalog-updates).

## Follow a request through the code

The following steps explain how a customer request moves through the Next.js GUI. The browser-side flow is the same in Mock Mode and Backend Mode, but the server handling the request depends on the configuration.

1. **Select a topic.** The home page in `src/app/page.tsx` reads the topic from the URL and passes it to the catalog component as a React prop. In `src/components/catalog.tsx`, a React effect requests results when the topic changes. Its cleanup cancels a pending read when the user leaves, preventing results from an outdated request from appearing on the new shelf.

2. **Watch the HTTP call.** Open the browser's developer tools and select Network, then Fetch/XHR. Choose Distributed systems. In `src/lib/api.ts`, `searchBooks` uses `fetch` to send `GET /api/search/distributed%20systems`. The encoded space keeps the topic in one URL segment.

    - **Mock Mode:** The Next.js route handler in `src/app/api/search/[topic]/route.ts` searches the sample catalog and returns matching books as JSON.
    - **Backend Mode:** The rewrite configured in `next.config.ts` forwards the request to the Java Frontend Service, which requests the matching books from the Catalog Service.

3. **Render the result.** The API helper checks the HTTP status and reads the JSON response. The catalog component stores the returned list using `useState`. React then renders one book link per result. The types in `src/lib/books.ts` describe the fields expected by the GUI.

4. **Open a book.** Select a book or enter its item number in the lookup form. Next.js opens `/books/:id` using the dynamic route in `src/app/books/[id]/page.tsx`, which passes the ID to `src/components/book-detail.tsx`. This component requests `GET /api/info/:id`.

    - **Mock Mode:** Book information comes from the sample catalog. For example, book 2 is initially returned as `{"title":"RPCs for Noobs","price":50,"quantity":5}`.
    - **Backend Mode:** The Java Frontend Service retrieves the book information from the Catalog Service, which uses SQLite storage.

5. **Buy one copy.** The purchase button sends `POST /api/purchase/:id` from its click handler. Loading or refreshing a page does not automatically place an order.

    - **Mock Mode:** The Next.js server checks the available quantity, updates its in-memory stock, and returns a simulated purchase receipt.
    - **Backend Mode:** The Java Frontend Service forwards the purchase request to the Order Service. The Order Service communicates with the Catalog Service to decrease the available quantity and stores the purchase record in SQLite.

   After a successful purchase, the GUI can request updated book information to display the remaining quantity.

6. **Inspect failures.** Requesting an unknown book ID may return HTTP 404, while attempting to purchase a sold-out book may return HTTP 409. The GUI handles unsuccessful responses and refreshes book details after a failed purchase. It does not automatically retry purchase POST requests because a previous request might already have succeeded.

The browser always communicates with the Next.js `/api/...` routes. In Backend Mode, Next.js forwards these requests to the Java services through the configured backend URL.

## How the mock works

The static catalog holds the lab's four titles and two subjects. The appendix supplies book 2's price and quantity. The remaining prices and starting quantities are sample values. Successful purchases change a count held in the running Next.js server's memory. Tabs served by that process see the same stock. Restart the server to reset stock and receipt numbers. Each server instance has its own mock state, which is sufficient for a local classroom demo.


## Connect the lab services

The Next.js GUI communicates with the Java Frontend Service through the `BOOKSTORE_API_URL` configuration variable.

### Local Backend Connection

To connect the GUI to the Java backend while running locally:

1. Start the Catalog Service on port 8091.
2. Start the Order Service on port 8092.
3. Start the Java Frontend Service on port 8090.
4. Copy `.env.example` to `.env.local` inside `DOS-GUI`.
5. Add the active line `BOOKSTORE_API_URL=http://localhost:8090`. The commented example uses port `8080`.
6. Restart the Next.js development server.

The browser continues to request Next.js API routes such as `/api/info/2`. The rewrite rules in `next.config.ts` forward these requests to the Java Frontend Service at `http://localhost:8090/info/2`.

### Docker Backend Connection

When running with Docker Compose, the GUI connects to the Java Frontend Service using the Docker service hostname:

```env
BOOKSTORE_API_URL=http://frontend-service:8090
```

This value is configured during the GUI Docker image build.

The GUI container communicates with the Java services through the internal Docker Compose network. The browser accesses the GUI through `http://localhost:3000`.

### Request Routing

The application uses the following request flow:

```text
Browser
   |
   v
Next.js GUI (Port 3000)
   |
   v
Java Frontend Service (Port 8090)
   |
   +---- Search / Book Info ----> Catalog Service (Port 8091)
   |
   +---- Purchase -------------> Order Service (Port 8092)
                                      |
                                      v
                               Catalog Service
                               (Inventory Update)
```

The Catalog Service stores book information and inventory in SQLite. The Order Service stores purchase records in a separate SQLite database.

The GUI uses the following API endpoints:

| Method | GUI Endpoint | Java Frontend Endpoint | Purpose |
| --- | --- | --- | --- |
| GET | `/api/search/:topic` | `/search/:topic` | Search books by topic |
| GET | `/api/info/:id` | `/info/:id` | Retrieve book information |
| POST | `/api/purchase/:id` | `/purchase/:id` | Purchase one book |

### Return to Mock Mode

To run the GUI without the Java backend, remove or unset `BOOKSTORE_API_URL` and restart the Next.js development server.

For a production build, configure the environment variable before running `npm.cmd run build` on Windows. Changing this build-time configuration requires rebuilding the application. The supplied Compose configuration builds the GUI in Backend Mode.



## Repeat the same requests without the screens

The following PowerShell commands test the GUI API endpoints directly without using the browser interface.

Start the application in either Mock Mode or Backend Mode, then open a second PowerShell window.

```powershell
Invoke-RestMethod 'http://localhost:3000/api/search/distributed%20systems'
Invoke-RestMethod 'http://localhost:3000/api/info/2'
Invoke-RestMethod -Method Post 'http://localhost:3000/api/purchase/2'
Invoke-RestMethod 'http://localhost:3000/api/info/2'
```

The first request searches for books about distributed systems. The second retrieves book 2's details. The POST request attempts to purchase one copy, and the final GET retrieves the updated book information.

- **Mock Mode:** Purchases update the in-memory sample catalog. Restarting the Next.js server resets the mock inventory.
- **Backend Mode:** Requests are forwarded to the Java services. Successful purchases update the SQLite databases, and the changes persist across container restarts.

The purchase request changes inventory when successful. Repeatedly running these commands may reduce the available quantity.

The title filter searches the books already returned for the selected subject. FormKit AutoAnimate animates additions and removals in the results grid. Both the plugin and the CSS transitions respect the system reduced-motion preference.
