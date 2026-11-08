"use client";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { buyBook, getBook } from "@/lib/api";
import type { BookInfo, Receipt } from "@/lib/books";

export function BookDetail({ id }: { id: string }) {
  const [book, setBook] = useState<BookInfo>();
  const [receipt, setReceipt] = useState<Receipt>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const buying = useRef(false);
  // Reading details is safe on mount or refresh. A purchase belongs only
  // in the click handler so navigating to this page never creates an order.
  useEffect(() => {
    const controller = new AbortController();
    getBook(id, controller.signal).then(setBook).catch(reason => {
      if (!controller.signal.aborted) setError(reason.message);
    });
    return () => controller.abort();
  }, [id, attempt]);

  async function purchaseOne() {
    // A ref changes immediately, before React paints the disabled button.
    if (buying.current) return;
    buying.current = true;
    setBusy(true);
    setError("");
    try {
      const result = await buyBook(id);
      setReceipt(result);
      // The server owns the count; don't guess it by subtracting locally.
      setBook(current => current && { ...current, quantity: result.quantity });
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Purchase could not be confirmed.");
      // Someone else may have bought the last copy. Refresh with GET only.
      setAttempt(n => n + 1);
    } finally {
      buying.current = false;
      setBusy(false);
    }
  }

  return <main><Link className="back" href="/">← Book catalog</Link>
    {receipt ? <section className="receipt" role="status"><p className="eyebrow">Order #{receipt.orderId}</p>
      <h1>Purchase confirmed</h1><p>You bought one copy of <strong>{receipt.title}</strong>.</p>
      <button onClick={() => { setReceipt(undefined); setAttempt(n => n + 1); }}>Return to book</button>
    </section> : <>
      {error && <p role="alert">{error} <button onClick={() => { setError(""); setAttempt(n => n + 1); }}>Refresh details</button></p>}
      {book ? <article className="detail"><p className="eyebrow">Catalog / Item {id}</p><h1>{book.title}</h1>
        <dl><div><dt>Price</dt><dd>{book.price}</dd></div><div><dt>Copies available</dt><dd>{book.quantity}</dd></div></dl>
        <button aria-busy={busy} disabled={busy || !book.quantity} onClick={purchaseOne}>{busy ? "Placing order…" : book.quantity ? "Buy one copy" : "Sold out"}</button>
      </article> : !error && <p role="status">Loading book…</p>}
    </>}
  </main>;
}
