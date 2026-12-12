"""python -m kpack build [--out dist] [--kanjidic2 FILE] | python -m kpack validate FILE..."""
import argparse
import datetime
import subprocess
import sys
from pathlib import Path

from . import build, pack


def main() -> int:
    ap = argparse.ArgumentParser(prog="kpack")
    sub = ap.add_subparsers(dest="cmd", required=True)
    b = sub.add_parser("build", help="下載固定版本的來源並建置公開內容包")
    b.add_argument("--out", type=Path, default=Path("dist"))
    b.add_argument("--cache", type=Path, default=Path(".cache"))
    b.add_argument("--kanjidic2", type=Path, help="使用本機的 kanjidic2.xml(.gz)，不從 EDRDG 下載")
    b.add_argument("--pack-version", help="預設 YYYYMMDD-<git短sha>")
    v = sub.add_parser("validate", help="依 docs/content-pack.md §5 驗證 .kpack")
    v.add_argument("files", nargs="+", type=Path)
    args = ap.parse_args()

    if args.cmd == "validate":
        failed = False
        for f in args.files:
            errors = pack.validate(f)
            print(f"{f}: {'OK' if not errors else '失敗'}")
            for e in errors:
                print("  -", e)
            failed |= bool(errors)
        return 1 if failed else 0

    version = args.pack_version or "{}-{}".format(
        datetime.datetime.now(datetime.UTC).strftime("%Y%m%d"),
        subprocess.run(["git", "rev-parse", "--short=7", "HEAD"], capture_output=True, text=True).stdout.strip() or "local")
    manifest = build.build(build.fetch(args.cache, args.kanjidic2), args.out, version)
    print(f"{manifest['file']} {manifest['pack_version']} {manifest['size']:,} bytes {manifest['counts']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
