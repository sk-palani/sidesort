package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * What one action did to a group of photos, and how to undo it. A photo that fails is skipped; the others still go on.
 */
public final class Changes {
  private static final String KEEP = "keep", TRASH = "trash", MOVE = "move", RATE = "rate";

  /**
   * For undo: three texts for each photo, what was done, where it was and where it is now.
   */
  public final List<String>      steps      = new ArrayList<>();
  /**
   * Every file changed as {was, now}, companions included.
   */
  public final List<File[]>      moved      = new ArrayList<>();
  /**
   * Photos that now have the wanted rating, and the companions of those where it changed.
   */
  public final Set<File>         rated      = new HashSet<>();
  public final Map<File, String> companions = new HashMap<>();
  /**
   * The last photo put back by undo, or null.
   */
  public       File              putBack;
  public       String            error;
  private      int               failed;

  private Changes() {
  }

  /**
   * Recognises a kept photo by name and date, so a new photo that reuses a name is still shown.
   */
  public static String mark(File photo) {
    return mark(photo.getName(), photo);
  }

  private static String mark(String name, File dated) {
    return name + "/" + dated.lastModified();
  }

  // ---- Actions ----

  public static Changes keep(List<File> photos, Marks marks) {
    Changes                changes = new Changes();
    Map<File, Set<String>> kept    = new HashMap<>();
    changes.each(photos, KEEP, photo -> {
      marksOf(photo.getParentFile(), kept, marks).add(mark(photo));
      return Collections.singletonList(new File[]{photo, photo});
    });
    kept.forEach(marks::put);
    return changes;
  }

