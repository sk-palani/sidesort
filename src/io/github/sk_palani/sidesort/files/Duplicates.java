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
    Map<Long, List<File>> bySize = new LinkedHashMap<>();
    for (File photo : photos) {
      if (stop.getAsBoolean()) return null;
      try {
        bySize.computeIfAbsent(Rating.pictureSize(photo), size -> new ArrayList<>()).add(photo);
      } catch (IOException exception) { /* unreadable: never a duplicate */ }
    }
    int todo = 0, done = 0;
    for (List<File> sameSize : bySize.values()) if (sameSize.size() > 1) todo += sameSize.size();
    Map<File, Sorter.Dir> dirs = new HashMap<>();
    List<List<Copy>>      out  = new ArrayList<>();
    for (List<File> sameSize : bySize.values()) {
      if (sameSize.size() < 2) continue;
      Map<String, List<Copy>> same = new LinkedHashMap<>();
      for (File photo : sameSize) {
        if (stop.getAsBoolean()) return null;
        try {
          same.computeIfAbsent(Rating.pictureKey(photo), key -> new ArrayList<>())
              .add(new Copy(photo, dirs.computeIfAbsent(photo.getParentFile(), Sorter.Dir::new)));
        } catch (IOException exception) { /* unreadable: never a duplicate */ }
        progress.accept(100 * ++done / todo);
      }
      for (List<Copy> set : same.values())
        if (set.size() > 1) {
          Collections.sort(set, (first, second) -> {
            int result = Integer.compare(second.rating, first.rating);
            if (result == 0) result = Boolean.compare(second.notes, first.notes);
            if (result == 0) result = Boolean.compare(in(second.file, sorted), in(first.file, sorted)); // already sorted wins
            if (result == 0) result = Long.compare(first.date, second.date);
            if (result == 0) result = Integer.compare(first.file.getPath().length(), second.file.getPath().length());
            return result != 0 ? result : first.file.compareTo(second.file);
          });
          set.get(0).keep = true;
          out.add(set);
        }
    }
    return out;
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
      String  key  = Rating.pictureKey(copy.file);
      boolean safe = false;
      for (Copy other : set)
        safe |= other.keep && !other.file.equals(copy.file) && other.file.isFile() && Rating.pictureKey(other.file).equals(key);
      if (!safe)
        throw new IOException("The copy to keep has changed, so " + copy.file.getName() + " was left alone");
      Sorter.Dir  names  = new Sorter.Dir(copy.file.getParentFile());
      Set<String> others = new HashSet<>(names.group(Sorter.stem(copy.file.getName())));
      others.remove(copy.file.getName());
      for (String name : others) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xmp") && !lower.endsWith(".txt")) {
          names = Sorter.Dir.only(copy.file);
          break;
        }
      }
      out.add(Sorter.trash(names, copy.file, trashDir, now));
    }
    return out;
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
