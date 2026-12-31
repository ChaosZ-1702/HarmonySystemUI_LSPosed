"""Restore a verified firmware reference tree, without ADB or third-party packages."""
import argparse
import csv
import hashlib
import shutil
import tarfile
import tempfile
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TAG = "snapshot-20261231"
URL = f"https://github.com/ChaosZ-1702/HarmonySystemUI_LSPosed/releases/download/{TAG}/"


def digest(path):
    sha = hashlib.sha256()
    with path.open("rb") as src:
        for chunk in iter(lambda: src.read(1024 * 1024), b""):
            sha.update(chunk)
    return sha.hexdigest()


def check(path, row, crc=False):
    if not path.is_file() or path.stat().st_size != int(row["bytes"]) or digest(path) != row["sha256"]:
        raise ValueError(f"Missing or changed file: {path}")
    if crc and path.suffix in (".hap", ".hsp", ".apk", ".jar"):
        with zipfile.ZipFile(path) as z:
            bad = z.testzip()
            if bad is not None:
                raise ValueError(f"Bad CRC: {path}!/{bad}")


def restore(side, rows, args, sums):
    folder = ROOT / "firmware" / side
    if folder.is_symlink() or folder.parent.is_symlink():
        raise ValueError(f"Unexpected symlink: {folder}")
    if args.verify or folder.exists():
        for name, row in rows.items():
            check(ROOT / name, row, args.crc)
        print(f"{side}: {len(rows)} verified")
        return
    folder.parent.mkdir(exist_ok=True)
    name = f"{side}-20261231.tar.gz"
    with tempfile.TemporaryDirectory(dir=folder.parent) as tmp:
        staging = Path(tmp)
        if args.archives:
            archive = args.archives / name
        else:
            print(f"Downloading {name} ...", flush=True)
            archive = staging / name
            with urllib.request.urlopen(URL + name, timeout=120) as src, archive.open("xb") as dst:
                shutil.copyfileobj(src, dst, length=1024 * 1024)
        if digest(archive) != sums[name]:
            raise ValueError(f"Archive SHA-256 mismatch: {archive}")
        seen = set()
        with tarfile.open(archive, "r|gz") as tar:
            for item in tar:
                row = rows.get(item.name)
                if (not item.isfile() or row is None or item.name in seen
                        or item.size != int(row["bytes"])):
                    raise ValueError(f"Unexpected entry: {item.name}")
                dest = staging / item.name
                if not dest.resolve().is_relative_to(staging / "firmware" / side):
                    raise ValueError(f"Unsafe path: {item.name}")
                dest.parent.mkdir(parents=True, exist_ok=True)
                with tar.extractfile(item) as src, dest.open("xb") as out:
                    shutil.copyfileobj(src, out, length=1024 * 1024)
                check(dest, row, args.crc)
                seen.add(item.name)
        if seen != set(rows):
            raise ValueError(f"Missing entries in {name}")
        (staging / "firmware" / side).rename(folder)
    print(f"{side}: {len(seen)} restored and verified")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--side", choices=["ohos", "honor", "both"], default="both")
    parser.add_argument("--archives", type=Path, help="Read downloaded archives from this folder")
    parser.add_argument("--verify", action="store_true", help="Verify locally without downloading")
    parser.add_argument("--crc", action="store_true", help="Also test all APK/JAR/HAP/HSP members")
    args = parser.parse_args()
    sums = {}
    for line in (ROOT / "snapshot/ARCHIVES.sha256").read_text().splitlines():
        value, name = line.split("  ", 1)
        sums[name] = value
    with (ROOT / "snapshot/inventory.tsv").open(encoding="utf-8", newline="") as f:
        records = list(csv.DictReader(f, delimiter="\t"))
    for side in ("ohos", "honor"):
        if args.side in (side, "both"):
            rows = {r["workspace_path"]: r for r in records if r["source"] == side}
            restore(side, rows, args, sums)


if __name__ == "__main__":
    main()
