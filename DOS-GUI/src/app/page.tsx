import { Catalog } from "@/components/catalog";
import { topics } from "@/lib/books";

// Next reads ?topic=... on the server. A new key resets the loading state
// when navigating between shelves instead of flashing the previous results.
export default async function Home({ searchParams }: PageProps<"/">) {
  const { topic } = await searchParams;
  const selected = typeof topic === "string" && topic.trim() ? topic : topics[0];
  return <Catalog key={selected} topic={selected} />;
}
