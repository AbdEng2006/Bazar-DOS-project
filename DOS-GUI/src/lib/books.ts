// The screens and route handlers use these types to agree on the JSON fields.
export const topics = ["distributed systems", "undergraduate school"] as const;
export type SearchHit = { id: number; title: string };
export type BookInfo = { title: string; quantity: number; price: number };
export type Receipt = { orderId: number; title: string; quantity: number };

