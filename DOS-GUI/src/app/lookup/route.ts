import { NextRequest, NextResponse } from "next/server";

// The plain HTML lookup form submits a query string. Redirect to the same
// shareable detail page used by the catalog cards.
export function GET(request: NextRequest) {
  const id = request.nextUrl.searchParams.get("id") ?? "";
  return NextResponse.redirect(new URL(/^\d+$/.test(id) ? "/books/" + id : "/", request.url));
}

