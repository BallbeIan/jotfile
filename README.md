<div align="center">

<img src="docs/images/icon.png" width="96" alt="Jotfile icon">

# Jotfile

**Simple notes, saved as files you own.** A Markdown notes app for Android. One `.md` file per note, in a folder you choose. No account, no ads, no tracking, no internet access.

![License: PolyForm Noncommercial](https://img.shields.io/badge/license-PolyForm%20Noncommercial-blue)

![Jotfile](docs/images/feature-graphic.png)

</div>

---

**[Download the latest version](https://github.com/BallbeIan/jotfile/releases/latest)** and follow [Installing](#installing). A Google Play release is planned.

## What it does

Jotfile is a notes app whose notes are just files. Every note is a plain UTF-8 Markdown file you can open in any other app, sync with the tool you already use, and keep forever. The app never locks your notes in: files are the source of truth, and the only database is a search index that can be rebuilt from them.

- **A real Markdown editor.** Headings, bold, italic, lists, checkboxes, quotes, code and links are styled as you type, with the Markdown still visible. A formatting bar, undo and redo, and fast even on a 10,000-word note.
- **Notes as files.** Each note is one `.md` file named after its first line, with a small block of details at the top (id, created date, tags, pinned). A file that is not valid text is never opened or changed.
- **Folders, tags, pins and sorting.** Organise in folders, tag notes and filter by tag, pin the important ones, and sort by date or title.
- **Fast search** across every note's title and text, with highlighted snippets, tested with a thousand notes.
- **Your own folder.** Keep notes in Jotfile's private storage, or pick any folder (phone, SD card, a folder a sync app watches) and Jotfile reads and writes the files there. Optionally copy your notes across when you switch.
- **Friendly to sync tools.** Changes made by other apps show up when you come back. If a note changed in two places, nothing is overwritten: your version is kept as a separate copy, and a compare screen lets you keep one, use the other or keep both. Conflicted copies from Syncthing, Nextcloud and Dropbox are recognised too.
- **Trash.** Deleting moves a note to a trash folder first. Restore it, or delete it for good.
- **Quick capture.** A home-screen widget with your latest notes, a Quick Settings tile, an app shortcut, and a share target: share text or a file from any app into a new note.
- **Backup and restore.** One zip of plain `.md` files. Restoring only ever adds; it never overwrites.
- **Light and dark**, a choice of text sizes, bundled Inter font, phone, tablet and foldable layouts, and screen-reader labels.

Not included, on purpose: built-in sync, cloud accounts, backlinks, graphs and plugins.

## Screenshots

<img src="docs/images/screenshots/01-notes-list.jpg" alt="The Jotfile notes list in dark mode" width="300">

More screenshots will follow.

## Installing

1. On your phone, open the [latest release](https://github.com/BallbeIan/jotfile/releases/latest) and download `Jotfile-<version>.apk`. Open it and allow your browser or file manager to install apps when Android asks.
2. Open **Jotfile** and tap **+** to write your first note.
3. To keep notes somewhere else, open **⋮ > Settings > Where notes are kept** and pick a folder.

To check the download, compare its SHA-256 with the `.sha256` file on the release page. The APK is signed with the project's release key, whose certificate SHA-256 is `3f48544637c4cdf5fe6b9e0a33b6c4a36a2c122ee06bf7fea4d7d499b10d2a5c` (check it with `apksigner verify --print-certs`). Updates install over an existing install and keep your notes.

Once Jotfile is on Google Play, the Play version and this APK are signed differently and cannot update each other. To switch, uninstall one and install the other. **Uninstalling deletes notes kept in Jotfile's private storage**, so first use **Settings > Back up all notes** (and restore it in the other install), or keep your notes in a folder you chose, which survives uninstalling.

## Requirements

Android 8.0 or newer.

## Building from source

You need JDK 17 and the Android SDK (platform 36).

```bash
git clone https://github.com/BallbeIan/jotfile.git
cd jotfile
export ANDROID_HOME=~/Android/Sdk
./gradlew :core:test            # unit tests for the note logic
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug          # onto a connected phone
./gradlew lint
```

On Windows use `$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"` and `.\gradlew.bat`. Or open the folder in Android Studio. Debug builds install as **Jotfile (debug)** next to the release version.

Release builds are signed with the key in `keystore.properties` (copy `keystore.properties.example`; the file and the key are git-ignored). Without it, `assembleRelease` falls back to the debug key, which is fine for local testing but not for publishing.

## Privacy

Jotfile has no account and no internet permission: it cannot send your notes anywhere. Notes stay in private storage or the folder you chose. See the [privacy policy](docs/PRIVACY.md).

## Credits

The app uses [Inter](https://github.com/rsms/inter), bundled under the SIL Open Font License ([`docs/licenses/Inter-OFL.txt`](docs/licenses/Inter-OFL.txt)).

## Contributing

Bug reports, device reports and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Jotfile is **source-available** under the [PolyForm Noncommercial License 1.0.0](LICENSE). You may read, learn from, modify and build it for personal and other noncommercial use. Commercial use, including selling or publishing it, is not permitted.