  public static Changes trash(List<File> photos, File trashDir, long now) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    changes.each(photos, TRASH, photo -> Sorter.trash(dirOf(photo, dirs), photo, trashDir, now));
    return changes;
  }

  /**
   * Moves photos below "from" to the same place in the tree below "to".
   */
  public static Changes move(List<File> photos, File from, File to) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    changes.each(photos, MOVE, photo -> Sorter.move(dirOf(photo, dirs), photo,
        dirs.computeIfAbsent(Sorter.sameTree(photo, from, to), Sorter.Dir::new), Sorter.stem(photo.getName())));
    return changes;
  }

  /**
   * Removes the prefix if every photo has it; otherwise adds it to the rest. Kept photos stay kept under their new name.
   */
  public static Changes prefix(List<File> photos, String prefix, Marks marks) {
    boolean missing = false;
    for (File photo : photos) missing |= !Sorter.hasPrefix(photo, prefix);
    final boolean          add     = missing;
    Changes                changes = new Changes();
    Map<File, Sorter.Dir>  dirs    = new HashMap<>();
    Map<File, Set<String>> kept    = new HashMap<>();
    changes.each(photos, MOVE, photo -> {
      List<File[]> pairs = Sorter.setPrefix(dirOf(photo, dirs), photo, prefix, add);
      renameMarks(pairs, marksOf(photo.getParentFile(), kept, marks));
      return pairs;
    });
    kept.forEach(marks::put);
    return changes;
  }

  public static Changes rate(List<File> photos, int stars) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    for (File photo : photos)
      try {
        Sorter.Dir dir  = dirOf(photo, dirs);
        String     note = Rating.write(dir, photo, stars);
        changes.rated.add(photo);
        if (note == null) continue;
        Collections.addAll(changes.steps, RATE, photo.getPath(), note);
        changes.moved.add(new File[]{photo, photo});
        changes.companions.put(photo, dir.extras(photo));
      } catch (IOException | RuntimeException exception) {
        changes.fail(exception);
      }
    return changes;
  }

  /**
   * Trashes the copies not marked "keep". Each is checked by itself, so one that changed does not hold up the others.
   */
  public static Changes trashCopies(List<List<Duplicates.Copy>> sets, File trashDir, long now) {
    Changes changes = new Changes();
    for (List<Duplicates.Copy> set : sets)
      for (Duplicates.Copy copy : set)
        if (!copy.keep) changes.trashCopy(copy, set, trashDir, now);
    return changes;
  }

  /**
   * Takes back one action, the last photo first.
   */
  public static Changes undo(String[] steps, Marks marks) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    for (int index = steps.length - 3; index >= 0; index -= 3)
      try {
        changes.takeBack(steps[index], new File(steps[index + 1]), steps[index + 2], dirs, marks);
      } catch (IOException | RuntimeException exception) {
        changes.fail(exception);
      }
    return changes;
  }

  // ---- Steps ----

  private static Sorter.Dir dirOf(File photo, Map<File, Sorter.Dir> dirs) {
    return dirs.computeIfAbsent(photo.getParentFile(), Sorter.Dir::new);
  }

  private static Set<String> marksOf(File dir, Map<File, Set<String>> kept, Marks marks) {
    return kept.computeIfAbsent(dir, key -> new HashSet<>(marks.get(key)));
  }

  private static void renameMarks(List<File[]> pairs, Set<String> kept) {
    for (File[] pair : pairs) if (kept.remove(mark(pair[0].getName(), pair[1]))) kept.add(mark(pair[1]));
  }

  private void each(List<File> photos, String kind, Step step) {
    Set<File> done = new HashSet<>();
    for (File photo : photos)
      try {
        if (done.contains(photo)) continue; // already went along with a photo of the same name
        List<File[]> pairs = step.run(photo);
        if (pairs.isEmpty()) continue;
        for (File[] pair : pairs) done.add(pair[0]);
        add(kind, photo, pairs);
      } catch (IOException | RuntimeException exception) {
        fail(exception);
      }
  }

  private void add(String kind, File photo, List<File[]> pairs) {
    moved.addAll(pairs);
    Collections.addAll(steps, kind, photo.getPath(), pairs.get(0)[1].getPath());
  }

  private void fail(Exception exception) {
    failed++;
    error = exception.getMessage();
  }

  private void trashCopy(Duplicates.Copy copy, List<Duplicates.Copy> set, File trashDir, long now) {
    List<Duplicates.Copy> one = new ArrayList<>(); // this copy and the kept ones
    for (Duplicates.Copy other : set) if (other.keep || other == copy) one.add(other);
    try {
      for (List<File[]> pairs : Duplicates.trash(one, trashDir, now)) add(TRASH, pairs.get(0)[0], pairs);
    } catch (IOException | RuntimeException exception) {
      fail(exception);
    }
  }

  private void takeBack(String kind, File was, String now, Map<File, Sorter.Dir> dirs, Marks marks) throws IOException {
    File        dir  = was.getParentFile();
    Set<String> kept = new HashSet<>(marks.get(dir));
    File        back = was;
    if (kind.equals(KEEP)) kept.remove(mark(was));
    else if (kind.equals(RATE)) {
      Rating.undo(dirOf(was, dirs), was, now);
      moved.add(new File[]{was, was});
    } else {
      File         photo = new File(now);
      List<File[]> pairs = kind.equals(TRASH) ? Sorter.restore(photo)
          : Sorter.putBack(dirOf(photo, dirs), photo, dirOf(was, dirs), Sorter.stem(was.getName()));
      renameMarks(pairs, kept);
      moved.addAll(pairs);
      back = pairs.get(0)[1];
    }
    marks.put(dir, kept);
    putBack = back;
  }

  /**
   * What to tell the user, or null if everything went well.
   */
  public String problem() {
    return failed == 0 ? null : failed == 1 ? error : failed + " photos were not changed: " + error;
  }

  /**
   * Remembers which photos were kept, for each folder.
   */
  public interface Marks {
    Set<String> get(File dir);

    void put(File dir, Set<String> marks);
  }

  private interface Step {
    List<File[]> run(File photo) throws IOException;
  }
}
