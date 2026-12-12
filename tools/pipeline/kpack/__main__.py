"""python -m kpack build [--out dist] [--kanjidic2 FILE] | python -m kpack validate FILE..."""
import argparse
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
    b.add_argument("--pack-version", help="預設為 sources.toml 的 [pack].version")
    b.add_argument("--build-id", help="建置識別（CI 用日期＋git sha），寫入 pack_meta.build")
    s = sub.add_parser("audio-sample", help="用 VOICEVOX 產生 50 段試聽樣本（需要 voicevox_core 與 ffmpeg）")
    s.add_argument("--pack", type=Path, required=True)
    s.add_argument("--voicevox", type=Path, required=True, help="VOICEVOX CORE downloader 的輸出資料夾")
    s.add_argument("--out", type=Path, default=Path("samples"))
    v = sub.add_parser("validate", help="依 docs/content-pack.md §5 驗證 .kpack")
    v.add_argument("files", nargs="+", type=Path)
    args = ap.parse_args()

    if args.cmd == "audio-sample":
        from . import audio
        print(audio.sample(args.pack, args.voicevox, args.out))
        return 0

    if args.cmd == "validate":
        failed = False
        for f in args.files:
            errors = pack.validate(f)
            print(f"{f}: {'OK' if not errors else '失敗'}")
            for e in errors:
                print("  -", e)
            failed |= bool(errors)
        return 1 if failed else 0

    version = args.pack_version or build.configured_version()
    manifest = build.build(build.fetch(args.cache, args.kanjidic2), args.out, version, args.build_id)
    changelog = (Path(__file__).parent.parent / "CHANGELOG.md").read_text(encoding="utf-8")
    (args.out / "notes.md").write_text(build.release_notes(manifest, changelog), encoding="utf-8")
    print(f"{manifest['file']} {manifest['pack_version']} {manifest['size']:,} bytes {manifest['counts']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
