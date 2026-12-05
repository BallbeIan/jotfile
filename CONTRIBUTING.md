# Contributing

Thanks for your interest in Jotfile! Bug reports, device reports and pull requests are welcome.

## Reports

Notes folders, share sheets and home screens behave differently from phone to phone. If you try Jotfile on a new phone or with a new sync app, please open a **Bug report** issue, even when everything works, and include your phone model and Android version. Never paste private note text.

## Building

See [Building from source](README.md#building-from-source). Run `./gradlew :core:test lint assembleDebug` before opening a pull request.

## How the code is organised

- `core/` is plain Kotlin with no Android code, with unit tests. It holds everything about what a note *is*: the Markdown scanner, front matter, file naming, saving rules, conflict handling, listing and sorting, backup. Anything that decides what happens to a user's note belongs here, with a test.
- `app/` is the Android app (Jetpack Compose). Storage is behind the `NoteStorage` interface: `FileNoteStorage` (private storage) and `SafNoteStorage` (a folder the user chose).

## Ground rules

- **Notes are the user's files.** Never overwrite, delete or rewrite a note the user did not change. Saving, restoring and copying only add or replace what the user edited, and a file that changed elsewhere is kept as a separate copy.
- Files are the source of truth. The search index is only a cache and must be rebuildable from the files.
- No network access, no new third-party libraries without a good reason, and nothing that sends note content anywhere.
- The accent colour is defined once, in `res/values/colors.xml`, and the app name once, in `strings.xml`.

## Pull requests

- Keep changes focused, and describe what you tested and on which device.
- Add tests in `core/` for any change to how notes are read, written, listed or merged.

## Licensing of contributions

The project is under the [PolyForm Noncommercial License 1.0.0](LICENSE). By submitting a contribution you confirm that you wrote it (or have the right to submit it) and that it may be distributed under that license.

## Reporting security problems

Please do not open a public issue for a security problem. Use GitHub's private vulnerability reporting for this repository if it is enabled, or contact the maintainer through their GitHub profile.
