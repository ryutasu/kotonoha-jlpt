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
    a = sub.add_parser("audio-synth", help="合成一個等級的單字或例句音檔（可續跑：已完成的段落會跳過）")
    a.add_argument("--pack", type=Path, required=True, help="對應的公開內容包")
    a.add_argument("--voicevox", type=Path, required=True)
    a.add_argument("--kind", choices=["words", "examples"], required=True)
    a.add_argument("--level", type=int, choices=range(1, 6), required=True)
    a.add_argument("--out", type=Path, required=True)
    a.add_argument("--limit", type=int, default=0, help="只做前 N 段（CI 試跑用；0＝全部）")
    m = sub.add_parser("audio-assemble", help="把合成好的音檔組成音檔包，並寫出報告")
    m.add_argument("--pack", type=Path, required=True, help="對應的公開內容包")
    m.add_argument("--kind", choices=["words", "examples"], required=True)
    m.add_argument("--clips", type=Path, required=True, help="內含 n5…n1 子資料夾（audio-synth 的輸出）")
    m.add_argument("--levels", type=int, nargs="+", default=[5, 4, 3, 2, 1])
    m.add_argument("--out", type=Path, required=True, help="輸出的 .kpack")
    m.add_argument("--version", required=True)
    m.add_argument("--build-id")
    m.add_argument("--voice-version", help="例 VOICEVOX CORE 0.17.1 / 0.vvm")
    r = sub.add_parser("audio-release", help="檢查音檔包沒有缺段，寫出 audio-manifest.json 與 Release 說明 notes.md")
    r.add_argument("--dist", type=Path, required=True, help="audio-assemble 的輸出資料夾")
    r.add_argument("--version", required=True)
    v = sub.add_parser("validate", help="依 docs/content-pack.md §5 驗證 .kpack")
    v.add_argument("files", nargs="+", type=Path)
    args = ap.parse_args()

    if args.cmd == "audio-sample":
        from . import audio
        print(audio.sample(args.pack, args.voicevox, args.out))
        return 0
    if args.cmd == "audio-synth":
        from . import audio
        items = audio.targets(args.pack, args.kind, args.level)
        stats = audio.synthesize(items[:args.limit or None], lambda: audio.Voicevox(args.voicevox), args.out)
        print(stats)
        return 0
    if args.cmd == "audio-assemble":
        from . import audio
        args.out.parent.mkdir(parents=True, exist_ok=True)
        report = audio.assemble(args.pack, args.kind, [(lv, args.clips / f"n{lv}") for lv in args.levels], args.out,
                                args.version, args.build_id, args.voice_version)
        args.out.with_suffix(".md").write_text(report, encoding="utf-8")
        print(report)
        return 0 if "驗證：通過" in report else 1

    if args.cmd == "audio-release":
        import json
        from . import audio
        manifest, notes = audio.release(args.dist, args.version)
        (args.dist / "audio-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=1), encoding="utf-8")
        (args.dist / "notes.md").write_text(notes, encoding="utf-8")
        print(notes)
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
