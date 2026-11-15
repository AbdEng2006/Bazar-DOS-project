# Bazar.com API Contract

This is our shared reference for connecting the services. It records API paths, JSON fields, and responses.

## What is an API contract?

An agreement between the service sending a request and the service receiving it: which path and HTTP method to use, and what to return on success or failure.

For example, if one side expects a field named `quantity`, the other side must use that exact name.

## Shared rules

- Responses use JSON and an HTTP status code.
- Use the field names and types shown below.
- Search, book details, purchases, and the one-copy decrement need no request body. The Catalog stock increase and price update use JSON request bodies.
- The GUI calls `/api/search/...`, `/api/info/...`, or `/api/purchase/...`.
- Next.js forwards these requests to Frontend Service without `/api`, for example `/info/2`.
- The GUI is the Next.js user interface. Frontend Service is a separate Java server.

## 1. Search

Request flow: GUI → Frontend Service → Catalog Service.

Frontend Service calls Catalog Service using:

```http
GET /search/{topic}
```

Example (`%20` represents a space in the URL):

```http
GET /search/distributed%20systems
```

Catalog returns **200** with a JSON array:

```json
[
  {
    "id": 2,
    "title": "RPCs for Noobs"
  }
]
```

| Field | Type | Meaning |
| --- | --- | --- |
| `id` | Integer | Book ID |
| `title` | String | Book title |

The array can contain several books. If no books match, return **200** with `[]`.

Frontend passes the same array to the GUI. The GUI displays the titles and uses each ID to open the book details.

## 2. Book details (info)

Request flow: GUI → Frontend Service → Catalog Service.

Frontend Service calls Catalog Service using:

```http
GET /info/{id}
```

Example:

```http
GET /info/2
```

If the book exists, Catalog returns **200** with one JSON object:

```json
{
  "title": "RPCs for Noobs",
  "price": 50,
  "quantity": 5
}
```

| Field | Type | Meaning |
| --- | --- | --- |
| `title` | String | Book title |
| `price` | Number (decimals allowed) | Price of one copy |
| `quantity` | Integer | Copies currently available |

We do not repeat `id` in the response because it is already in the request.

A book with zero stock still exists: return **200** with `quantity: 0`.

Frontend passes the same response and HTTP status to the GUI.

If the book does not exist, return **404**:

```json
{
  "code": "BOOK_NOT_FOUND",
  "message": "Book not found."
}
```

## 3. Purchase

Request flow: GUI → Frontend Service → Order Service → Catalog Service.

Each purchase request buys **one copy** and has no request body.

### A. Request a purchase

Frontend receives the purchase request and forwards it to Order Service:

```http
POST /purchase/{id}
```

Example:

```http
POST /purchase/2
```

### B. Reduce stock

Order Service calls Catalog Service:

```http
POST /books/2/decrement
```

The general path is `/books/{id}/decrement`. This is an internal service request.

Catalog checks availability and reduces stock by one in a single operation protected against concurrent requests. If two customers try to buy the last copy at the same time, one succeeds and the other receives an out-of-stock error.

After a successful reduction, Catalog returns **200** to Order Service with the updated book details:

```json
{
  "title": "RPCs for Noobs",
  "price": 50,
  "quantity": 4
}
```

Catalog checks the actual stock when processing the purchase. The quantity previously shown in the GUI may have changed.

### C. Save the order and return a receipt

After the stock reduction succeeds, Order Service saves the order permanently and assigns it an order ID. It then returns **201** with a receipt:

```json
{
  "orderId": 17,
  "title": "RPCs for Noobs",
  "quantity": 4
}
```

| Field | Type | Meaning |
| --- | --- | --- |
| `orderId` | Integer | Order ID |
| `title` | String | Purchased book title |
| `quantity` | Integer | Stock remaining after this purchase |

**`quantity: 4` means four copies remain. The customer bought one copy.**

Frontend passes the same receipt and status **201** to the GUI.

### D. Purchase errors

If the book does not exist, return **404** with the same `BOOK_NOT_FOUND` error shown in the info section.

