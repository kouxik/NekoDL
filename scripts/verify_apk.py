"""Check each standalone APK has its own Rust, Python and extractor components."""
from pathlib import Path
import sys
from zipfile import ZipFile
import io

variant = sys.argv[1]
expected = {"arm32": {"armeabi-v7a"}, "arm64": {"arm64-v8a"},
            "universal": {"arm64-v8a", "armeabi-v7a"}}[variant]
with ZipFile(Path(f"NekoDL-{variant}.apk")) as apk:
    assert apk.testzip() is None
    files = set(apk.namelist())
    # Optimizers cannot see the Rust-side method lookups.
    dex = [apk.read(name) for name in files if name.endswith(".dex") and name.startswith("classes")]
    for symbol in (b"Ldev/nekodl/NativeEngine;", b"Ldev/nekodl/TransferSink;",
                   b"checkpoint", b"prepare", b"open", b"progress"):
        assert any(symbol + b"\0" in code for code in dex), symbol
    actual = {n.split("/")[1] for n in files if n.startswith("lib/") and n.endswith(".so")}
    assert actual == expected, (actual, expected)
    for abi in expected:
        for lib in ("libnekodl.so", "libpython3.11.so", "libchaquopy_java.so"):
            data = apk.read(f"lib/{abi}/{lib}")
            assert data[:4] == b"\x7fELF"
            assert int.from_bytes(data[18:20], "little") == (183 if abi == "arm64-v8a" else 40)
        assert any(f"bootstrap-native/{abi}/" in n for n in files)
    for bundle, module in [("app", "social"), ("requirements-common", "yt_dlp/extractor/tiktok"), ("requirements-common", "yt_dlp/extractor/instagram"),
                           ("requirements-common", "yt_dlp/extractor/youtube/_video")]:
        with ZipFile(io.BytesIO(apk.read("assets/chaquopy/" + bundle + ".imy"))) as wheel:
            assert module + ".pyc" in wheel.namelist() or module + ".py" in wheel.namelist()
    print(f"{variant} verified for {sorted(actual)}")
