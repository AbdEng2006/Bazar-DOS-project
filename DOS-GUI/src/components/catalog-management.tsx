"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { addStock, getManagedBook, searchManagedBooks, setBookPrice } from "@/lib/api";
import { topics, type BookInfo, type SearchHit } from "@/lib/books";

const maxStock = 2_147_483_647;

function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : "The catalog request failed.";
}

export function CatalogManagement() {
  const [books, setBooks] = useState<SearchHit[]>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    Promise.all(topics.map(topic => searchManagedBooks(topic, controller.signal)))
      .then(results => {
        if (controller.signal.aborted) return;
        const byId = new Map(results.flat().map(book => [book.id, book]));
        setBooks([...byId.values()].sort((a, b) => a.id - b.id));
      })
      .catch(reason => {
        if (!controller.signal.aborted) setError(errorMessage(reason));
      });
    return () => controller.abort();
  }, [attempt]);

  if (error) return <div role="alert">
    <p>{error}</p>
    <button onClick={() => { setError(""); setAttempt(n => n + 1); }}>Try again</button>
  </div>;
  if (!books) return <p role="status">Loading the live catalog…</p>;
  if (!books.length) return <p>No books found.</p>;
  return <div className="grid">{books.map(book => <ManagedBook key={book.id} book={book} />)}</div>;
}

function ManagedBook({ book }: { book: SearchHit }) {
  const [details, setDetails] = useState<BookInfo>();
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [pending, setPending] = useState<"stock" | "price">();
  const [attempt, setAttempt] = useState(0);
  const saving = useRef(false);

  useEffect(() => {
    const controller = new AbortController();
    getManagedBook(book.id, controller.signal).then(result => {
      if (!controller.signal.aborted) setDetails(result);
    }).catch(reason => {
      if (!controller.signal.aborted) setError(errorMessage(reason));
    });
    return () => controller.abort();
  }, [book.id, attempt]);

  async function save(event: FormEvent<HTMLFormElement>, action: "stock" | "price") {
    event.preventDefault();
    if (saving.current || !details) return;
    const form = event.currentTarget;
    const raw = String(new FormData(form).get(action) ?? "").trim();
    const value = Number(raw);
    setNotice("");
    setError("");

    if (action === "stock" && (!/^\d+$/.test(raw) || !Number.isInteger(value) || value <= 0 || value > maxStock)) {
      setError("Enter a whole number from 1 to 2,147,483,647.");
      return;
    }
    if (action === "price" && (!/^(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$/.test(raw)
        || !Number.isFinite(value) || (value === 0 && /[1-9]/.test(raw.split(/[eE]/)[0])))) {
      setError("Enter a finite, nonnegative price.");
      return;
    }

    saving.current = true;
    setPending(action);
    try {
      const updated = action === "stock" ? await addStock(book.id, value) : await setBookPrice(book.id, value);
      setDetails(updated);
      setNotice(action === "stock" ? "Stock added." : "Price updated.");
      form.reset();
    } catch (reason) {
      setError(errorMessage(reason));
    } finally {
      saving.current = false;
      setPending(undefined);
    }
  }

  function refresh() {
    setDetails(undefined);
    setError("");
    setNotice("");
    setAttempt(n => n + 1);
  }

  return <article className="detail management-card" aria-labelledby={`managed-book-${book.id}`}>
    <p className="eyebrow">Item {book.id}</p>
    <h2 id={`managed-book-${book.id}`}>{details?.title ?? book.title}</h2>
    {details ? <>
      <dl><div><dt>Stock</dt><dd>{details.quantity}</dd></div><div><dt>Price</dt><dd>{details.price}</dd></div></dl>
      <form className="management-form" noValidate onSubmit={event => save(event, "stock")}>
        <label>Quantity to add<input name="stock" inputMode="numeric" disabled={!!pending} /></label>
        <button disabled={!!pending} aria-busy={pending === "stock"}>{pending === "stock" ? "Adding…" : "Add Stock"}</button>
      </form>
      <form className="management-form" noValidate onSubmit={event => save(event, "price")}>
        <label>New price<input name="price" inputMode="decimal" disabled={!!pending} /></label>
        <button disabled={!!pending} aria-busy={pending === "price"}>{pending === "price" ? "Updating…" : "Update Price"}</button>
      </form>
    </> : !error && <p role="status">Loading book details…</p>}
    {notice && <p className="management-feedback" role="status">{notice}</p>}
    {error && <div className="management-feedback" role="alert">
      <p>{error}</p>
      <button disabled={!!pending} onClick={refresh}>Reload book details</button>
    </div>}
  </article>;
}
