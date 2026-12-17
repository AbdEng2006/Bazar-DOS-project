"""Verify purchases through both entry points and compare the actual SQLite rows."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory
import sqlite3
from lab_stack import Stack, docker


def verify_orders(stack, expected):
    tables = []
    with TemporaryDirectory() as tmp:
        for name in ("order", "order-2"):
            target = Path(tmp) / (name + ".db")
            docker("cp", stack.ids[name] + ":/tmp/check.db", str(target))
            with sqlite3.connect(target) as db:
                rows = db.execute("SELECT * FROM orders ORDER BY order_id").fetchall()
                assert len(rows) == expected, rows
                tables.append((rows, db.execute("SELECT * FROM receipts ORDER BY request_id").fetchall()))
            db.close()
    assert tables[0] == tables[1]
    print("PASS both databases match including IDs, timestamps and receipts:", expected, "orders")


def purchases(stack):
    call = stack.call
    headers = {"Idempotency-Key": "retry-123"}
    first = call("frontend", "/purchase/1", "POST", headers=headers)
    retry = call("frontend", "/purchase/1", "POST", headers=headers)
    assert first[:2] == retry[:2] and first[0] == 201, (first, retry)
    assert first[2]["X-Backend"] != retry[2]["X-Backend"]
    assert call("frontend", "/purchase/2", "POST", headers=headers)[0] == 409
    print("PASS same key via both order servers:", first[1])
    assert call("frontend", "/purchase/4", "POST")[0] == 201
    with ThreadPoolExecutor(max_workers=8) as pool:
        codes = list(pool.map(lambda _: call("frontend", "/purchase/4", "POST")[0], range(8)))
    assert sorted(codes) == [201] + [409] * 7, codes
    print("PASS last copy race:", sorted(codes))
    for service in ("catalog", "catalog-2"):
        assert call(service, "/info/4")[1]["quantity"] == 0
        assert call(service, "/info/1")[1]["quantity"] == 3
    verify_orders(stack, 3)


if __name__ == "__main__":
    with Stack() as stack:
        stack.start("frontend")
        stack.pair("catalog")
        stack.pair("order")
        stack.ready("frontend")
        purchases(stack)
