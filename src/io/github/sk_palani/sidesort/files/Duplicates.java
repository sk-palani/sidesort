package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Finds photos that are exactly the same picture. Only the star rating inside a JPEG may differ.
 */
public final class Duplicates {
  private Duplicates() {
  }

  /**
   * Sets of identical photos, the one to keep first. Null if stopped. Only files of equal size are read in full.
   */
  public static List<List<Copy>> find(List<File> photos, List<File> sorted, BooleanSupplier stop, IntConsumer progress) {
    Collection<List<File>> sameSizes = bySize(photos, stop);
    if (sameSizes == null) return null;
    int todo = 0;
    for (List<File> sameSize : sameSizes) todo += sameSize.size();
    final int             total = todo;
    final int[]           done  = {0};
    Map<File, Sorter.Dir> dirs  = new HashMap<>();
    List<List<Copy>>      out   = new ArrayList<>();
    for (List<File> sameSize : sameSizes) {
      Collection<List<Copy>> sets = byPicture(sameSize, dirs, stop, () -> progress.accept(100 * ++done[0] / total));
      if (sets == null) return null;
      for (List<Copy> set : sets) {
        Collections.sort(set, (first, second) -> compare(first, second, sorted));
        set.get(0).keep = true;
        out.add(set);
      }
    }
    return out;
  }

  /**
   * Photos that share their size with another one. Null if stopped.
   */
  private static Collection<List<File>> bySize(List<File> photos, BooleanSupplier stop) {
    Map<Long, List<File>> sizes = new LinkedHashMap<>();
    for (File photo : photos) {
      if (stop.getAsBoolean()) return null;
      try {
        sizes.computeIfAbsent(Rating.pictureSize(photo), size -> new ArrayList<>()).add(photo);
      } catch (IOException exception) { /* unreadable: never a duplicate */ }
    }
    sizes.values().removeIf(sameSize -> sameSize.size() < 2);
    return sizes.values();
  }

  /**
   * Sets of the same picture among photos of one size. Null if stopped.
   */
  private static Collection<List<Copy>> byPicture(List<File> sameSize, Map<File, Sorter.Dir> dirs, BooleanSupplier stop, Runnable next) {
    Map<String, List<Copy>> pictures = new LinkedHashMap<>();
    for (File photo : sameSize) {
      if (stop.getAsBoolean()) return null;
      try {
        pictures.computeIfAbsent(Rating.pictureKey(photo), key -> new ArrayList<>())
            .add(new Copy(photo, dirs.computeIfAbsent(photo.getParentFile(), Sorter.Dir::new)));
      } catch (IOException exception) { /* unreadable: never a duplicate */ }
      next.run();
    }
    pictures.values().removeIf(set -> set.size() < 2);
    return pictures.values();
  }

  /**
   * The best one to keep comes first: rated, with an .xmp file, already sorted, oldest, shortest path.
   */
  private static int compare(Copy first, Copy second, List<File> sorted) {
    int result = Integer.compare(second.rating, first.rating);
    if (result == 0) result = Boolean.compare(second.notes, first.notes);
    if (result == 0) result = Boolean.compare(in(second.file, sorted), in(first.file, sorted));
    if (result == 0) result = Long.compare(first.date, second.date);
    if (result == 0) result = Integer.compare(first.file.getPath().length(), second.file.getPath().length());
    return result != 0 ? result : first.file.compareTo(second.file);
  }

  private static boolean in(File file, List<File> dirs) {
    for (File dir : dirs) if (Sorter.inside(file, dir)) return true;
    return false;
  }

  /**
   * Moves the copies not marked "keep" to the trash. Just before each move it checks again that a kept copy is there and
   * identical. Another file of the same name is left alone, as it may exist only once; an .xmp or .txt goes along only if
   * it can belong to nothing else. Returns the moves for each photo.
   */
  public static List<List<File[]>> trash(List<Copy> set, File trashDir, long now) throws IOException {
    List<List<File[]>> out = new ArrayList<>();
    for (Copy copy : set) {
      if (copy.keep) continue;
      if (!staysElsewhere(copy, set))
        throw new IOException("The copy to keep has changed, so " + copy.file.getName() + " was left alone");
      out.add(Sorter.trash(companions(copy.file), copy.file, trashDir, now));
    }
    return out;
  }

  /**
   * Reads the files again: true only if an identical copy is being kept.
   */
  private static boolean staysElsewhere(Copy copy, List<Copy> set) throws IOException {
    String key = Rating.pictureKey(copy.file);
    for (Copy other : set)
      if (other.keep && !other.file.equals(copy.file) && other.file.isFile() && Rating.pictureKey(other.file).equals(key))
        return true;
    return false;
  }

  /**
   * What goes along to the trash: the .xmp and .txt, or nothing if any other file has the same name.
   */
  private static Sorter.Dir companions(File photo) {
    Sorter.Dir names = new Sorter.Dir(photo.getParentFile());
    for (String name : names.group(Sorter.stem(photo.getName()))) {
      String lower = name.toLowerCase(Locale.ROOT);
      if (!name.equals(photo.getName()) && !lower.endsWith(".xmp") && !lower.endsWith(".txt"))
        return Sorter.Dir.only(photo);
    }
    return names;
  }

  public static final class Copy {
    public final File    file;
    public final int     rating;
    public final boolean notes; // has an .xmp file
    public final long    date;
    public       boolean keep;

    public Copy(File photo, Sorter.Dir dir) {
      file   = photo;
      rating = Rating.read(dir, photo);
      notes  = !Rating.sidecars(dir, photo).isEmpty();
      date   = photo.lastModified();
    }
  }
}
