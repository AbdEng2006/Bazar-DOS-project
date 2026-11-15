// Backend-mode rewrites run before this handler. Without a backend, management
// has no mock inventory to read or change.
function backendRequired() {
  return Response.json({
    code: "BACKEND_REQUIRED",
    message: "Connect the Java backend to manage the catalog.",
  }, { status: 503 });
}

export { backendRequired as GET, backendRequired as POST, backendRequired as PUT };
