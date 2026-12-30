#!/usr/bin/env python3
"""Make a mods folder match the pack: download what is missing, remove what left the pack.

usage: sync.py MODS_DIR
Only files that this script put there are ever removed. Prism runs it before each start.
"""

import hashlib
import json
import sys
import tomllib
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

PACK = Path(__file__).resolve().parent
RECORD = ".geode-pack.json"


def fetch(mod, target):
    want = mod["download"]
    path = target / mod["filename"]
    if path.parent != target:
        raise ValueError(f"{mod['name']}: file name leaves the mods folder")
    digest = lambda data: hashlib.new(want["hash-format"], data).hexdigest()
    if path.is_file() and digest(path.read_bytes()) == want["hash"]:
        return False
    if not want["url"].startswith("https://"):
        raise ValueError(f"{mod['name']}: not an https address")
    data = urllib.request.urlopen(want["url"], timeout=60).read()
    if digest(data) != want["hash"]:
        raise ValueError(f"{mod['name']}: the download does not match its hash")
    part = path.with_suffix(".part")
    part.write_bytes(data)
    part.replace(path)
    return True


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    target = Path(sys.argv[1]).resolve()
    target.mkdir(parents=True, exist_ok=True)
    mods = [tomllib.loads(p.read_text()) for p in sorted((PACK / "mods").glob("*.pw.toml"))]
    record = target / RECORD
    before = set(json.loads(record.read_text())) if record.exists() else set()
    now = {m["filename"] for m in mods}
    # Written first, so a stopped download is still known as ours.
    record.write_text(json.dumps(sorted(before | now)))
    new = 0
    with ThreadPoolExecutor(6) as pool:
        for n, fresh in enumerate(pool.map(lambda m: fetch(m, target), mods), 1):
            if fresh:
                new += 1
                print(f"{n}/{len(mods)} {mods[n - 1]['name']}", flush=True)
    gone = before - now
    for name in gone:
        (target / name).unlink(missing_ok=True)
    record.write_text(json.dumps(sorted(now)))
    print(f"{len(mods)} mods in place, {new} downloaded, {len(gone)} removed")


if __name__ == "__main__":
    main()
