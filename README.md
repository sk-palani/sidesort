# SideSort

![SideSort icon](docs/icon.svg)

**Pick a side, keep it together.** Sort camera photos into folders with a swipe.

SideSort is an Android app (plain Java, no libraries) for people who keep their photos as files. Swipe left or right to
move a photo to one of two folders, up to keep it, down to trash it. Its sidecar files, star rating and folder structure
come along. It works fully offline and has no internet permission.

> **Status:** usable early build for Android 10 and newer. Photos only for now. See [`docs/SPEC.md`](docs/SPEC.md) for
> its limits.

![Cards, swiping a photo and finding duplicates](docs/screens/png/0-overview.png)

## Features

- **Four swipes**: left folder, right folder, keep, trash
- **A card for each folder**, with its own left and right targets, subfolders on or off, prefix and double-tap action
- **Companion files stay together**: files with the same name (`.xmp`, `.txt`, raw) are moved, renamed, trashed and
  restored with their photo
- **Folder structure is kept**: a photo from `Camera/Trip/Day1` lands in `Best/Trip/Day1`, and missing folders are
  created
- **Star ratings saved as XMP**, in the sidecar or inside the JPEG, not locked in the app. Double-tap gives 5 stars
- **Only new photos are listed**: what you have already sorted stays out of the way, with *Show all* to bring it back
- **Notices outside changes**: a kept photo is listed again when another program changes it or its companion files
- **Sort many at once** in the grid: hold, drag to select, or select all, then swipe or use the buttons
- **Opens where you left off**: each card remembers its view and its place, and shows that photo
- **Newest first**, or oldest first, by name or folder by folder, remembered for each card
- **Marks on the grid pictures**: a star for favourites, the number for other ratings, a label for prefixed photos,
  a pencil for kept photos that were changed elsewhere
- **Find duplicates**: exact copies only, side by side, with a suggested copy to keep
- **Safe by design**: nothing is overwritten, one copy of every duplicate always stays, trashed photos wait 30 days, and
  Undo covers the last 100 steps
- Light and dark styles, with your wallpaper colours on Android 12 and newer

## Compared to other apps

There are already many apps for swiping through photos. Most are made to free up storage. SideSort is for **sorting
photo files** without breaking what belongs together.

| App                                                                                                       | What it is                                                                                            | Next to SideSort                                                                                                                                          |
|-----------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| **[Keepsy](https://play.google.com/store/apps/details?id=com.keepsy)**                                    | Swipe sorter and cleaner: folders, smart groups, exact and similar duplicates, photos and videos      | **The closest, and broader.** Choose it for videos, look-alike photos and automatic groups. SideSort's focus is files: sidecars, ratings and folder trees |
| [Swipe: Photo Gallery Cleaner](https://play.google.com/store/apps/details?id=com.surajgavali.swipe.swipe) | Swipe left to trash, right to keep, double-tap to like. Can also review photos on a computer. Has ads | Made for clearing out. SideSort adds two target folders for each card                                                                                     |
| [Gallery Sort](https://play.google.com/store/apps/details?id=de.webspired.gallerysort)                    | Swipe to delete or keep, tap an album to move or copy, find duplicates, videos                        | Good for phone albums. SideSort recreates your folder tree instead of using one flat album                                                                |
| [Sortio](https://play.google.com/store/apps/details?id=com.sortio.app)                                    | Swipe into albums, find large and duplicate files, uninstall apps                                     | A storage tool with sorting built in                                                                                                                      |

Based on their Google Play descriptions in December 2026, not on testing them.

**In short:** use one of those to **free up space** or tidy a phone gallery. Use **SideSort** when your photos have
**sidecars, ratings and folders** that must survive the move.

### How files are handled

|                            | What SideSort does                                                                                  |
|----------------------------|-----------------------------------------------------------------------------------------------------|
| **Name already taken**     | Picks a free name, and gives the photo and its companions the same one                              |
| **Rating, sidecar exists** | Updates the rating in the existing `.xmp` and leaves the rest of it alone                           |
| **Rating, no sidecar**     | Writes it into the JPEG's metadata. The picture data is not touched. Other formats get a new `.xmp` |
| **Writing safely**         | Writes a temporary copy, checks it, then replaces the file. Files it can't parse are left alone     |
| **Duplicates**             | Groups by size, then SHA-256 of the whole file. Only the rating inside a JPEG is ignored            |
| **Trashing a duplicate**   | Checks again that the kept copy is still there and identical. A raw file next to the copy stays     |

## Screens

|                                              |                                                       |                                                 |                                                 |
|----------------------------------------------|-------------------------------------------------------|-------------------------------------------------|-------------------------------------------------|
| ![Cards](docs/screens/png/2-home.png)        | ![Card menu](docs/screens/png/3-card-menu.png)        | ![Sort one by one](docs/screens/png/4-sort.png) | ![Swipe left](docs/screens/png/5-swipe.png)     |
| ![Sort several](docs/screens/png/6-grid.png) | ![Find duplicates](docs/screens/png/7-duplicates.png) | ![Trash](docs/screens/png/8-trash.png)          | ![Dark style](docs/screens/png/dark/2-home.png) |

These are mockups. Real screenshots are in [`docs/screenshots/`](docs/screenshots/).

### Wireframes

![How the screens connect](docs/screens/png/wireframes/0-flow.png)

Editable SVGs (light, dark and wireframe) live in [`docs/screens/`](docs/screens/). Regenerate with
`/usr/bin/python3 docs/screens/make_screens.py --png`.

## Install

Copy `sidesort.apk` from a release to your phone and open it. Android asks you to allow installs from that app, and
SideSort then asks for access to your photos so it can move them.

SideSort isn't on Google Play: it uses Android's older file access, which Play does not accept for new apps.

## Documentation

- [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md): building, signing, mockups and code layout
- [`docs/SPEC.md`](docs/SPEC.md): what the app does, its safety rules and limits
- [`AGENTS.md`](AGENTS.md): rules for AI coding assistants
- [`AI-DISCLOSURE.md`](AI-DISCLOSURE.md): log of AI-generated work

## Building

See [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) for what you need. Quick start on Linux:

```sh
./get_tools.sh     # once: downloads the JDK and Android tools
./build.sh         # tests, then builds and signs sidesort.apk
./build.sh test    # tests only
```

## AI disclosure

The code, tests, designs and documentation were generated with AI (Claude Code) and directed by the maintainer. [
`AI-DISCLOSURE.md`](AI-DISCLOSURE.md) lists each part, and whether a human has reviewed it.

## Licence

SideSort is free software, licensed under the [GNU General Public License v3.0 or later](LICENSE).
