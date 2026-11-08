import { search } from "@/lib/mock-store";

// Next decodes the topic from the URL. Return only the title and ID of each match.
export async function GET(_: Request, context: RouteContext<"/api/search/[topic]">) {
  const { topic } = await context.params;
  return Response.json(search(topic));
}

