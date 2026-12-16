"""Run against the Compose stack with CACHE_ENABLED=false with no other clients sending reads."""

from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection


def request(path, method="GET", expected=200):
    conn = HTTPConnection("127.0.0.1", 8090, timeout=15)
    try:
        conn.request(method, path)
        response = conn.getresponse()
        backend = response.getheader("X-Backend")
        assert response.status == expected, (path, response.status, response.read())
        return backend
    finally:
        conn.close()


if __name__ == "__main__":
    replicas = {"catalog:8091", "catalog-2:8091"}
    reads = [request("/info/5")]
    # Invalid IDs exercise write routing without changing inventory or orders.
    assert {request("/purchase/0", "POST", 400) for _ in range(2)} == {"order:8092", "order-2:8092"}
    assert request("/books/0/increment", "POST", 400) == "catalog:8091"
    assert request("/books/0/price", "PUT", 400) == "catalog:8091"
    reads.append(request("/info/5"))
    reads.extend(request("/search/distributed%20systems") for _ in range(2))
    assert set(reads) == replicas and reads[:2] == reads[2:], reads
    print("Order rotation and primary-only inventory writes OK. Sequential reads:", reads)

    with ThreadPoolExecutor(max_workers=8) as pool:
        counts = Counter(pool.map(request, ["/info/5"] * 40))
    assert counts == {host: 20 for host in replicas}, counts
    print("Concurrent reads:", counts)
