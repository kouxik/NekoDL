# Privacy and permissions

NekoDL has no account system, analytics SDK, ad network or developer-operated download service.

## What leaves your phone

- Pasting or sharing a link starts a preview request when the network policy permits it. Media sites and their delivery networks see the request, including your IP address. Social extraction runs on the phone.
- Downloads, artwork and retry requests contact the corresponding source. Links may contain sensitive query parameters. Avoid sharing private or signed URLs.
- The manual update check contacts GitHub’s public releases API. It sends a generic app user agent. The comparison happens on your phone. No GitHub token is bundled in the app.
- Support, developer, project and release links open externally only when tapped. Your browser or the receiving app handles sign-in and payment.

## What stays on your phone

Room stores the queue and history, including source addresses. Settings and thumbnails are local. Clear history removes completed records. Saved media remains visible to Gallery, Music or Files. Android may keep cached images until storage is reclaimed. App backups are disabled.

Clipboard detection starts off. When enabled, the focused Home screen can offer a shortcut for a supported link. Reading the clipboard alone does not start a network lookup. Pasting and sharing do.

## Android permissions

| Permission | Purpose |
| --- | --- |
| Internet and network state | Look up media, transfer files, check Wi-Fi and perform requested update checks |
| Foreground service and data sync | Continue active transfers when you leave the screen |
| Notifications | Show progress outside NekoDL on Android 13 and newer |
| Vibration | Provide optional touch feedback, off by default |

MediaStore provides scoped file access. NekoDL requests neither broad storage access nor permission to install packages. Avoid including private media links, filenames, passwords or signing material in bug reports.
