package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

public class SorterTest {
  static final long NOW = 1800000000000L, DAY = 86400000L;
  // The tests run in order and share these files.
  static File root, cam, acc, one, two, bare, trash, group, tree, acc2, topPhoto, dayPhoto, tripPhoto;

  static void ok(boolean passed, String what) {
    if (!passed) throw new AssertionError(what);
    System.out.println("ok  " + what);
  }

  static File put(File dir, String name, String content, long time) throws Exception {
    dir.mkdirs();
    File file = new File(dir, name);
    Files.write(file.toPath(), content.getBytes());
    file.setLastModified(time);
    return file;
  }

  static String get(File file) throws Exception {
    return new String(Files.readAllBytes(file.toPath()));
  }

  static File move(File photo, File to, String stem) throws Exception {
    return Sorter.move(new Sorter.Dir(photo.getParentFile()), photo, new Sorter.Dir(to), stem).get(0)[1];
  }

  static File trash(File photo, File trashDir, long now) throws Exception {
    return Sorter.trash(new Sorter.Dir(photo.getParentFile()), photo, trashDir, now).get(0)[1];
  }

  static File restore(File trashed) throws Exception {
    return Sorter.restore(trashed).get(0)[1];
  }

  static File prefix(File photo, boolean on) throws Exception {
    List<File[]> moved = Sorter.setPrefix(new Sorter.Dir(photo.getParentFile()), photo, "FAV_", on);
    return moved.isEmpty() ? photo : moved.get(0)[1];
  }

  static String list(File dir) {
    String[] names = dir.list((folder, name) -> !name.startsWith("."));
    if (names == null) return "none";
    Arrays.sort(names);
    return String.join(" ", names);
  }

  static void moving() throws Exception {
    put(cam, "a.jpg", "one", 2000000);
    put(cam, "b.JPG", "two", 1000000);
    put(cam, "notes.txt", "x", 1);
    put(cam, ".hidden.jpg", "x", 1);
    put(new File(root, "Android/x"), "z.jpg", "x", 1);
    put(acc, "a.jpg", "older", 5000);
    ok(Sorter.photosIn(cam, Collections.emptyList()).equals(Arrays.asList(two, one)), "only photos, oldest first");
    File moved = move(one, acc, "a");
    ok(moved.getName().equals("a (1).jpg") && get(moved).equals("one") && get(new File(acc, "a.jpg")).equals("older"),
        "same name never overwrites");
    ok(!one.exists() && moved.lastModified() == 2000000, "moved, date kept");
    ok(get(move(moved, cam, "a")).equals("one") && one.exists() && !moved.exists(), "undo restores the original name");
  }

  static void failing() throws Exception {
    File rej = new File(root, "Pictures/Rejected");
    ok(get(move(two, rej, "b")).equals("two"), "creates a missing folder");
    try {
      move(two, rej, "b");
      ok(false, "missing file");
    } catch (java.io.IOException exception) {
      ok(true, "missing file reported, not crashed");
    }
    File blocked = put(root, "blocked", "file", 1);
    try {
      move(one, blocked, "a");
      ok(false, "bad target");
    } catch (java.io.IOException exception) {
      ok(get(one).equals("one"), "failed move leaves photo in place");
    }
  }

  static void prefixes() throws Exception {
    ok(Sorter.validPrefix("FAV_") && !Sorter.validPrefix("a/b") && !Sorter.validPrefix(".x")
        && !Sorter.validPrefix("") && !Sorter.validPrefix("a\\b") && !Sorter.validPrefix("a\nb"),
        "prefix check");
    File prefixed = prefix(one, true);
    ok(prefixed.getName().equals("FAV_a.jpg") && get(prefixed).equals("one") && !one.exists(), "prefix added");
    ok(prefix(prefixed, true).equals(prefixed), "prefix not added twice");
    ok(prefix(prefixed, false).equals(one) && one.exists(), "prefix removed");
    put(cam, "FAV_.jpg", "bare", 1);
    try {
      prefix(bare, false);
      ok(false, "bare");
    } catch (java.io.IOException exception) {
      ok(bare.exists(), "never leaves an empty name");
    }
  }

