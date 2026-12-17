"""Disposable Docker network for end-to-end tests. No Compose volumes or host ports are reused."""
import json
import os
import secrets
import subprocess
import time
from http.client import HTTPConnection
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def docker(*args, env=None):
    return subprocess.check_output(["docker", *args], text=True, env=env).strip()


class Stack:
    def __init__(self, cache=True):
        self.network = "lab2-" + secrets.token_hex(6)
        self.token = secrets.token_hex(32)
        self.cache = cache
        self.ids = {}
        self.ports = {}

    def __enter__(self):
        docker("network", "create", self.network)
        return self

    def __exit__(self, *exc):
        if self.ids:
            docker("rm", "-f", *self.ids.values())
        docker("network", "rm", self.network)

    def start(self, name, **settings):
        kind = name.split("-")[0]
        port = {"frontend": 8090, "catalog": 8091, "order": 8092}[kind]
        jar = ROOT / f"DOS-backend/{kind}-service/target/{kind}-service-1.0-SNAPSHOT.jar"
        if not jar.is_file():
            raise FileNotFoundError(jar)
        config = dict(REPLICATION_TOKEN=self.token, CATALOG_URL="http://catalog:8091")
        if kind == "frontend":
            config.update(CATALOG_SECONDARY_URL="http://catalog-2:8091", ORDER_URL="http://order:8092",
                          ORDER_SECONDARY_URL="http://order-2:8092", CACHE_ENABLED=str(self.cache).lower())
        else:
            config[kind.upper() + "_DB_PATH"] = "/tmp/check.db"
            if kind == "catalog" and "frontend" in self.ids:
                config.update(FRONTEND_URL="http://frontend:8090", CACHE_ENABLED=str(self.cache).lower())
            backup = name.endswith("-2")
            peer = kind if backup else kind + "-2"
            config.update(REPLICA_ROLE="BACKUP" if backup else "PRIMARY", REPLICA_URL=f"http://{peer}:{port}")
        config.update(settings)
        cid = docker("run", "-d", "--network", self.network, "--network-alias", name,
                     "-p", f"127.0.0.1::{port}", "-v", f"{jar}:/tmp/service.jar:ro",
                     *(arg for key in config for arg in ("-e", key)), "bazar-" + kind,
                     "java", "-jar", "/tmp/service.jar", env={**os.environ, **config})
        self.ids[name] = cid
        self.ports[name] = int(docker("port", cid, f"{port}/tcp").rsplit(":", 1)[1])

    def ready(self, name):
        for _ in range(120):
            try:
                if self.call(name, "/health")[0] == 200:
                    return
            except OSError:
                pass
            time.sleep(0.25)
        raise RuntimeError(docker("logs", self.ids[name]))

    def restart_stopped(self, name):
        # Docker may reassign ephemeral host ports on a container restart.
        cid = self.ids[name]
        docker("start", cid)
        self.ports[name] = int(docker("port", cid).rsplit(":", 1)[1])
        self.ready(name)

    def call(self, name, path, method="GET", body=None, headers=None):
        conn = HTTPConnection("127.0.0.1", self.ports[name], timeout=30)
        try:
            conn.request(method, path, json.dumps(body) if body is not None else None,
                         {"Content-Type": "application/json", **(headers or {})})
            res = conn.getresponse()
            return res.status, json.loads(res.read()), res.headers
        finally:
            conn.close()

    def pair(self, kind, **settings):
        self.start(kind + "-2", **settings)
        self.start(kind, **settings)
        for name in (kind + "-2", kind):
            self.ready(name)


def await_snapshot(s):
    for _ in range(180):
        if s.call("catalog-2", "/health")[1]["ready"]:
            return
        time.sleep(.3)
    raise AssertionError("Backup never became ready. Inspect catalog synchronization logs.")


def catalog_checks(stack):
    call = stack.call
    for op, method, body in [("price", "PUT", {"price": 14.5}), ("increment", "POST", {"quantity": 3}),
                             ("decrement", "POST", None)]:
        status, result, _ = call("catalog", "/books/1/" + op, method, body)
        assert status == 200, (status, result)
        assert call("catalog-2", "/info/1")[1] == result
        print(op, result)
    headers = {"Idempotency-Key": "test-replayed-debit"}
    for _ in range(2):
        status, book, _ = call("catalog", "/books/1/decrement", "POST", headers=headers)
        assert status == 200 and book["quantity"] == 5, (status, book)
    assert call("catalog-2", "/info/1")[1] == book
    assert call("catalog", "/books/2/decrement", "POST", headers=headers)[0] == 409
    print("PASS synchronous catalog replication, debit replay and key conflict")


if __name__ == "__main__":
    with Stack() as stack:
        stack.pair("catalog")
        catalog_checks(stack)
