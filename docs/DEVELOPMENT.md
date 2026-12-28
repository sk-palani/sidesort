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
| `files/Rating.java` | Reads and writes star ratings in XMP and JPEG; compares pictures |
| `files/Duplicates.java` | Finds exact copies and trashes them safely |
| `ui/MainActivity.java` | Screens and actions |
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

## Mockups and wireframes
Everything in `docs/screens/` is drawn by one script. Change the script, never the SVGs:

```sh
sudo apt install python3-gi python3-gi-cairo gir1.2-rsvg-2.0   # only needed for the PNGs
/usr/bin/python3 docs/screens/make_screens.py --png
```

It writes light mockups to `docs/screens/`, dark ones to `dark/`, wireframes to `wireframes/` and PNG copies to `png/`. Icons come from `res/drawable`, and the colours match `Ui.java`. Real screenshots are in `docs/screenshots/`; they use made-up pictures only.

## Releasing
1. Raise `versionCode` and `versionName` in `AndroidManifest.xml`.
2. Run `./build.sh` and try the app on a device.
3. Attach `sidesort.apk` to a GitHub release. Never commit it.
