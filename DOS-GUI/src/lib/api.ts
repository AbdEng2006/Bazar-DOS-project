import type { SearchHit, BookInfo, Receipt } from "./books";

// One boundary between React and HTTP. fetch rejects on connection failure,
// but a server response such as 409 still resolves, so inspect response.ok.
async function request<T>(path: string, method: "GET" | "POST" | "PUT", signal?: AbortSignal, body?: object): Promise<T> {
  const response = await fetch("/api/" + path, {
    method, signal, cache: "no-store",
    ...(body && { headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) }),
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.message || `Bookstore request failed (${response.status}).`);
  }
  return response.json();
}

// encodeURIComponent preserves a whole topic as ONE path segment.
// TypeScript describes our agreed JSON shapes; it doesn't validate a live service.
export function searchBooks(topic: string, signal: AbortSignal) {
  return request<SearchHit[]>("search/" + encodeURIComponent(topic), "GET", signal);
}
export function getBook(id: string, signal?: AbortSignal) {
  return request<BookInfo>("info/" + encodeURIComponent(id), "GET", signal);
}
export function buyBook(id: string) {
  return request<Receipt>("purchase/" + encodeURIComponent(id), "POST");
}

export function searchManagedBooks(topic: string, signal: AbortSignal) {
  return request<SearchHit[]>("manage/search/" + encodeURIComponent(topic), "GET", signal);
}

export function getManagedBook(id: number, signal?: AbortSignal) {
  return request<BookInfo>(`manage/info/${id}`, "GET", signal);
}

export function addStock(id: number, quantity: number) {
  return request<BookInfo>(`manage/books/${id}/increment`, "POST", undefined, { quantity });
}

export function setBookPrice(id: number, price: number) {
  return request<BookInfo>(`manage/books/${id}/price`, "PUT", undefined, { price });
}

