import type { NextConfig } from "next";

// The browser always calls /api on its own origin. With a Java service URL,
// beforeFiles forwards these requests BEFORE the local mock routes can match.
// An upstream failure stays visible; silently falling back could duplicate a sale.
const base = process.env.BOOKSTORE_API_URL?.replace(/\/+$/, "");
const nextConfig: NextConfig = {
  async rewrites() {
    if (!base) return [];
    const storefront = ["search", "info", "purchase"].map(operation => ({
      source: `/api/${operation}/:value`,
      destination: `${base}/${operation}/:value`,
    }));
    return { beforeFiles: [
      ...storefront,
      ...["search", "info"].map(operation => ({
        source: `/api/manage/${operation}/:value`,
        destination: `${base}/${operation}/:value`,
      })),
      ...["increment", "price"].map(operation => ({
        source: `/api/manage/books/:id/${operation}`,
        destination: `${base}/books/:id/${operation}`,
      })),
    ], afterFiles: [], fallback: [] };
  },
};

export default nextConfig;
