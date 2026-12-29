package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Actions on several photos at once, and undoing them. args: a folder for temporary files.
 */
public class ChangesTest {
  static final long NOW = 1800000000000L;

  /**
   * Kept marks in memory; the app stores them in its settings.
   */
  static final class Memory implements Changes.Marks {
    final Map<File, Set<String>> saved = new HashMap<>();

    @Override
    public Set<String> get(File dir) {
      return saved.getOrDefault(dir, Collections.emptySet());
    }

    @Override
    public void put(File dir, Set<String> marks) {
      saved.put(dir, marks);
    }

    boolean has(File photo) {
      return state(photo) == Kept.State.KEPT;
    }

    Kept.State state(File photo) {
      File dir = photo.getParentFile();
      return new Kept(get(dir)).state(new Sorter.Dir(dir), photo);
    }
  }

  static void ok(boolean passed, String what) {
    if (!passed) throw new AssertionError(what);
    System.out.println("ok  " + what);
  }

  static File put(File dir, String name) throws Exception {
    dir.mkdirs();
    File file = new File(dir, name);
    Files.write(file.toPath(), name.getBytes());
    file.setLastModified(5000);
    return file;
  }

  static String list(File dir) {
    String[] names = dir.list((folder, name) -> !name.startsWith("."));
    if (names == null) return "none";
    Arrays.sort(names);
    return String.join(" ", names);
  }

  static Changes undo(Changes changes, Memory marks) {
    return Changes.undo(changes.steps.toArray(new String[0]), marks);
  }

  static void keep(File root) throws Exception {
    File    dir   = new File(root, "keep"), photo = put(dir, "a.jpg"), other = put(new File(dir, "sub"), "b.jpg");
    Memory  marks = new Memory();
    Changes kept  = Changes.keep(Arrays.asList(photo, other), marks);
    ok(marks.has(photo) && marks.has(other) && kept.problem() == null, "keep: marked in each folder");
    ok(kept.steps.equals(Arrays.asList("keep", photo.getPath(), photo.getPath(), "keep", other.getPath(), other.getPath())),
        "keep: steps for undo");
    Changes undone = undo(kept, marks);
    ok(!marks.has(photo) && !marks.has(other) && undone.putBack.equals(photo), "keep: undone, back at the first photo");
  }

  static void move(File root) throws Exception {
    File from = new File(root, "move"), to = new File(root, "moved"), deep = new File(from, "Trip/Day1");
    File jpg  = put(from, "a.jpg"), png = put(from, "a.png"), day = put(deep, "d.jpg"), gone = new File(from, "gone.jpg");
    put(from, "a.xmp");
    Changes moved = Changes.move(Arrays.asList(jpg, png, gone, day), from, to);
    ok(list(to).equals("Trip a.jpg a.png a.xmp") && list(new File(to, "Trip/Day1")).equals("d.jpg"), "move: same tree, companions too");
    ok(moved.steps.size() == 6 && moved.moved.size() == 4, "move: a photo that went along is not moved twice");
    ok("The photo is no longer there".equals(moved.problem()), "move: one missing photo does not stop the rest");
    Changes undone = undo(moved, new Memory());
    ok(list(from).equals("Trip a.jpg a.png a.xmp") && day.exists() && undone.problem() == null && undone.putBack.equals(jpg),
        "move: undone");
    Changes failed = Changes.move(Arrays.asList(gone, new File(from, "gone2.jpg")), from, to);
    ok(failed.steps.isEmpty() && failed.problem().equals("2 photos were not changed: The photo is no longer there"),
        "move: failures are counted");
  }

  static void trash(File root) throws Exception {
    File    dir     = new File(root, "trash"), bin = new File(root, "bin"), first = put(dir, "a.jpg"), second = put(dir, "b.jpg");
    Memory  marks   = new Memory();
    put(dir, "b.txt");
    Changes trashed = Changes.trash(Arrays.asList(first, second), bin, NOW);
    ok(list(dir).isEmpty() && Sorter.trashed(bin).size() == 2 && trashed.steps.get(0).equals("trash"), "trash: both, with companions");
    Sorter.deleteForever(new File(trashed.steps.get(5)), bin);
    Changes undone = undo(trashed, marks);
    ok(list(dir).equals("a.jpg") && undone.error != null && undone.putBack.equals(first), "trash: undo puts back what is still there");
  }

  static void prefix(File root) throws Exception {
    File   dir   = new File(root, "prefix"), plain = put(dir, "a.jpg"), has = put(dir, "FAV_b.jpg");
    File   named = new File(dir, "FAV_a.jpg");
    Memory marks = new Memory();
    Changes.keep(Collections.singletonList(plain), marks);
    Changes added = Changes.prefix(Arrays.asList(plain, has), "FAV_", marks);
    ok(list(dir).equals("FAV_a.jpg FAV_b.jpg") && added.steps.size() == 3, "prefix: mixed, so added to the rest");
    ok(marks.has(named) && marks.get(dir).size() == 1, "prefix: a kept photo stays kept under its new name");
    undo(added, marks);
    ok(plain.exists() && marks.has(plain) && marks.get(dir).size() == 1, "prefix: undone, still kept");
    undo(Changes.prefix(Arrays.asList(plain, has), "FAV_", marks), marks);
    Changes.prefix(Collections.singletonList(plain), "FAV_", marks);
    Changes removed = Changes.prefix(Arrays.asList(named, has), "FAV_", marks);
    ok(list(dir).equals("a.jpg b.jpg") && removed.steps.size() == 6 && marks.has(plain), "prefix: all have it, so removed");
  }

  static void rate(File root) throws Exception {
    File    dir   = new File(root, "rate"), photo = put(dir, "a.png"), gone = new File(dir, "gone.png");
    Memory  marks = new Memory();
    Changes rated = Changes.rate(Arrays.asList(gone, photo), 4, marks);
    ok(rated.rated.equals(Collections.singleton(photo)) && rated.problem() != null, "rate: one missing photo does not stop the rest");
    ok(rated.companions.get(photo).equals(" + xmp") && Rating.read(new Sorter.Dir(dir), photo) == 4, "rate: 4 stars in a new .xmp");
    Changes again = Changes.rate(Collections.singletonList(photo), 4, marks);
    ok(again.rated.contains(photo) && again.steps.isEmpty(), "rate: same rating leaves nothing to undo");
    undo(rated, marks);
    ok(list(dir).equals("a.png"), "rate: undone");
  }

  static void copies(File root) throws Exception {
    File dir  = new File(root, "copies"), bin = new File(root, "bin2");
    File best = put(new File(dir, "1"), "a.jpg"), second = put(new File(dir, "2"), "a.jpg"), third = put(new File(dir, "3"), "a.jpg");
    List<List<Duplicates.Copy>> sets = Duplicates.find(Sorter.photosIn(dir, Collections.emptyList()), Collections.emptyList(),
        () -> false, percent -> {
        });
    Files.write(second.toPath(), "changed".getBytes());
    Changes trashed = Changes.trashCopies(sets, bin, NOW, new Memory());
    ok(best.exists() && second.exists() && !third.exists() && trashed.steps.size() == 3 && trashed.problem() != null,
        "copies: one that changed is left alone, the other is trashed");
    undo(trashed, new Memory());
    ok(third.exists(), "copies: undone");
  }

  public static void main(String[] args) throws Exception {
    File root = Files.createTempDirectory(Paths.get(args[0]), "c").toFile();
    keep(root);
    move(root);
    trash(root);
    prefix(root);
    rate(root);
    copies(root);
  }
}
