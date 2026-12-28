# AGENTS.md: rules for AI coding agents (Claude Code, Cursor, etc.)

Read `docs/SPEC.md` before writing code: it holds the features and the safety rules. `docs/DEVELOPMENT.md` covers building, testing and the code layout. Designs: `docs/screens/*.svg`.

## How to work
- Make small, reviewable changes. For anything bigger, write a short plan first (files to change, tests to add) and follow it.
- After each change, run `./build.sh`. It runs every test, then builds. Fix failures before moving on.
- File handling goes in the `files` package, screens in `ui`. Keep `files` free of Android classes, so it builds and tests on a computer, and make only what `ui` needs `public`.
- Plain Java and the Android SDK only. No libraries, no Gradle. Ask the maintainer before adding a dependency.
- Names say what a thing is: `photo`, `index`, `exception`. No single-letter names, not even in loops, lambdas, tests or scripts. `config/checkstyle.xml` checks this for Java; add no new warnings.
- If the spec is unclear, choose the safer behaviour and leave a `// DECISION:` comment.

## AI policy: never break these
1. **Don't make git commits or write commit messages** unless the maintainer asks. The human reviews, commits and writes the messages.
2. **Log work in `AI-DISCLOSURE.md`** after every task: one new row (date, version, files, what you generated, extent). Never edit or remove existing rows, and never tick *Reviewed by human*.
3. **Never write app store submissions** or replies to store reviewers. The maintainer writes these.
4. Never put personal details, device serials, home folder paths or real photos in the code, tests, docs or screenshots.

## Signing key: never break these
1. The key lives outside the repository (`~/.local/share/sidesort-key`). Never copy it in, print it, upload it or commit it. Only the maintainer may store it as a GitHub secret, for `release.yml`.
2. Never replace it. An update signed with another key does not install over the app.
3. Keep the app ID `io.github.sk_palani.sidesort`. Changing it would make a separate app, without the user's cards and settings.

## Safety rules: never break these (`docs/SPEC.md`)
1. Never delete a photo directly. Trash it in the app's own trash, where it stays for 30 days.
2. Never overwrite a file. If the name is taken, use a free one.
3. Companion files (same name, other extension) move with their photo.
4. Only trash a duplicate after checking again that an identical copy is being kept.
5. When writing a rating, write a temporary copy, check it, then replace. Leave files that can't be parsed alone.
6. Every action that changes files can be undone.
7. Never ask for the internet permission.
8. Never test on real photos. Use `test/make_pictures.py` and temporary folders, and remove them afterwards.

## UI conventions
- No hard-coded colours in screens. Use `Ui`, which follows light and dark mode and the wallpaper colours on Android 12 and newer.
- Settings belong to a card, not to the whole app, unless the maintainer says otherwise.
- A set value uses the accent colour, "Not set" is grey, and on/off settings use a switch.
- Every icon-only button needs a description.
- When a screen changes, update `docs/screens/make_screens.py` and run it. Never edit the SVGs by hand.
- No file work on the main thread. All file changes run on the single `work` thread, one after another.
