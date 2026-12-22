# Signing and updates

Official NekoDL builds use the Android application ID `dev.nekodl`. The SHA-256 fingerprint of the public signing certificate used since version 0.1.23 is

```text
bf9e58678ebfae6465912ffb6bb0097cf8e7df988d6e37ec9923ecad79bd1194
```

The fingerprint stays the same across all three ARM packages. APK file hashes differ. Only install updates from the [project releases page](https://github.com/kouxik/NekoDL/releases) when available.

## Preview builds

The Actions workflow in this repository builds **NekoDL Preview** with a disposable debug certificate and a separate ID, `dev.nekodl.preview`. It cannot replace the official app. Preview data stays separate. Back up anything important before removing an installation.

## Upgrade test

Install a signed build and save a small test file. Change a setting. Install the next official build over the first without uninstalling. Verify the version increased and the file, history, settings and queue are intact. Stop if Android reports a signature conflict.
