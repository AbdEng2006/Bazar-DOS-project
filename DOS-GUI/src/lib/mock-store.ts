import type { BookInfo, Receipt, SearchHit } from "./books";

// Keep these fixtures aligned with the initial rows in CatalogDatabase.
const catalog = [
  { id: 1, title: "How to get a good grade in DOS in 40 minutes a day", topic: "distributed systems", price: 35, quantity: 4 },
  { id: 2, title: "RPCs for Noobs", topic: "distributed systems", price: 50, quantity: 5 },
  { id: 3, title: "Xen and the Art of Surviving Undergraduate School", topic: "undergraduate school", price: 40, quantity: 3 },
  { id: 4, title: "Cooking for the Impatient Undergrad", topic: "undergraduate school", price: 25, quantity: 2 },
  { id: 5, title: "How to finish Project 3 on time", topic: "distributed systems", price: 30, quantity: 5 },
  { id: 6, title: "Why theory classes are so hard.", topic: "undergraduate school", price: 35, quantity: 4 },
  { id: 7, title: "Spring in the Pioneer Valley", topic: "undergraduate school", price: 20, quantity: 6 },
] as const;

// Next can load each route as a separate module. Keep the simulated sales
// on the server process so info and purchase see the same counts across tabs.
// Restarting the local server clears these counts and restores the starting stock.
type MockSales = { sold: Map<number, number>; nextOrderId: number };
const server = globalThis as typeof globalThis & { bazarMockSales?: MockSales };
const sales = server.bazarMockSales ??= { sold: new Map(), nextOrderId: 1 };

export function search(topic: string): SearchHit[] {
  const subject = topic.trim().toLowerCase();
  return catalog.filter(book => book.topic === subject).map(({ id, title }) => ({ id, title }));
}

export function info(id: number): BookInfo | undefined {
  const book = catalog.find(entry => entry.id === id);
  if (!book) return undefined;
  return { title: book.title, price: book.price, quantity: book.quantity - (sales.sold.get(id) ?? 0) };
}

export function purchase(id: number): Receipt | "missing" | "sold-out" {
  const book = info(id);
  if (!book) return "missing";
  if (book.quantity === 0) return "sold-out";

  // There is no await between checking and updating stock. A second request
  // in this process sees the first sale before deciding if another copy exists.
  sales.sold.set(id, (sales.sold.get(id) ?? 0) + 1);
  console.info("bought book", book.title);
  return { orderId: sales.nextOrderId++, title: book.title, quantity: book.quantity - 1 };
}
