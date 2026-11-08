import { BookDetail } from "@/components/book-detail";

// A folder named [id] matches /books/1, /books/2, etc. Await params on the
// server and pass the plain string as a prop to the interactive component.
export default async function Page({ params }: PageProps<"/books/[id]">) {
  const { id } = await params;
  return <BookDetail key={id} id={id} />;
}

