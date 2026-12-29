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
   * For undo: three texts for each photo, what was done, where it was and where it is now. For a photo that was kept
   * before, the last one is its earlier mark; for a rating, the rating before.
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

  // ---- Actions ----

  public static Changes keep(List<File> photos, Marks marks) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    Map<File, Kept>       kept    = new HashMap<>();
    Map<String, String>   before  = new HashMap<>();
    changes.each(photos, KEEP, photo -> {
      Kept known = keptIn(photo.getParentFile(), kept, marks);
      before.put(photo.getPath(), known.get(photo));
      known.add(dirOf(photo, dirs), photo);
      return Collections.singletonList(new File[]{photo, photo});
    });
    for (int index = 0; index < changes.steps.size(); index += 3) { // undo puts back the mark of a photo kept earlier
      String mark = before.get(changes.steps.get(index + 1));
      if (mark != null) changes.steps.set(index + 2, mark);
    }
    save(kept, marks);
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
    final boolean         add     = missing;
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    Map<File, Kept>       kept    = new HashMap<>();
    changes.each(photos, MOVE, photo -> {
      List<File[]> pairs = Sorter.setPrefix(dirOf(photo, dirs), photo, prefix, add);
      keptIn(photo.getParentFile(), kept, marks).rename(pairs);
      return pairs;
    });
    save(kept, marks);
    return changes;
  }

  /**
   * Rates photos. Kept ones stay kept, although the files are different now.
   */
  public static Changes rate(List<File> photos, int stars, Marks marks) {
    Changes               changes = new Changes();
    Map<File, Sorter.Dir> dirs    = new HashMap<>();
    Map<File, Kept>       kept    = new HashMap<>();
    for (File photo : photos)
      try {
        Sorter.Dir dir   = dirOf(photo, dirs);
        Kept       known = keptIn(photo.getParentFile(), kept, marks);
        List<File> still = known.together(dir, photo);
        String     note  = Rating.write(dir, photo, stars);
        changes.rated.add(photo);
        if (note == null) continue;
        known.again(dir, still);
        Collections.addAll(changes.steps, RATE, photo.getPath(), note);
        changes.moved.add(new File[]{photo, photo});
        changes.companions.put(photo, dir.extras(photo));
      } catch (IOException | RuntimeException exception) {
        changes.fail(exception);
      }
    save(kept, marks);
    return changes;
  }

  /**
   * Trashes the copies not marked "keep". Each is checked by itself, so one that changed does not hold up the others.
   */
  public static Changes trashCopies(List<List<Duplicates.Copy>> sets, File trashDir, long now, Marks marks) {
    Changes changes = new Changes();
    for (List<Duplicates.Copy> set : sets)
      for (Duplicates.Copy copy : set)
        if (!copy.keep) changes.trashCopy(copy, set, trashDir, now, marks);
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

  private static Kept keptIn(File dir, Map<File, Kept> kept, Marks marks) {
    return kept.computeIfAbsent(dir, key -> new Kept(marks.get(key)));
  }

  private static void save(Map<File, Kept> kept, Marks marks) {
    kept.forEach((dir, known) -> marks.put(dir, known.all()));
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

  private void trashCopy(Duplicates.Copy copy, List<Duplicates.Copy> set, File trashDir, long now, Marks marks) {
    List<Duplicates.Copy> one = new ArrayList<>(); // this copy and the kept ones
    for (Duplicates.Copy other : set) if (other.keep || other == copy) one.add(other);
    File        dir   = copy.file.getParentFile();
    Set<String> saved = marks.get(dir);
    Kept        kept  = new Kept(saved);
    try {
      List<File> still = saved.isEmpty() ? Collections.emptyList() : kept.together(new Sorter.Dir(dir), copy.file);
      for (List<File[]> pairs : Duplicates.trash(one, trashDir, now)) add(TRASH, pairs.get(0)[0], pairs);
      if (still.isEmpty()) return;
      kept.again(new Sorter.Dir(dir), still); // a photo of the same name stays kept, although it has one companion less
      marks.put(dir, kept.all());
    } catch (IOException | RuntimeException exception) {
      fail(exception);
    }
  }

  private void takeBack(String kind, File was, String now, Map<File, Sorter.Dir> dirs, Marks marks) throws IOException {
    File       dir   = was.getParentFile();
    Kept       kept  = new Kept(marks.get(dir));
    List<File> still = kind.equals(KEEP) ? Collections.emptyList() : kept.together(dirOf(was, dirs), was);
    File       back  = was;
    if (kind.equals(KEEP)) kept.set(was, now.equals(was.getPath()) ? null : now);
    else if (kind.equals(RATE)) {
      Rating.undo(dirOf(was, dirs), was, now);
      moved.add(new File[]{was, was});
    } else {
      File         photo = new File(now);
      List<File[]> pairs = kind.equals(TRASH) ? Sorter.restore(photo)
          : Sorter.putBack(dirOf(photo, dirs), photo, dirOf(was, dirs), Sorter.stem(was.getName()));
      if (kind.equals(TRASH)) for (File[] pair : pairs) dirOf(was, dirs).add(pair[1].getName());
      kept.rename(pairs);
      moved.addAll(pairs);
      back = pairs.get(0)[1];
    }
    kept.again(dirOf(was, dirs), still);
    marks.put(dir, kept.all());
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
