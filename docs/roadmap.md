# Development roadmap

| Phase | Deliverable and verification gate |
| --- | --- |
| 1 · Foundation | Kotlin/Compose app, native build, reproducible toolchain selection, CI and signed Universal, ARM64 and ARM32 preview APKs. Check JNI loading on a phone. |
| 2 · Direct transfers | Stream direct HTTPS media into pending MediaStore files. Verify integrity, cancellation, network failures, storage-full handling and playback on the target phone. |
| 3 · Queue and recovery | Persist jobs in SQLite or Room with privacy controls. Validate byte ranges and validators before resuming. Safely restart on changed sources. Add bounded retries, pause, multiple jobs, opt-in parallel ranges, concurrency limits, ETA and history. Test restarts and files over 4 GiB. |
| 4 · Android integration | Add user-initiated background execution, notifications, destination selection, share intents and opt-in clipboard actions. Complete theme choices including AMOLED. Test TalkBack, large text, battery restrictions and Android version differences. |
| 5 · Adaptive media | Add unencrypted HLS, then feasible DASH profiles, quality and format selection, and Media3-based remuxing or audio extraction. Verify segment order, integrity, duration and A/V sync. |
| 6 · Optional browser | Evaluate an isolated, optional WebView with explicit consent for detection. Review redirect, local-network and storage boundaries first. |
| 7 · Optimization | Measure controlled single and multi-connection workloads on low-end and mid-range phones. Track peak memory, CPU, energy, throughput, UI frame times and APK size. Compare with a simple Android baseline. Audit dependencies and failure cases. |
| 8 · Release readiness | Prepare notices, license decision, contributor and privacy documents, release signing, upgrade tests and a clean private release candidate. |

## Current progress

The app includes direct Rust transfers, conditional byte-range recovery, a Room queue, foreground downloads, sharing, optional clipboard detection and in-app playback. Public social extraction depends on stream availability and phone codecs.

See the [phone checklist](phone-checklist.md) for validation steps. General HLS, DASH, playlist downloads and browser integration remain planned.
