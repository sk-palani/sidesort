# AI Disclosure Log

SideSort's code, tests and documentation were written with AI. This file records which parts, and how much, so that anyone using, reviewing or distributing the app can see it.

- **AI agents** (Claude Code, Cursor etc.): append one row per task. Never edit or delete existing rows.
- **Human maintainer:** add a row whenever you substantially rewrite AI-generated code ("rewritten by hand"), and fill in the *Reviewed* column after you have read and understood the change.

Extent scale: **Generated** = written mostly by AI · **Assisted** = human-written with AI suggestions or fixes · **Rewritten** = AI output later rewritten by hand.

## Not AI-generated (by policy)
- Commit messages, app store submissions and review replies: written by the maintainer

## Who did what
- **Maintainer:** the idea, the requirements and design decisions, and trying the app on real devices
- **AI (Claude Code):** the code, tests, icons, build scripts and documentation, plus automated tests on a computer and a tablet

## Log

Rows up to 2.5 were written together when this repository was set up.

| Date | Version | Files / area | What was done | Extent | Reviewed by human |
|---|---|---|---|---|---|
| 2026-12-28 | 1.0–1.1 | `src/`, `res/`, `test/SorterTest.java`, `build.sh`, `get_tools.sh` | First app: four swipes, a folder pair per card, 30-day trash, undo, grid with multi-select, prefix, companion files, folder tree recreated in the target; build scripts without Gradle | Generated | ☐ |
| 2026-12-28 | 2.0 | `src/`, `res/`, `test/RatingTest.java`, `test/make_pictures.py` | New look, empty start screen, only new photos listed with Show all, swipe icons, star ratings and favourites saved in XMP or JPEG metadata | Generated | ☐ |
| 2026-12-28 | 2.1 | `MainActivity.java` | Prefix and double-tap choice set per card | Generated | ☐ |
| 2026-12-28 | 2.2 | `Duplicates.java`, `Rating.java`, `Sorter.java`, `MainActivity.java`, `test/DuplicatesTest.java` | Find duplicates (exact copies only); undo and restore give back exact names | Generated | ☐ |
| 2026-12-28 | 2.3 | `Sorter.java`, `MainActivity.java`, `test/SorterTest.java` | Subfolders on or off per card | Generated | ☐ |
| 2026-12-28 | 2.4 | `Ui.java`, `MainActivity.java`, `res/drawable/ic_tree.xml` | Switch for subfolders, set values highlighted, subfolder label on cards | Generated | ☐ |
| 2026-12-28 | 2.5 | `MainActivity.java`, `values.xml`, `AndroidManifest.xml`, `build.sh`, `get_tools.sh` | Renamed to SideSort; signing key moved outside the repository; tests-only build | Generated | ☐ |
| 2026-12-28 | Setup | `README.md`, `AGENTS.md`, `AI-DISCLOSURE.md`, `docs/*`, `.gitignore`, `.github/*` | Repository files, following the rules of the Winnow project; screenshots use made-up pictures | Generated | ☐ |
| 2026-12-28 | Design | `docs/screens/*`, `docs/screenshots/*`, `docs/icon.svg`, `README.md`, `AGENTS.md`, `docs/SPEC.md`, `docs/DEVELOPMENT.md` | Mockup and wireframe generator (light, dark, wireframe, screen map) based on Winnow's; README rewritten in the style of Winnow's | Generated | ☐ |
| 2026-12-28 | 2.6 | `res/drawable/icon*.xml`, `res/drawable-v33/*`, `res/values/values.xml`, `AndroidManifest.xml`, `docs/icon.svg`, `docs/screens/make_screens.py` | New app icon: a photo with its sidecar file, with a themed version for Android 13 and newer; six ideas drawn by AI, chosen by the maintainer | Generated | ☐ |
| 2026-12-28 | 2.7 | `Sorter.java`, `MainActivity.java`, `ic_sort.xml`, `AndroidManifest.xml`, `SorterTest.java`, `docs/screens/*`, `docs/SPEC.md`, `README.md` | Order of the photos (newest first by default) and marks for favourite, rating and prefix in the grid | Generated | ☐ |
| 2026-12-28 | 2.8 | `src/*`, `test/*`, `AndroidManifest.xml`, `build.sh`, `AGENTS.md`, `docs/DEVELOPMENT.md` | Package and app ID renamed to `io.github.sk_palani.sidesort`; build output moved to `build/`; setup steps for IntelliJ IDEA | Generated | ☐ |
| 2026-12-28 | 2.9 | `src/*`, `test/*`, `AndroidManifest.xml`, `build.sh`, `AGENTS.md`, `docs/DEVELOPMENT.md` | Code grouped into the packages `files` and `ui`; no change in what the app does | Generated | ☐ |
| 2026-12-28 | 2.9.0 | `.github/workflows/release.yml`, `version.txt`, `build.sh`, `AndroidManifest.xml`, `AGENTS.md`, `docs/DEVELOPMENT.md` | Version read from `version.txt`; a change to it on `main` builds, signs and drafts a GitHub release | Generated | ☐ |
| 2026-12-29 | 2.9.0 | `src/*`, `test/*`, `docs/screens/make_screens.py`, `build.sh`, `get_tools.sh`, `AGENTS.md` | Clearer names instead of single letters in the code, tests and scripts; no change in what the app does | Generated | ☐ |
| 2026-12-29 | 2.9.0 | `config/checkstyle.xml`, `docs/DEVELOPMENT.md`, `AGENTS.md` | Checkstyle rules for names, line length and common mistakes; no change in the app | Generated | ☐ |
| 2026-12-29 | 2.9.0 | `src/*`, `test/*` | Long lines wrapped and the other Checkstyle warnings fixed; no change in what the app does | Generated | ☐ |
| 2026-12-29 | 2.9.0 | `.editorconfig`, `docs/DEVELOPMENT.md` | Code layout and import order from the maintainer's IDEA settings, saved in the project; no change in the app | Generated | ☐ |
| 2026-12-29 | 2.9.0 | `src/*`, `test/*`, `build.sh`, `docs/DEVELOPMENT.md`, `.gitignore` | Long methods and classes split up after a Repowise report; actions and undo moved into `Changes` with new tests; no change meant in what the app does | Generated | ☐ |
| 2026-12-29 | 2.10.0 | `Place.java`, `MainActivity.java`, `Cards.java`, `PlaceTest.java`, `build.sh`, `docs/*`, `README.md`, `version.txt` | Grid: select all, remembered scroll position, Back returns to the grid | Generated | ☐ |
| 2026-12-29 | 2.10.0 | `.github/workflows/ci.yml`, `docs/DEVELOPMENT.md` | Newer GitHub actions, and one summary comment on each pull request; no change in the app | Generated | ☐ |
| 2026-12-29 | 2.10.0 | `MainActivity.java`, `Cards.java`, `docs/SPEC.md`, `README.md` | A card opens in the view and at the photo where it was left, and shows that photo | Generated | ☐ |
| 2026-12-29 | 2.10.1 | `Kept.java`, `Changes.java`, `MainActivity.java`, `KeptTest.java`, `ChangesTest.java`, `ic_changed.xml`, `build.sh`, `docs/*`, `README.md`, `version.txt` | Kept photos are listed again when they or their companions were changed by another program | Generated | ☐ |
| 2026-12-29 | 2.10.1 | `MainActivity.java`, `Ui.java`, `docs/*` | Cards: clearer label when subfolders are left out, quieter look when all is done | Generated | ☐ |
