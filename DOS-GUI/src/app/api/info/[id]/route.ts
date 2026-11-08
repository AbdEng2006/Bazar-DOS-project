import { info } from "@/lib/mock-store";

// A URL parameter is text even if the user typed a number.
export async function GET(_: Request, context: RouteContext<"/api/info/[id]">) {
  const { id } = await context.params;
  const book = /^\d+$/.test(id) && info(Number(id));
  return book ? Response.json(book) : Response.json({ message: "Book not found." }, { status: 404 });
}

