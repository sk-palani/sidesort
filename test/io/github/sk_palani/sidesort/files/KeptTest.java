package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Noticing that a kept photo or its companions were changed by another program. args: a folder for temporary files.
 */
public class KeptTest {
  static void ok(boolean passed, String what) {
    ChangesTest.ok(passed, what);
  }

  static void change(File file, String text, long date) throws Exception {
    Files.write(file.toPath(), text.getBytes());
    file.setLastModified(date);
  }

  static Changes keep(ChangesTest.Memory marks, File... photos) {
    return Changes.keep(Arrays.asList(photos), marks);
  }

  static void outside(File root) throws Exception {
    File               dir   = new File(root, "outside"), photo = ChangesTest.put(dir, "a.jpg"), xmp = ChangesTest.put(dir, "a.xmp");
    File               text  = new File(dir, "a.jpg.txt");
    ChangesTest.Memory marks = new ChangesTest.Memory();
    ok(marks.state(photo) == null, "changed: never kept, so new");
    keep(marks, photo);
    ok(marks.has(photo), "changed: kept with its companion");
    ChangesTest.put(dir, "ab.xmp");
    ok(marks.has(photo), "changed: another photo's file does not count");
    change(xmp, "a.xmp", 9000);
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: companion with a new date");
    change(xmp, "longer text", 5000);
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: companion with the same date but another size");
    ChangesTest.undo(keep(marks, photo), marks);
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: undoing that Keep makes it changed again, not new");
    keep(marks, photo);
    ok(marks.has(photo) && marks.get(dir).size() == 1, "changed: keeping it again accepts the change");
    ChangesTest.put(dir, text.getName());
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: companion added");
    text.delete();
    ok(marks.has(photo), "changed: as it was before, so kept again");
    xmp.delete();
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: companion removed");
    keep(marks, photo);
    change(photo, "edited!", 5000);
    ok(marks.state(photo) == Kept.State.CHANGED, "changed: the photo itself, although its date is the same");
  }

  static void inside(File root) throws Exception {
    File               dir   = new File(root, "inside"), photo = ChangesTest.put(dir, "a.png"), twin = ChangesTest.put(dir, "a.gif");
    File               named = new File(dir, "FAV_a.png"), dirty = ChangesTest.put(dir, "b.png");
    ChangesTest.Memory marks = new ChangesTest.Memory();
    keep(marks, photo, twin, dirty);
    Changes rated = Changes.rate(Collections.singletonList(photo), 4, marks);
    ok(new File(dir, "a.xmp").exists() && marks.has(photo) && marks.has(twin),
        "own changes: a rating leaves both photos of that name kept");
    Changes more = Changes.rate(Collections.singletonList(photo), 5, marks);
    ok(marks.has(photo) && marks.has(twin), "own changes: another rating too");
    ChangesTest.undo(more, marks);
    ChangesTest.undo(rated, marks);
    ok(!new File(dir, "a.xmp").exists() && marks.has(photo) && marks.has(twin), "own changes: undoing the ratings too");
    ChangesTest.put(dir, "b.xmp");
    Changes.rate(Collections.singletonList(dirty), 3, marks);
    ok(marks.state(dirty) == Kept.State.CHANGED, "own changes: a rating does not hide an outside change");
    Changes.prefix(Arrays.asList(photo, dirty), "FAV_", marks);
    ok(marks.has(named) && marks.has(new File(dir, "FAV_a.gif")), "own changes: a prefix leaves both kept");
    ok(marks.state(new File(dir, "FAV_b.png")) == Kept.State.CHANGED, "own changes: a prefix does not hide an outside change");
    Changes trashed = Changes.trash(Collections.singletonList(named), new File(root, "bin"), ChangesTest.NOW);
    ChangesTest.undo(trashed, marks);
    ok(marks.has(named), "own changes: trashed and put back, still kept");
  }

  static void copies(File root) throws Exception {
    File               dir   = new File(root, "copies"), photo = ChangesTest.put(dir, "a.jpg"), other = ChangesTest.put(dir, "a.jpeg");
    ChangesTest.Memory marks = new ChangesTest.Memory();
    Files.copy(photo.toPath(), other.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    keep(marks, photo, other);
    List<List<Duplicates.Copy>> sets = Duplicates.find(Arrays.asList(photo, other), Collections.emptyList(), () -> false, percent -> {
    });
    Changes trashed = Changes.trashCopies(sets, new File(root, "bin2"), ChangesTest.NOW, marks);
    File    left    = photo.exists() ? photo : other;
    ok(photo.exists() != other.exists() && marks.has(left), "copies: the copy that stays is still kept");
    ChangesTest.undo(trashed, marks);
    ok(photo.exists() && other.exists() && marks.has(left), "copies: also after undo");
  }

  static void states(File root) throws Exception {
    File               dir   = new File(root, "states"), kept = ChangesTest.put(dir, "a.jpg"), dirty = ChangesTest.put(dir, "b.jpg");
    File               fresh = ChangesTest.put(dir, "c.jpg"), old = ChangesTest.put(dir, "d.jpg"), xmp = ChangesTest.put(dir, "d.xmp");
    ChangesTest.Memory marks = new ChangesTest.Memory();
    keep(marks, kept, dirty, ChangesTest.put(dir, "gone.jpg"));
    new File(dir, "gone.jpg").delete();
    ChangesTest.put(dir, "b.txt");
    Set<String> saved = new HashSet<>(marks.get(dir));
    saved.add("d.jpg/" + old.lastModified()); // as saved by 2.10.0 and older
    marks.put(dir, saved);
    List<File>            photos = Arrays.asList(kept, dirty, fresh, old);
    Map<File, Kept.State> states = Kept.states(photos, Sorter.Dir::new, marks);
    ok(states.get(kept) == Kept.State.KEPT && states.get(dirty) == Kept.State.CHANGED && !states.containsKey(fresh),
        "states: kept, changed and new");
    ok(states.get(old) == Kept.State.KEPT && marks.get(dir).size() == 3, "states: older marks still count, marks of missing photos go");
    change(xmp, "edited later", 9000);
    states = Kept.states(photos, Sorter.Dir::new, marks);
    ok(states.get(old) == Kept.State.CHANGED && states.get(dirty) == Kept.State.CHANGED,
        "states: later changes to them are noticed, and stay noticed");
  }

  public static void main(String[] args) throws Exception {
    File root = Files.createTempDirectory(Paths.get(args[0]), "k").toFile();
    outside(root);
    inside(root);
    copies(root);
    states(root);
  }
}
