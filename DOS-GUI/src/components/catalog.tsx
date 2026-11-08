"use client";
import { useAutoAnimate } from "@formkit/auto-animate/react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { searchBooks } from "@/lib/api";
import { topics, type SearchHit } from "@/lib/books";

// The selected topic comes from the URL so Back, Forward, and shared links work.
export function Catalog({ topic }: { topic: string }) {
  const [items, setItems] = useState<SearchHit[]>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  // Filter the current HTTP response locally so typing never sends another request.
  const [query, setQuery] = useState("");
  const [shelf] = useAutoAnimate<HTMLDivElement>({ duration: 220 });
  const visible = items?.filter(book => book.title.toLowerCase().includes(query.trim().toLowerCase()));
  useEffect(() => {
    const controller = new AbortController();
    searchBooks(topic, controller.signal).then(setItems).catch(reason => {
      if (!controller.signal.aborted) setError(reason.message);
    });
    // Stop an old response from overwriting a newer topic on a slow connection.
    return () => controller.abort();
  }, [topic, attempt]);

  return <main>
    <section className="shelf-hero"><p className="eyebrow">Bazar / Book catalog</p>
    <h1>The bookshelves</h1>
    <p className="intro">Browse the collection by subject, or look up a book by its item number.</p></section>
    <nav className="topics" aria-label="Subjects">{topics.map(name =>
      <Link key={name} href={"/?topic=" + encodeURIComponent(name)} aria-current={topic === name ? "page" : undefined}>{name}</Link>
    )}</nav>
    <label className="filter">Filter this shelf<input type="search" value={query} onChange={event => setQuery(event.target.value)} placeholder="Search book titles…" /></label>
    <div className="section-title"><h2>{topic}</h2><small aria-live="polite">{visible && `${visible.length} of ${items?.length} books`}</small></div>
    {error ? <p role="alert">{error} <button onClick={() => { setError(""); setAttempt(n => n + 1); }}>Try again</button></p>
      : !items ? <p role="status">Searching the catalog…</p>
      : !items.length ? <p>No books found for this subject.</p>
      : <div className="grid" ref={shelf}>{!visible?.length && <p>No titles match your search. <button onClick={() => setQuery("")}>Clear filter</button></p>}{visible?.map(book => <Link className="card" key={book.id} href={"/books/" + book.id}>
        <span className={"cover tone" + (book.id % 4)} aria-hidden="true"><b>B.</b><i>№ {String(book.id).padStart(2, "0")}</i></span>
        <span className="card-copy"><small>Item {book.id}</small><strong>{book.title}</strong><span>View book →</span></span>
      </Link>)}</div>}
    <form className="lookup" action="/lookup">
      <label htmlFor="item">Find by item number</label>
      <input id="item" name="id" type="number" min="1" step="1" required placeholder="e.g. 2" />
      <button>Find book</button>
    </form>
  </main>;
}
