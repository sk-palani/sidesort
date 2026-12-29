# Development

Needs Linux (x86-64), `curl`, `unzip`, and Python 3 with Pillow (`python3-pil`).

```sh
./get_tools.sh     # once: downloads the JDK and Android tools into tools/ and checks their checksums
./build.sh         # tests, then builds and signs sidesort.apk
./build.sh test    # tests only
adb install --no-incremental -r sidesort.apk
```

By running `get_tools.sh` you accept the [Android SDK licence](https://developer.android.com/studio/terms).

## Signing key
`build.sh` signs with the key in `~/.local/share/sidesort-key`, or in `$SIDESORT_KEY_DIR`. If there is none, it makes a new one. Keep a private backup of that folder: without it, installed copies can't be updated. Never commit it.

## Layout
| File | What it holds |
|---|---|
| `files/Sorter.java` | Moves, companions, folder tree, prefix, trash, restore |
| `files/Changes.java` | One action on many photos (keep, move, trash, prefix, rate) and its undo |
| `files/Kept.java` | Recognises kept photos, and whether they or their companions were changed since |
| `files/Rating.java` | Reads and writes star ratings in XMP and JPEG; compares pictures |
| `files/Xmp.java`, `files/Jpeg.java` | The rating inside XMP text; the parts of a JPEG header |
| `files/Duplicates.java` | Finds exact copies and trashes them safely |
| `files/Place.java` | Finds the same row of the grid again after photos were added or moved |
| `ui/MainActivity.java` | Screens and actions |
| `ui/Cards.java` | Saved settings of each card, kept photos and undo steps |
| `ui/PhotoView.java`, `ui/PhotoGrid.java` | Swipe view and grid |
| `ui/Ui.java` | Colours and building blocks |

The `files` package has no Android code and is tested on the computer. The `ui` package uses it, never the other way round.

Both packages are in `src/io/github/sk_palani/sidesort/`, and the tests are in the matching folder under `test/`. Build output goes to `build/`.

## IntelliJ IDEA
Run `./build.sh` once first: it makes `R.java`, which the code needs. Then in *Project Structure*:

- **SDK:** `tools/jdk`, with **language level 8**. With a higher level IDEA suggests Java methods that Android 10 does not have
- **Sources:** `src` and `build/gen`. **Tests:** `test`. **Excluded:** `tools`, `out`
- **Library:** only `tools/android-30/android.jar`. Do not add `android-stubs-src.jar` as classes: it holds source code and breaks the build

Use `./build.sh` to make the app. IDEA's own build only checks that the code compiles.

### Code layout
IDEA reads the layout from `.editorconfig`: two-space indent, aligned columns, and imports in the order `javax`, `java`, all others, static. Keep *Enable EditorConfig support* ticked in *Settings > Editor > Code Style*, and tick *Optimize imports* when you reformat.

### Checkstyle
`config/checkstyle.xml` checks names, line length and common mistakes. Indentation, aligned columns, braces and import order are left to IDEA. `build.sh` and GitHub do not run it.

1. Install the *CheckStyle-IDEA* plugin.
2. In *Settings > Tools > Checkstyle*, pick Checkstyle 14 or newer.
3. Press **+** under *Configuration File*, choose `config/checkstyle.xml` and tick it as active.

## Mockups and wireframes
Everything in `docs/screens/` is drawn by one script. Change the script, never the SVGs:

```sh
sudo apt install python3-gi python3-gi-cairo gir1.2-rsvg-2.0   # only needed for the PNGs
/usr/bin/python3 docs/screens/make_screens.py --png
```

It writes light mockups to `docs/screens/`, dark ones to `dark/`, wireframes to `wireframes/` and PNG copies to `png/`. Icons come from `res/drawable`, and the colours match `Ui.java`. Real screenshots are in `docs/screenshots/`; they use made-up pictures only.

## Checks on GitHub
`.github/workflows/ci.yml` runs the tests on every pull request and keeps one comment there up to date with the result, the version and whether merging drafts a release. Pull requests from forks get no comment, because GitHub does not let them write; the result is still in the checks.

## Releasing
The version is in `version.txt` as `major.minor.patch`:

- **major:** a big change, or one that needs the user to do something
- **minor:** new features
- **patch:** fixes only

1. On a branch, raise the number in `version.txt`. Run `./build.sh` and try the app on a device.
2. Merge the pull request into `main`. GitHub tests, builds and signs the app, and makes a draft release with the app attached (`.github/workflows/release.yml`).
3. Check the draft under *Releases* on GitHub, then press *Publish*.

Never commit the app file.

### Signing on GitHub
Only the maintainer sets this up, once. It stores the signing key as two encrypted secrets of the repository:

```sh
base64 -w0 ~/.local/share/sidesort-key/key.p12 | gh secret set SIDESORT_KEY -R sk-palani/sidesort
gh secret set SIDESORT_KEY_PASS -R sk-palani/sidesort < ~/.local/share/sidesort-key/pass
```

GitHub never shows secrets again, so they are not a backup. The release stops if the key is missing or is not the SideSort key.