If the book exists but has no stock, return **409**:

```json
{
  "code": "OUT_OF_STOCK",
  "message": "Book is out of stock."
}
```

These errors travel from Catalog through Order and Frontend to the GUI. In either case, no successful order is recorded.

## 4. Catalog updates

These operations use a positive 32-bit integer book ID in the path. Catalog (port `8091`) owns the updates. Java Frontend (port `8090`) also accepts and forwards the stock increase and price update on the same paths. The GUI management page calls the same-origin routes below, which Next.js rewrites to Java Frontend in Backend Mode.

| GUI route | Java Frontend route |
| --- | --- |
| `GET /api/manage/search/{topic}` | `GET /search/{topic}` |
| `GET /api/manage/info/{id}` | `GET /info/{id}` |
| `POST /api/manage/books/{id}/increment` | `POST /books/{id}/increment` |
| `PUT /api/manage/books/{id}/price` | `PUT /books/{id}/price` |

Management requests in Mock Mode return HTTP `503 BACKEND_REQUIRED`. Java Frontend preserves Catalog's status and JSON body. A communication failure during an update returns `503 CATALOG_UNAVAILABLE` with a message to check the current values before retrying. Management routes have no access control in this lab prototype.

| Request | Body | Effect |
| --- | --- | --- |
| `POST /books/{id}/increment` | `{"quantity":3}` | Add a positive whole number of copies. The resulting stock cannot exceed `2147483647`. |
| `POST /books/{id}/decrement` | None | Remove one available copy. This is the same operation Order uses for purchases. |
| `PUT /books/{id}/price` | `{"price":12.75}` | Replace the price with a finite, non-negative JSON number representable by the existing SQLite REAL storage. Zero is allowed. |

Each successful update returns **200** with the updated `title`, `price`, and `quantity`. The stock changes use guarded SQL updates, and price updates change only the price column. A successful response reflects the row updated by that request. Later concurrent requests can change it again.

Order's one-copy decrement checks availability and updates stock in the same Catalog request. This satisfies the lab's availability check without creating a gap between a separate stock read and the update.

Errors use the standard JSON `code` and `message` fields:

| HTTP status | Code | When returned |
| --- | --- | --- |
| 400 | `INVALID_BOOK_ID` | The path ID is invalid. |
| 400 | `INVALID_QUANTITY` | The increase body is invalid, or its quantity is missing, nonnumeric, fractional, non-positive, or outside the 32-bit range. |
| 400 | `INVALID_PRICE` | The price body is invalid, or the price is missing, nonnumeric, negative, or outside the representable range. |
| 404 | `BOOK_NOT_FOUND` | The book does not exist. |
| 409 | `OUT_OF_STOCK` | A one-copy decrement was requested at zero stock. |
| 409 | `STOCK_LIMIT_EXCEEDED` | The requested increase would exceed the stock limit. |
| 500 | `INTERNAL_ERROR` | The database operation failed. |

## Responsibilities

| Component | Responsibility |
| --- | --- |
| GUI | Send requests and display results and messages |
| Frontend Service | Route requests and pass back responses and HTTP statuses |
| Catalog Service | Own book data and stock; check availability and reduce stock |
| Order Service | Coordinate purchases with Catalog and save orders permanently |

## Decision still needed during implementation design

We still need to decide how to recover if Order Service fails after stock is reduced but before the order is saved. Protecting stock against concurrent requests does not solve this failure case by itself.

The GUI must **not automatically retry a purchase after a connection failure**. The purchase may have succeeded even if its response never arrived. Repeating the request could buy another copy.

## Quick reference

| Operation | Request | Success | Response |
| --- | --- | --- | --- |
| Search | `GET /search/{topic}` | `200` | Array of books, each with `id` and `title` |
| Info | `GET /info/{id}` | `200` | Object with `title`, `price`, and `quantity` |
| Purchase | `POST /purchase/{id}` | `201` | Object with `orderId`, `title`, and remaining `quantity` |

Before changing a path, field name, or field type, agree on the change together and update this reference.