  static void trashing() throws Exception {
    File trashedFirst  = trash(one, trash, NOW);
    File same          = put(cam, "a.jpg", "new", 3);
    File trashedSecond = trash(same, trash, NOW);
    ok(!one.exists() && get(trashedFirst).equals("one") && get(trashedSecond).equals("new"), "same name twice in trash");
    ok(Sorter.trashed(trash).size() == 2 && Sorter.daysLeft(trashedFirst, NOW) == 30
        && Sorter.daysLeft(trashedFirst, NOW + 29 * DAY) == 1,
        "trash list and days left");
    ok(restore(trashedFirst).equals(one) && get(one).equals("one") && !trashedFirst.getParentFile().exists(), "restored");
    ok(restore(trashedSecond).getName().equals("a (1).jpg"), "restore never overwrites");
  }

  static void purging() throws Exception {
    File trashedOld = trash(one, trash, NOW);
    ok(Sorter.purge(trash, NOW + 30 * DAY) == 0 && trashedOld.exists(), "day 30: still there");
    ok(Sorter.purge(trash, 5) == 0 && trashedOld.exists(), "clock reset: nothing deleted");
    ok(Sorter.purge(trash, NOW + 30 * DAY + 1) == 1 && Sorter.trashed(trash).isEmpty(), "after 30 days: deleted");
    File trashedWrongClock = trash(new File(cam, "a (1).jpg"), trash, 1000);
    ok(Sorter.purge(trash, NOW) == 0 && get(Sorter.trashed(trash).get(0)).equals("new"), "trashed with a wrong clock: 30 days start now");
    ok(!Sorter.deleteForever(bare, trash) && bare.exists(), "cannot delete outside the trash");
  }

  static void companions() throws Exception {
    File out   = new File(root, "out");
    File photo = put(group, "I_1.jpg", "J", 5);
    put(group, "I_1.xmp", "X", 5);
    put(group, "I_1.TXT", "T", 5);
    put(group, "I_1.jpg.xmp", "JX", 5);
    put(group, "I_10.xmp", "no", 5);
    put(group, "I_1.2.xmp", "no", 5);
    put(group, "I_1", "no", 5);
    new File(group, "I_1.dir").mkdir();
    ok(new Sorter.Dir(group).extras(photo).contains("xmp"), "companions listed");
    File movedOnce = move(photo, out, "I_1");
    ok(list(out).equals("I_1.TXT I_1.jpg I_1.jpg.xmp I_1.xmp"), "companions move too: " + list(out));
    ok(list(group).equals("I_1 I_1.2.xmp I_1.dir I_10.xmp"), "similar names stay: " + list(group));
    ok(move(movedOnce, group, "I_1").equals(photo) && list(out).isEmpty(), "undo brings all back");
    put(out, "I_1.xmp", "other", 5);
    File movedAgain = move(photo, out, "I_1");
    ok(list(out).equals("I_1 (1).TXT I_1 (1).jpg I_1 (1).jpg.xmp I_1 (1).xmp I_1.xmp")
        && get(new File(out, "I_1.xmp")).equals("other"),
        "name taken: whole group renamed, stays paired");
    photo = move(movedAgain, group, "I_1");
    ok(list(out).equals("I_1.xmp"), "undo leaves the other file alone");
  }

  static void groupPrefix() throws Exception {
    File photo = new File(group, "I_1.jpg");
    File prefixedGroup = prefix(photo, true);
    ok(list(group).equals("FAV_I_1.TXT FAV_I_1.jpg FAV_I_1.jpg.xmp FAV_I_1.xmp I_1 I_1.2.xmp I_1.dir I_10.xmp"), "prefix renames all");
    ok(prefix(prefixedGroup, false).equals(photo)
        && list(group).equals("I_1 I_1.2.xmp I_1.TXT I_1.dir I_1.jpg I_1.jpg.xmp I_1.xmp I_10.xmp"),
        "prefix off renames all");
  }

  static void groupTrash() throws Exception {
    File photo = new File(group, "I_1.jpg");
    File origin = put(group, "origin.jpg", "O", 5);
    put(group, "origin.txt", "OT", 5);
    File trashedOrigin = trash(origin, trash, NOW);
    ok(!new File(group, "origin.txt").exists() && restore(trashedOrigin).equals(origin) && get(new File(group, "origin.txt")).equals("OT"),
        "trash and restore together, even origin.txt");
    trashedOrigin = trash(photo, trash, NOW);
    ok(Sorter.trashed(trash).contains(trashedOrigin) && Sorter.deleteForever(trashedOrigin, trash)
        && !trashedOrigin.getParentFile().exists(),
        "deleted for good together");
  }

