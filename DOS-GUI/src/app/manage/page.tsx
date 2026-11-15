import type { Metadata } from "next";
import Link from "next/link";
import { CatalogManagement } from "@/components/catalog-management";

export const metadata: Metadata = { title: "Manage catalog | Bazar.com" };

export default function ManagementPage() {
  return <main>
    <Link className="back" href="/">← Book catalog</Link>
    <section className="shelf-hero">
      <h1>Manage catalog</h1>
      <p className="intro">Restock books and update their prices in the live catalog.</p>
    </section>
    <p className="management-note">Management actions are open to anyone who can reach this lab prototype.</p>
    <CatalogManagement />
  </main>;
}
