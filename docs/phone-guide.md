# NekoDL on your phone

[Project overview](../README.md) · [Phone checklist](phone-checklist.md) · [Signing and updates](signing.md)

**Current target** — 32-bit and 64-bit ARM phones running Android 10 or newer. Use media you have permission to save. This build recognizes common MP4, WebM, M4A and MP3 signatures. It can also combine compatible VP9 and Opus tracks as WebM. It does not sign in, handle protected content or download playlists.

## Install from your phone

Use [GitHub Releases](https://github.com/kouxik/NekoDL/releases) for official APKs when available. The steps below install a separate preview app.

**Build 23 is the first NekoDL package with the permanent signing certificate.** If your phone has build 21 or earlier, back up important files and links before uninstalling the older version. NekoDL Preview uses its own app ID and data. It installs alongside the earlier NekoDL app. Each temporary build may have a different certificate. Keep important files and history before removing any installation.

Choose one APK per phone. Universal includes both ARM targets. Installation does not require the other two files.

| Artifact | Use it for |
| --- | --- |
| NekoDL-Preview-arm64 | Most modern phones, including phones already running an ARM64 NekoDL build |
| NekoDL-Preview-arm32 | Phones running 32-bit Android with ARMv7 support |
| NekoDL-Preview-universal | Either ARM architecture when you are unsure |

1. Sign in to GitHub in your phone browser. Open [Android preview runs](https://github.com/kouxik/NekoDL/actions/workflows/android.yml) and choose a successful run on `main`. If needed, use your browser’s **Desktop site** option on the phone.
2. Under **Artifacts**, download the chosen package with the build number. Extract the ZIP in Files and tap the APK inside. GitHub keeps the preview artifact for 14 days.
3. Android may prompt you to allow installs from that Files app. Enable it only for this install, then turn it off. Keep Play Protect enabled.
4. Open Home, paste one HTTPS link per line, review the preview, select an output and tap **Download**. On Android 13 or newer, allow notifications if you want to follow transfers outside the app. Denying permission keeps progress available in Downloads.
5. By default look in **Movies → NekoDL** for video and **Music → NekoDL** for audio. Settings can switch to Downloads, change the subfolder and choose a filename template. No broad storage permission is needed.

To rebuild on your phone, choose [Run workflow](https://github.com/kouxik/NekoDL/actions/workflows/android.yml), select `main`, then confirm. No compiler or desktop computer is needed. A push to main that changes code also starts a build.

### Download from a social app

1. On a public Instagram post or Reel, TikTok video, YouTube video or Short, choose **Share → More → NekoDL**. Alternatively choose **Copy link** and paste it into NekoDL.
2. Check the preview, then tap **Download**. Sharing alone starts a network lookup. It does not automatically save the media. The first lookup may take a few seconds while the on-device extractor starts.
3. A combined file needs one transfer. For compatible separate video and audio tracks, the app downloads each and combines them, preserving the encoded tracks. On Wi-Fi one job at a time can fetch both tracks in parallel. Allow space for both the temporary files and the final output. A cancellation during lookup can take until the current network request finishes.

Instagram accepts public photo posts, videos and Reels. A carousel link previews up to 20 items in post order. By default all available items are checked. Tap **Deselect all**, then tap the numbered photos or video rows you want. Check the count on the Download button. A link with `?img_index=2` opens the album with only the second slide selected. Each selected slide gets its own queue and history entry. To choose individual slides, wait for an online preview. Queuing an unpreviewed album offline saves the whole post when connectivity returns. Photos use the largest available image, even when the default format is audio. Find them in **Pictures → NekoDL** or the configured Downloads subfolder. Tap **Downloads → Photos** to view saved images.

For TikTok, share a public `@name/video/…` link, `vm.tiktok.com`, `vt.tiktok.com` or a `www.tiktok.com/t/…` short link. If the short link fails, open the public video in the browser and copy its full address. TikTok may restrict access on some networks. Profiles, private videos and TikTok slideshows are outside the supported video flow.

YouTube accepts `/watch?v=`, `/shorts/` and `youtu.be` links. This is experimental. A link can play in the original app yet have no accessible public MP4. Login prompts, live streams, private posts, signed-in sessions, JavaScript-dependent formats and HLS-only streams can prevent a download. You can share another link while the queue runs.

### Choose 2K, 4K and artwork

- Check **Source max** above the quality controls. This is the highest resolution reported for a public stream, including formats that NekoDL cannot save. Tap the current selection in **Format & quality** to compare outputs, codecs and transfer sizes. Read the selected row for the actual resolution and frame rate. A list of frame rates across the video does not guarantee every rate at every resolution. 29.97 and 59.94 count as 30 and 60 fps. Missing data stays unknown.
- **2K** means 1440p (QHD) and **4K** means 2160p (UHD). A disabled option means NekoDL did not find a compatible stream at that exact tier for every link. Choose Best or another available quality. Direct files keep their resolution, including 4K. Direct frame rate estimates are averages from the frame count and duration. This app does not upscale, convert SDR to HDR or generate frames.
- **Save HD thumbnail** writes to Pictures in your chosen subfolder. For social links it tries the largest listed artwork first and keeps the compressed image bytes. Availability depends on the source. Direct videos use the opening frame at up to 2560 pixels on the longer side. Artwork export needs network access even when a small preview is cached.

### When sound plays but video stays black

If Gallery also shows no picture, open the original public link, tap the selected quality under **Video**, and choose **Compatible · H.264** if available. This favors an SDR AVC stream up to 1080p and prioritizes 30 fps or lower. If the source offers no AVC, try a lower quality or a different player. Check the new copy before deleting any old one. An upgrade cannot repair a previously saved file.

For public social links, Best may choose a smaller video when the highest resolution would require software decoding. Explicit 2K and 4K choices stay at the requested tier. The phone reports codec capabilities, which are not a guarantee of playback.

### Manage files and privacy

- Swipe horizontally to switch between Home, Downloads and Settings, or tap the floating tabs. Tap the startup animation to skip it.

- Haptic feedback is off by default. Enable **Settings → Interaction → Haptic feedback** for vibration on key actions. Enabling it sends a short sample. Tap **Test vibration** to repeat it. If the phone stays silent, check Android’s touch vibration settings and vibration intensity. Keyboard vibrations are controlled by your keyboard.
- Select a theme in **Settings → Appearance** and relaunch. On Android 12 and newer, NekoDL saves the app’s light or dark mode and splash palette for subsequent launches. Android 10 and 11 skip the system preview to avoid showing a conflicting background. Dynamic colors may change the exact shade inside the app.

- Quality selections are remembered. 480p through 1080p are upper limits. When the source exposes sizes, preview shows transfer bytes, which may differ from the final export. Unknown fields stay unavailable.
- Up to 50 distinct links per batch (50 items after online preview) and one to three simultaneous download jobs are supported. The default is two. Enable Wi-Fi only to defer work off Wi-Fi. Pause and resume use validated range responses when available. Files without stable validators can restart from zero.
- On Downloads, tap a file to play it or hold for sharing, folder access, copying the original URL and deletion. Some file managers do not support folder intents. Clear history removes completed records without removing the media. Files saved before the history feature are not imported.
- The local database includes original links, which may contain sensitive query parameters. Pasting or sharing a supported link contacts the destination to inspect it. Clipboard detection is off by default. Once enabled, a focused Home screen can offer a shortcut. No lookup is triggered by reading the clipboard alone.
- A force-stop can interrupt active tasks. Reopen NekoDL and resume paused jobs. Android’s time limits for background data-sync services also apply. See the update warning below before switching builds.

### Support, developer and updates

- **Home → Support** opens [kouxik on Buy Me a Coffee](https://buymeacoffee.com/kouxik). On small screens or during a transfer, look for the yellow cup. Supporting the developer is optional.
- **Settings → Developer** opens the [developer profile](https://github.com/kouxik) or the [project](https://github.com/kouxik/NekoDL).
- **Settings → App updates → Check for updates** compares your version with the latest stable public GitHub release. If no release is visible, NekoDL shows a message. This is a manual check. NekoDL never installs anything automatically.
- Android requires the same app ID and signer plus a nondecreasing version code for an in-place update. A different signing identity cannot repair older temporary builds. [Read the signing guide](signing.md) before uninstalling.

## First phone test

- Try a public Reel, regular YouTube video and Short you have permission to save. Test both pasting and sharing. Check sound where the original has audio, playback duration and portrait orientation.
- Copy [MDN’s short flower MP4](https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4) using **Copy link**. This contacts MDN when downloaded. Expect about 1.13 MB and five seconds of playback. Playback depends on the phone’s codecs.
- Check that the saved file plays from Files and that there was no storage permission prompt. Rotate the screen mid-transfer on a larger file and check that the same download continues.
- Try an HTTP link and an HTML page. Both should fail without publishing a file.
- On a larger transfer, tap **Cancel**. Repeat with the network disabled mid-transfer and allow time for the read timeout. Check that Files shows no incomplete media. Tap **Retry** if a job remains failed after reconnecting. A retry may resume a validated partial file or start again.
- If reporting a problem, provide the build number, Android version, device model and visible message. Remove signed links, tokens, personal filenames and account information.

No physical device testing is implied by a green build. See [engineering notes](architecture.md), [the roadmap](roadmap.md) and the [phone checklist](phone-checklist.md).
