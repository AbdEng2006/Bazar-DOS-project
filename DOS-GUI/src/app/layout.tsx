import { cookies } from "next/headers";
import { ThemeToggle } from "@/components/theme-toggle";
import type { Metadata } from "next";
import Link from "next/link";
import "./globals.css";

export const metadata: Metadata = {
  title: "Bazar.com | Book catalog",
  description: "Browse and shop the Bazar.com bookstore.",
};

// The root layout wraps every page, so navigation keeps the same masthead.
export default async function RootLayout({ children }: LayoutProps<"/">) {
  const saved = (await cookies()).get("bazar-theme")?.value;
  return <html lang="en" data-theme={saved === "dark" || saved === "light" ? saved : undefined}><body>
    <header><Link className="brand" href="/">Bazar<span>.com</span></Link><span className="mast">The bookstore</span><Link className="management-link" href="/manage">Manage catalog</Link><ThemeToggle /></header>
    {children}
  </body></html>;
}
