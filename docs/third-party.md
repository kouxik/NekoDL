# Third-party notices for NekoDL 0.1.24

The [Apache License 2.0](../LICENSE.md) covers original NekoDL code. Dependencies keep their own licenses. Distribute these notices and linked license texts with binary copies. This inventory describes the Android ARM builds, including the universal APK.

## Android

[Runtime dependency inventory](licenses/android.txt) · [Apache 2.0 text](../LICENSE.md)

AndroidX (including Compose, Room, Lifecycle and graphics), Kotlin, kotlinx.coroutines, kotlinx.serialization, JetBrains annotations, Guava listenablefuture and JSpecify use Apache 2.0. AndroidX includes work from the Android Open Source Project. Kotlin includes work from JetBrains and contributors. The Gradle wrapper is distributed under Apache 2.0.

## Rust

[Crate versions, license choices and notices](licenses/rust.txt)

The Android dependency graph includes compile-time macros. Identical texts are grouped by crate and filename. The inventory includes ring and its BoringSSL notices, Unicode data and webpki-roots trust data. Where a dependency offers Apache 2.0 or MIT, the Apache option is available. Other required terms still apply.

## Python and native runtime

[License and copyright texts](licenses/python.txt)

- Chaquopy 17.2.0 (MIT) packages CPython 3.11.17, its standard library and runtime helpers. See the [build recipe](https://github.com/chaquo/chaquopy/blob/17.2.0/target/python/build.sh) and [runtime sources](https://github.com/chaquo/chaquopy/tree/17.2.0/product/runtime/src/main/python).
- The runtime includes OpenSSL 3.5.9, libffi, bzip2, Expat, liblzma and SQLite. SQLite and the liblzma implementation used here are in the public domain. The notices include setuptools, its bundled helpers and pyelftools.
- [yt-dlp 2026.12.12](https://pypi.org/project/yt-dlp/2026.12.12/) uses the Unlicense. This app uses the Python wheel.
- **certifi 2026.11.20** is available under [MPL 2.0](https://www.mozilla.org/MPL/2.0/). Obtain the [corresponding source archive](https://files.pythonhosted.org/packages/51/33/4cd27639502f010084bcef7a2036391dd637439901341ce1a530f36f6e51/certifi-2026.11.20.tar.gz) from PyPI. SHA-256 is `af1cb240a8133f105aa52684a3a3258339d7f2fd0bd4e2812698ff5cf5588c4e`. Its CA bundle is distributed unchanged. MPL rights for these files remain in effect.

## Brand assets

Third-party service names, trademarks and logos, including Buy Me a Coffee, belong to their respective owners. The project license grants no trademark rights.
