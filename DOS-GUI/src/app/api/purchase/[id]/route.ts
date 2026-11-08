import { purchase } from "@/lib/mock-store";

// POST changes state. Merely opening a book link (GET) must never buy it.
export async function POST(_: Request, context: RouteContext<"/api/purchase/[id]">) {
  const { id } = await context.params;
  const result = /^\d+$/.test(id) ? purchase(Number(id)) : "missing";
  if (result === "missing") return Response.json({ message: "Book not found." }, { status: 404 });
  if (result === "sold-out") return Response.json({ message: "This book is sold out." }, { status: 409 });
  return Response.json(result, { status: 201 });
}

