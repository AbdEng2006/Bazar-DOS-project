"""Run after packaging the Catalog JAR. Uses temporary containers and no project volumes."""

import json
import os
import sqlite3
from tempfile import TemporaryDirectory
from contextlib import contextmanager
from http.client import HTTPConnection
from pathlib import Path
from secrets import token_hex
from subprocess import check_output
from time import monotonic, sleep

JAR = (Path(__file__).resolve().parents[1] /
       "DOS-backend/catalog-service/target/catalog-service-1.0-SNAPSHOT.jar")
TOKEN = token_hex(32)
ROUTE = "/internal/replicate/books/"


def docker(*args, token=TOKEN):
    return check_output(["docker", *args], text=True,
                        env={**os.environ, "REPLICATION_TOKEN": token}).strip()


def call(port, method, path, body=None, token=TOKEN):
    conn = HTTPConnection("127.0.0.1", port, timeout=5)
    headers = {"Content-Type": "application/json"}
    if token is not None:
        headers["X-Replication-Token"] = token
    try:
        if isinstance(body, dict):
            body = json.dumps(body)
        conn.request(method, path, body, headers)
        response = conn.getresponse()
        return response.status, json.loads(response.read())
    finally:
        conn.close()


@contextmanager
def catalog(role, token=TOKEN):
    if not JAR.is_file():
        raise FileNotFoundError(JAR)
    container = docker("run", "--rm", "-d", "-p", "127.0.0.1::8091",
                       "-v", f"{JAR}:/tmp/catalog.jar:ro",
                       "-e", "CATALOG_DB_PATH=/tmp/check.db", "-e", f"REPLICA_ROLE={role}",
                       "-e", "REPLICA_URL=http://peer:8091", "-e", "REPLICATION_TOKEN",
                       "bazar-catalog", "java", "-jar", "/tmp/catalog.jar", token=token)
    try:
        port = int(docker("port", container, "8091/tcp").rsplit(":", 1)[1])
        deadline = monotonic() + 30
        while monotonic() < deadline:
            try:
                if call(port, "GET", "/health")[1]["role"] == role:
                    break
            except OSError:
                pass
            sleep(0.25)
        else:
            raise TimeoutError(f"{role} failed to start")
        if role == "BACKUP":
            assert call(port, "GET", "/info/1")[0] == 503
            if token:
                with TemporaryDirectory() as tmp:
                    path = Path(tmp) / "seed.db"
                    docker("cp", container + ":/tmp/check.db", str(path))
                    db = sqlite3.connect(path)
                    db.row_factory = sqlite3.Row
                    books = [dict(row) for row in db.execute("SELECT * FROM books")]
                    db.close()
                status, result = call(port, "PUT", "/internal/replicate/bootstrap", {"books": books, "receipts": []})
                assert status == 200, result
        yield port
    finally:
        docker("stop", "-t", "2", container)


def expect(port, http, code, data, book=1, token=TOKEN):
    status, body = call(port, "PUT", ROUTE + str(book), data, token)
    assert (status, body.get("status", body.get("code"))) == (http, code), (status, body)
    if http == 200:
        assert body["version"] == data["version"] and body["id"] == book


def check_read_only(port):
    status, original = call(port, "GET", "/info/1", token=None)
    assert status == 200 and original["quantity"] > 0
    status, books = call(port, "GET", "/search/distributed%20systems", token=None)
    assert status == 200 and any(book["id"] == 1 for book in books)
    # The replication credential must never unlock a regular write route.
    for token in (None, TOKEN):
        for method, operation, body in (
            ("POST", "decrement", None),
            ("POST", "increment", {"quantity": 2}),
            ("PUT", "price", {"price": 15}),
        ):
            status, reply = call(port, method, "/books/1/" + operation, body, token)
            assert (status, reply.get("code")) == (403, "BACKUP_READ_ONLY"), (operation, status, reply)
            assert call(port, "GET", "/info/1", token=None) == (200, original)
    print("PASS backup reads work and all direct writes are blocked without changing the book")


if __name__ == "__main__":
    snapshot = dict(price=29.5, quantity=0, version=3)
    with catalog("BACKUP") as port:
        check_read_only(port)
        expect(port, 403, "FORBIDDEN", snapshot, token=None)
        expect(port, 403, "FORBIDDEN", snapshot, token="wrong")
        expect(port, 400, "INVALID_BOOK_ID", snapshot, book=0)
        expect(port, 404, "BOOK_NOT_FOUND", snapshot, book=999)
        expect(port, 200, "APPLIED", snapshot)
        expect(port, 200, "DUPLICATE", snapshot)
        expect(port, 409, "STALE", dict(snapshot, version=2, quantity=10))
        expect(port, 409, "CONFLICT", dict(snapshot, price=30))
        for data in ["{", {}, dict(snapshot, quantity=-1), dict(snapshot, price=-1),
                     dict(snapshot, version=0), dict(snapshot, quantity=1.5),
                     dict(snapshot, version=2**63), dict(snapshot, price="29.5")]:
            expect(port, 400, "INVALID_SNAPSHOT", data)
        status, book = call(port, "GET", "/info/1")
        assert status == 200 and book["price"] == 29.5 and book["quantity"] == 0
        print("PASS backup validation, authentication, version checks and readback")
    with catalog("BACKUP", token="") as port:
        assert call(port, "POST", "/books/1/decrement")[0] == 403
        expect(port, 503, "REPLICATION_DISABLED", snapshot)
        print("PASS missing server token")
    for role in ("PRIMARY", "STANDALONE"):
        with catalog(role) as port:
            expect(port, 403, "NOT_BACKUP", snapshot)
            if role == "PRIMARY":
                assert call(port, "POST", "/books/1/decrement")[0] == 503
                print("PASS primary refuses writes without its backup")
                continue
            assert call(port, "PUT", "/books/1/price", {"price": 15})[0] == 200
            assert call(port, "POST", "/books/1/increment", {"quantity": 2})[0] == 200
            assert call(port, "POST", "/books/1/decrement")[0] == 200
            print("PASS", role, "rejects replication and accepts regular updates")