  static void manyFiles() throws Exception {
    List<File> many = new ArrayList<>();
    File       big  = new File(root, "big");
    for (int index = 0; index < 2000; index++) {
      many.add(put(big, "P" + index + ".jpg", "p", 5));
      put(big, "P" + index + ".xmp", "x", 5);
    }
    long       started = System.nanoTime();
    Sorter.Dir from    = new Sorter.Dir(big), target = new Sorter.Dir(new File(root, "bigout"));
    for (File file : many) Sorter.move(from, file, target, Sorter.stem(file.getName()));
    ok(target.dir.list().length == 4000 && list(big).isEmpty(), "2000 pairs moved in " + (System.nanoTime() - started) / 1000000 + " ms");
  }

  static void subfolders() throws Exception {
    put(tree, "z.jpg", "z", 9);
    put(new File(tree, "Trip/Day1"), "a.jpg", "a", 2);
    put(new File(tree, "Trip"), "t.jpg", "t", 5);
    put(new File(tree, "Trip/Day1"), "a.xmp", "ax", 2);
    put(acc2, "done.jpg", "d", 1);
    put(new File(tree, ".stversions"), "v.jpg", "v", 1);
    ok(Sorter.photosIn(tree, Collections.singletonList(acc2)).equals(Arrays.asList(topPhoto, tripPhoto, dayPhoto)),
        "subfolders included; hidden and result folders left out");
    ok(Sorter.photosIn(tree, Collections.singletonList(acc2), false).equals(Collections.singletonList(topPhoto)),
        "subfolders left out when switched off");
  }

  static void orders() throws Exception {
    put(tree, "B.jpg", "b", 7);
    put(tree, "C.jpg", "c", 5);
    List<File> sorted = Sorter.photosIn(tree, Collections.singletonList(acc2)), was = new ArrayList<>(sorted);
    File       photoB = new File(tree, "B.jpg"), photoC = new File(tree, "C.jpg");
    Sorter.sort(sorted, Sorter.FOLDER);
    ok(sorted.equals(was), "folder by folder: unchanged");
    Sorter.sort(sorted, Sorter.NEWEST);
    ok(sorted.equals(Arrays.asList(topPhoto, photoB, photoC, tripPhoto, dayPhoto)), "newest first across folders, same date by name");
    Sorter.sort(sorted, Sorter.OLDEST);
    ok(sorted.equals(Arrays.asList(dayPhoto, photoC, tripPhoto, photoB, topPhoto)), "oldest first across folders");
    Sorter.sort(sorted, Sorter.NAME);
    ok(sorted.equals(Arrays.asList(dayPhoto, photoB, photoC, tripPhoto, topPhoto)), "by name, capitals make no difference");
  }

  static void sameTree() throws Exception {
    File far = new File(root, "far");
    ok(Sorter.sameTree(topPhoto, tree, far).equals(far) && Sorter.sameTree(dayPhoto, tree, far).equals(new File(far, "Trip/Day1")),
        "same place in the tree");
    File movedDayPhoto = move(dayPhoto, Sorter.sameTree(dayPhoto, tree, far), "a");
    ok(movedDayPhoto.equals(new File(far, "Trip/Day1/a.jpg")) && new File(far, "Trip/Day1/a.xmp").exists(),
        "folders created, companion too");
    ok(move(movedDayPhoto, new File(tree, "Trip/Day1"), "a").equals(dayPhoto), "undo to the subfolder");
    ok(Sorter.inside(dayPhoto, tree) && Sorter.inside(tree, tree) && !Sorter.inside(new File(root, "tree2/x.jpg"), tree),
        "tree2 is not inside tree");
  }

  public static void main(String[] args) throws Exception {
    root      = Files.createTempDirectory(Paths.get(args[0]), "t").toFile();
    cam       = new File(root, "DCIM/Camera");
    acc       = new File(root, "Pictures/Accepted");
    trash     = new File(root, "Pictures/.PhotoSorterTrash");
    group     = new File(root, "g");
    tree      = new File(root, "tree");
    acc2      = new File(tree, "Accepted");
    one       = new File(cam, "a.jpg");
    two       = new File(cam, "b.JPG");
    bare      = new File(cam, "FAV_.jpg");
    topPhoto  = new File(tree, "z.jpg");
    dayPhoto  = new File(tree, "Trip/Day1/a.jpg");
    tripPhoto = new File(tree, "Trip/t.jpg");
    moving();
    failing();
    prefixes();
    trashing();
    purging();
    companions();
    groupPrefix();
    groupTrash();
    manyFiles();
    subfolders();
    orders();
    sameTree();
  }
}
