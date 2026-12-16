"""Generate a local Compose credential without printing it or replacing an existing value."""
from pathlib import Path
import secrets

env = Path(__file__).resolve().with_name(".env")
name = "CATALOG_REPLICATION_TOKEN"
lines = env.read_text(encoding="utf-8-sig").splitlines() if env.exists() else []
for line in lines:
    key, _, value = line.partition("=")
    if key.strip() == name:
        if not value.strip().strip(chr(34) + chr(39)):
            raise SystemExit("Set the blank CATALOG_REPLICATION_TOKEN in .env before starting Compose.")
        print("Keeping the existing replication token.")
        break
else:
    with env.open("a", encoding="utf-8") as out:
        if lines:
            print(file=out)
        print(name + "=" + secrets.token_hex(32), file=out)
    print("Generated a local replication token in .env.")
