"""Regression tests for a modified Lab 1 database and replacement of a running backup."""
import sqlite3
import time
from pathlib import Path
from tempfile import TemporaryDirectory
from lab_stack import Stack, docker


def await_snapshot(s):
    for _ in range(100):
        if s.call("catalog-2", "/health")[1]["ready"]:
            return
        time.sleep(.3)
    raise AssertionError("Backup never became ready")


def check():
    with Stack() as s, TemporaryDirectory() as tmp:
        s.start("frontend")
        s.ready("frontend")
        s.pair("catalog")
        await_snapshot(s)
        # Build a four-book schema without version tracking, as in Lab 1.
        legacy = Path(tmp) / "legacy.db"
        source = Path(tmp) / "source.db"
        docker("stop", "-t", "1", s.ids["catalog"])
        docker("cp", s.ids["catalog"] + ":/tmp/check.db", str(source))
        db = sqlite3.connect(legacy)
        db.execute("ATTACH DATABASE ? AS old", (str(source),))
        db.execute("CREATE TABLE books(id INTEGER PRIMARY KEY,title TEXT,topic TEXT,price REAL,quantity INTEGER)")
        db.execute("INSERT INTO books SELECT id,title,topic,price,quantity FROM old.books WHERE id <= 4")
        db.execute("UPDATE books SET quantity=0,price=9.5 WHERE id=4")
        db.commit()
        db.close()
        docker("cp", str(legacy), s.ids["catalog"] + ":/tmp/check.db")
        docker("rm", "-f", s.ids["catalog-2"])
        s.start("catalog-2")
        s.ready("catalog-2")
        assert not s.call("catalog-2", "/health")[1]["ready"]
        assert s.call("catalog-2", "/info/4")[0] == 503
        assert s.call("catalog-2", "/search/distributed%20systems")[0] == 503
        print("PASS backup with no snapshot blocks search and info")
        s.restart_stopped("catalog")
        await_snapshot(s)
        for name in ("catalog", "catalog-2"):
            book = s.call(name, "/info/4")[1]
            assert book["quantity"] == 0 and book["price"] == 9.5, book
        assert s.call("catalog", "/books/2/increment", "POST", {"quantity": 1})[0] == 200
        print("PASS migrated four-book primary wins over version-one seeds and book 2 stays writable")
        # Force another replacement while the primary stays up. No write may be needed to trigger repair.
        assert s.call("catalog", "/books/1/decrement", "POST",
                      headers={"Idempotency-Key": "recover-1"})[0] == 200
        docker("rm", "-f", s.ids["catalog-2"])
        s.start("catalog-2")
        s.ready("catalog-2")
        for book_id in (3, 4, 4):
            result = s.call("frontend", "/info/" + str(book_id))
            assert result[0] == 200, result
            if book_id == 4:
                assert result[1]["quantity"] == 0, result
        await_snapshot(s)
        for i in range(1, 8):
            assert s.call("catalog", f"/info/{i}")[:2] == s.call("catalog-2", f"/info/{i}")[:2]
        assert s.call("frontend", "/info/4")[1]["quantity"] == 0
        print("PASS replacement backup caught up without a write and no seed stock was served")


if __name__ == "__main__":
    check()
