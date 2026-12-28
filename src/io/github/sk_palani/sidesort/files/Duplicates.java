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
    for (File f : photos) {
      if (stop.getAsBoolean()) return null;
      try {
        bySize.computeIfAbsent(Rating.pictureSize(f), k -> new ArrayList<>()).add(f);
      } catch (IOException e) { /* unreadable: never a duplicate */ }
    }
    int todo = 0, done = 0;
    for (List<File> l : bySize.values()) if (l.size() > 1) todo += l.size();
    Map<File, Sorter.Dir> dirs = new HashMap<>();
    List<List<Copy>>      out  = new ArrayList<>();
    for (List<File> l : bySize.values()) {
      if (l.size() < 2) continue;
      Map<String, List<Copy>> same = new LinkedHashMap<>();
      for (File f : l) {
        if (stop.getAsBoolean()) return null;
        try {
          same.computeIfAbsent(Rating.pictureKey(f), k -> new ArrayList<>())
              .add(new Copy(f, dirs.computeIfAbsent(f.getParentFile(), Sorter.Dir::new)));
        } catch (IOException e) { /* unreadable: never a duplicate */ }
        progress.accept(100 * ++done / todo);
      }
      for (List<Copy> s : same.values())
        if (s.size() > 1) {
          Collections.sort(s, (a, b) -> {
            int c = Integer.compare(b.rating, a.rating);
            if (c == 0) c = Boolean.compare(b.notes, a.notes);
            if (c == 0) c = Boolean.compare(in(b.file, sorted), in(a.file, sorted)); // already sorted wins
            if (c == 0) c = Long.compare(a.date, b.date);
            if (c == 0) c = Integer.compare(a.file.getPath().length(), b.file.getPath().length());
            return c != 0 ? c : a.file.compareTo(b.file);
          });
          s.get(0).keep = true;
          out.add(s);
        }
    }
    return out;
  }

  private static boolean in(File f, List<File> dirs) {
    for (File d : dirs) if (Sorter.inside(f, d)) return true;
    return false;
  }

  /**
   * Moves the copies not marked "keep" to the trash. Just before each move it checks again that a kept copy is there and
   * identical. Another file of the same name is left alone, as it may exist only once; an .xmp or .txt goes along only if
   * it can belong to nothing else. Returns the moves for each photo.
   */
  public static List<List<File[]>> trash(List<Copy> set, File trashDir, long now) throws IOException {
    List<List<File[]>> out = new ArrayList<>();
    for (Copy c : set) {
      if (c.keep) continue;
      String  key  = Rating.pictureKey(c.file);
      boolean safe = false;
      for (Copy k : set)
        safe |= k.keep && !k.file.equals(c.file) && k.file.isFile() && Rating.pictureKey(k.file).equals(key);
      if (!safe)
        throw new IOException("The copy to keep has changed, so " + c.file.getName() + " was left alone");
      Sorter.Dir  d      = new Sorter.Dir(c.file.getParentFile());
      Set<String> others = new HashSet<>(d.group(Sorter.stem(c.file.getName())));
      others.remove(c.file.getName());
      for (String n : others) {
        String l = n.toLowerCase(Locale.ROOT);
        if (!l.endsWith(".xmp") && !l.endsWith(".txt")) {
          d = Sorter.Dir.only(c.file);
          break;
        }
      }
      out.add(Sorter.trash(d, c.file, trashDir, now));
    }
    return out;
  }

  public static final class Copy {
    public final File    file;
    public final int     rating;
    public final boolean notes; // has an .xmp file
    public final long    date;
    public       boolean keep;

    public Copy(File f, Sorter.Dir d) {
      file   = f;
      rating = Rating.read(d, f);
      notes  = !Rating.sidecars(d, f).isEmpty();
      date   = f.lastModified();
    }
  }
}
