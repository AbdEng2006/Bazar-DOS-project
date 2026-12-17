"""Run two counterbalanced pairs of isolated trials and export client timings in ms."""
import csv
from statistics import mean, median
from time import perf_counter_ns
from consistency import start
from lab_stack import ROOT, Stack


def trial(run, enabled):
    samples = []
    with Stack(cache=enabled) as s:
        start(s)

        def measure(label, path, method="GET", data=None, cache=None):
            before = perf_counter_ns()
            code, obj, headers = s.call("frontend", path, method, data)
            ms = (perf_counter_ns() - before) / 1e6
            assert code == (201 if label == "purchase" else 200), (path, code, obj)
            if cache:
                assert headers["X-Cache"] == (cache if enabled else "DISABLED"), (label, headers.items())
            if i >= 0:
                samples.append([run, int(enabled), i, label, round(ms, 4), headers["X-Backend"]])
            if label in ("purchase", "price_update"):
                phases = [int(x) for x in headers["X-Cache-Callbacks-Us"].split(",")]
                assert len(phases) == 3 and all(x > 0 if enabled else x == 0 for x in phases), phases
                if label == "price_update":
                    assert phases[0] == int(headers["X-Invalidation-Us"])
                if enabled and i >= 0:
                    for phase, micros in zip(("begin", "evict", "end", "total"), phases + [sum(phases)]):
                        samples.append([run, 1, i, label + "_" + phase, micros / 1000, "catalog-to-frontend"])
            return obj, headers

        status, _, _ = s.call("frontend", "/books/2/increment", "POST", {"quantity": 50})
        assert status == 200
        for i in range(-5, 20):
            measure("search", "/search/distributed%20systems", cache="HIT" if i > -5 else "MISS")
            measure("info", "/info/2", cache="HIT" if i > -5 else "MISS")
            receipt, _ = measure("purchase", "/purchase/2", "POST")
            book, _ = measure("after_buy", "/info/2", cache="MISS")
            assert receipt["quantity"] == book["quantity"]
            price = 30 + i
            measure("price_update", "/books/2/price", "PUT", {"price": price})
            book, _ = measure("after_price", "/info/2", cache="MISS")
            assert book["price"] == price
        assert s.call("catalog", "/info/2")[1] == s.call("catalog-2", "/info/2")[1] == book
    return samples


if __name__ == "__main__":
    rows = []
    out = ROOT / "docs" / "lab2"
    out.mkdir(parents=True, exist_ok=True)
    for run, enabled in enumerate([False, True, True, False], 1):
        rows.extend(trial(run, enabled))
        print("Completed run", run, "cache", enabled)
    assert len(rows) == 800
    with (out / "timings.csv").open("w", newline="") as file:
        writer = csv.writer(file, lineterminator=chr(10))
        writer.writerow(["run", "cache", "iteration", "operation", "ms", "backend"])
        writer.writerows(rows)
    for op in sorted({row[3] for row in rows}):
        for enabled in (0, 1):
            values = [r[4] for r in rows if r[1] == enabled and r[3] == op]
            if values:
                print(op, enabled, len(values), "mean", round(mean(values), 3), "median", round(median(values), 3))
