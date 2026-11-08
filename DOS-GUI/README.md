# Bazar.com bookstore client

This Next.js App Router project implements the three customer operations in DOS Lab 1. The browser makes real HTTP requests in both modes. By default, Next.js route handlers answer using the four books defined in `src/lib/mock-store.ts`.

## Run the client

Use Node.js 24 and npm. From the repository root:

```powershell
cd DOS-GUI
npm ci
npm run dev
```

Open http://localhost:3000 or the address printed by Next.js. For a production run, stop the development server, run `npm run lint` and `npm run build`, then start the built app with `npm start`.

## Follow a request through the code

1. **Select a topic.** The home page in `src/app/page.tsx` reads the topic from the URL and passes it to the catalog component as a React prop (an input). In `src/components/catalog.tsx`, a React effect requests results when the topic changes. Its cleanup cancels a pending read when the user leaves. This keeps results from a slow request off the new shelf.
2. **Watch the HTTP call.** Open the browser's developer tools and select Network, then Fetch/XHR. Choose Distributed systems. In `src/lib/api.ts`, `searchBooks` uses `fetch` to send `GET /api/search/distributed%20systems`. The encoded space keeps the topic in one URL segment. The matching Next.js file is `src/app/api/search/[topic]/route.ts`. Its GET handler reads the topic, looks up the static catalog, and returns the matching titles and item numbers as JSON.
3. **Render the result.** The API helper checks the HTTP status and reads the JSON response. The catalog component stores the list with `useState`. Updating this state tells React to render one book link per result. The types in `src/lib/books.ts` describe the fields that the screens expect.
4. **Open a book.** Choose RPCs for Noobs or submit item 2 in the lookup form. Both lead to `/books/2`. Next reads the dynamic segment in `src/app/books/[id]/page.tsx` and passes the ID to `src/components/book-detail.tsx`. This component requests `GET /api/info/2` for the data. On a fresh run the response is `{"title":"RPCs for Noobs","price":50,"quantity":5}`. The page URL opens a screen. The API URL returns the data that fills it.
5. **Buy one copy.** The button's click handler sends `POST /api/purchase/2`. Keeping the purchase in the click handler means loading or refreshing the page cannot place an order. The server checks availability and records one simulated sale in memory. HTTP 201 carries a receipt with an order number, the title, and the remaining quantity. Returning to the book triggers a fresh GET showing four copies.
6. **Inspect failures.** Item 999 returns HTTP 404. An unknown topic returns an empty list. If one tab buys the last copy while another still shows it as available, the second purchase returns HTTP 409. The screen refreshes the details after a failed purchase. It never automatically repeats the POST because the original purchase may already have succeeded.

## How the mock works

The static catalog holds the lab's four titles and two subjects. The appendix supplies book 2's price and quantity. The remaining prices and starting quantities are sample values. Successful purchases change a count held in the running Next.js server's memory. Tabs served by that process see the same stock. Restart the server to reset stock and receipt numbers. Each server instance has its own mock state, which is sufficient for a local classroom demo.

## Connect the lab services

Copy `.env.example` to `.env.local` and set `BOOKSTORE_API_URL` to the Java **frontend-service** address reachable from Next.js, for example `http://localhost:8080`. Restart the dev server. For production, set the variable before building and restart the built app.

The rules in `next.config.ts` forward the three requests before the mock handlers run. For example, the browser still requests `/api/info/2` and Next forwards it to `http://localhost:8080/info/2`. In the lab architecture, frontend-service sends search and info to catalog-service. It sends purchases to order-service, which checks and updates the catalog and records completed orders. Those services own the persistent data in the final system.

Search and info follow the lab appendix. The purchase method (POST), success status (201), sold-out status (409), and receipt shape are the client's proposed contract. If the real API uses different fields, adapt the response in `src/lib/api.ts`. If its paths differ, change the destinations in `next.config.ts`. Unset the variable and restart or rebuild to return to mock mode.

## Repeat the same requests without the screens

Run these in a second PowerShell window while the app is running. The POST buys one mock copy. Compare the quantities in the two info responses.

```powershell
Invoke-RestMethod 'http://localhost:3000/api/search/distributed%20systems'
Invoke-RestMethod 'http://localhost:3000/api/info/2'
Invoke-RestMethod -Method Post 'http://localhost:3000/api/purchase/2'
Invoke-RestMethod 'http://localhost:3000/api/info/2'
```

The title filter searches the books already returned for the selected subject. FormKit AutoAnimate animates additions and removals in the results grid. Both the plugin and the CSS transitions respect the system reduced-motion preference.
