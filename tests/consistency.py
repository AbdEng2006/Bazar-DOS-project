"""Exercise the complete five-server stack without touching persistent Compose volumes."""
from lab_stack import Stack, docker, await_snapshot
from purchases import purchases, verify_orders


def verify_cache(stack):
    def read(path, expected):
        status, book, headers = stack.call("frontend", path)
        assert status == 200 and headers["X-Cache"] == expected, (path, status, headers["X-Cache"])
        print(path, expected, headers["X-Backend"], book)
        return book

    for op, method, body, price, qty in [
            ("price", "PUT", {"price": 17.25}, 17.25, 5),
            ("increment", "POST", {"quantity": 3}, 17.25, 8),
            ("decrement", "POST", None, 17.25, 7)]:
        # Direct primary writes also have to invalidate the frontend.
        status, result, headers = stack.call("catalog", "/books/5/" + op, method, body)
        assert status == 200, (status, result)
        assert int(headers["X-Invalidation-Us"]) > 0
        print(op, "invalidation microseconds", headers["X-Invalidation-Us"])
        book = read("/info/5", "MISS")
        assert book["price"] == price and book["quantity"] == qty
        assert read("/info/05", "HIT") == book
    status, purchase, _ = stack.call("frontend", "/purchase/5", "POST")
    assert status == 201, purchase
    assert read("/info/5", "MISS")["quantity"] == 6
    read("/info/5", "HIT")
    path = "/search/distributed%20systems"
    topics = read(path, "MISS")
    assert topics == read(path, "HIT")
    status, error, _ = stack.call("frontend", "/info/topic:distributed%20systems")
    assert status == 400 and "INVALID_BOOK_ID" in str(error), (status, error)
    assert read(path, "HIT") == topics
    print("PASS invalid book ID cannot hit a cached search")
    assert stack.call("frontend", "/internal/cache/5/begin", "POST")[0] == 403
    assert stack.call("catalog-2", "/books/5/decrement", "POST")[0] == 403
    for name in ("catalog", "catalog-2"):
        assert stack.call(name, "/info/5")[1]["quantity"] == 6
    print("PASS price, restock, debit, purchase, search and authorization")


def start(stack):
    stack.start("frontend")
    stack.ready("frontend")
    stack.pair("catalog")
    stack.pair("order")


if __name__ == "__main__":
    with Stack() as stack:
        start(stack)
        purchases(stack)
        verify_cache(stack)
        docker("stop", "-t", "1", stack.ids["catalog-2"])
        result = stack.call("frontend", "/books/5/increment", "POST", {"quantity": 1})
        assert result[0] == 503, result
        assert stack.call("catalog", "/info/5")[1]["quantity"] == 6
        print("PASS offline backup refuses new inventory change")
        interrupted = {"Idempotency-Key": "catalog-down"}
        assert stack.call("order", "/purchase/5", "POST", headers=interrupted)[0] == 503
        verify_orders(stack, 4)
        print("PASS unconfirmed purchase leaves no unmatched receipt")
        stack.restart_stopped("catalog-2")
        await_snapshot(stack)
        result = stack.call("frontend", "/books/5/increment", "POST", {"quantity": 1})
        assert result[0] == 200 and result[1]["quantity"] == 7, result
        assert stack.call("catalog-2", "/info/5")[1] == result[1]
        print("PASS catalog backup recovery and subsequent restock")

        docker("stop", "-t", "1", stack.ids["order-2"])
        key = interrupted
        result = stack.call("order", "/purchase/5", "POST", headers=key)
        assert result[0] == 503, result
        assert stack.call("catalog", "/info/5")[1]["quantity"] == 7
        stack.restart_stopped("order-2")
        for name in ("order", "order-2"):
            status, result, _ = stack.call(name, "/purchase/5", "POST", headers=key)
            assert status == 201 and result["quantity"] == 6, result
        verify_orders(stack, 5)
        print("PASS order backup recovery and single debit on retry")
