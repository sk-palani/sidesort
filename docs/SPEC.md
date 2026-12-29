# SideSort: what it does

SideSort sorts camera photos into folders with a swipe. It is for people who keep their photos as files, with sidecars, ratings and folders. It is not a storage cleaner.

Designs: [`docs/screens/`](screens/), starting with the [screen map](screens/png/wireframes/0-flow.png).

## Cards
The home screen starts empty. Each folder added becomes a card with its own settings: left folder, right folder, subfolders on or off, prefix, and what double-tap does. A label shows whether *Subfolders* are included or it is *This folder only*. A card with nothing left to sort is quieter: a faded picture and a grey tick.

## Actions
| Gesture | Action |
|---|---|
| Swipe left / right | Move to the card's left / right folder |
| Swipe up | Keep here and hide it next time |
| Swipe down | Move to the app's trash |
| Double-tap | Favourite (5 stars), or add / remove the prefix if chosen for that card |

- The grid does the same for several photos at once.
- **Select all** above the grid selects every photo listed, and then becomes *Select none*.
- **A card opens as it was left**, also after closing the app: in the grid or one by one, at the same place. Each view keeps its own place. It looks for the photos that were on the screen; if they are all gone, it opens equally far down. A view left at the first photo stays at the first one, so new photos are seen. Changing the order starts at the top.
- **The picture on a card** is the photo it will open at; for the grid, the first one on the screen.
- **Back** from a photo opened in the grid returns to the grid; otherwise it returns to the cards.
- **Order:** newest first, by the date of the file. The button above the grid changes it to oldest first, by name or folder by folder. It is remembered for each card and also used one by one.
- **Marks in the grid:** a bright star is a favourite (5 stars), a star with a number is a lower rating, and a label means the name starts with the card's prefix.
- **Undo** covers the last 100 steps.
- **Changed after Keep:** a kept photo is listed again, marked *changed*, when another program changes it or one of its companions, or adds or removes a companion. A different date or size counts as a change. Ratings, prefixes and undo in SideSort do not. The card shows how many there are, and the grid marks them with a pencil. *Keep* accepts the change. SideSort looks for changes whenever a card or the app is opened.
- **Show all** also lists photos that were already kept.

## Files
- **Companions:** every file with the same name and another extension (`.xmp`, `.txt`, raw) moves, is renamed and is trashed with its photo.
- **Folder tree:** a photo from `Card/a/b` goes to `Target/a/b`. Missing folders are created.
- **Taken names:** nothing is overwritten. The photo and its companions get the same free name.
- **Ratings:** saved in the existing `.xmp`; without one, in the metadata of a JPEG; otherwise in a new `.xmp`.
- **Trash:** `Pictures/.PhotoSorterTrash`, emptied of items older than 30 days when the app opens. Restoring puts a photo back under its old name and folder.

## Find duplicates
- Exact copies only. The whole file must be identical, except for the rating inside a JPEG.
- One copy in each set always stays. Suggested in this order: highest rating, has an `.xmp`, already in a target folder, oldest.
- Before trashing, the kept copy is checked again.
- A file that shares the copy's name but may exist only once, such as a raw file, stays where it is.

## Left out on purpose
Similar-photo matching, AI, storage statistics, ads, accounts and anything that needs the internet.

## Known limits
- Photos only, no videos. SD cards are not supported.
- Lists JPEG, PNG, WebP, HEIC, GIF and BMP. A raw file with no such photo beside it is not listed.
- Uses Android's older file access (target SDK 29), which Google Play does not accept for new apps.
