import type { NextConfig } from "next";

// The browser always calls /api on its own origin. With a Java service URL,
// beforeFiles forwards these requests BEFORE the local mock routes can match.
// An upstream failure stays visible; silently falling back could duplicate a sale.
const base = process.env.BOOKSTORE_API_URL?.replace(/\/+$/, "");
const nextConfig: NextConfig = {
  async rewrites() {
    return { beforeFiles: base ? ["search", "info", "purchase"].map(operation => ({
      source: `/api/${operation}/:value`,
      destination: `${base}/${operation}/:value`,
    })) : [], afterFiles: [], fallback: [] };
  },
};

export default nextConfig;
