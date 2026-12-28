package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * File handling only, with no Android classes, so it can be tested on a computer. Never overwrites; deletes only from the trash.
 */
public final class Sorter {
  public static final int NEWEST = 0, OLDEST = 1, NAME = 2, FOLDER = 3;
  static final         int    DEPTH    = 12;
  static final         String ORIGIN   = ".origin"; // hidden, so it can never clash with a companion file
  static final         long   KEEP_MS  = 30L * 24 * 60 * 60 * 1000;
  private static final long   DAY      = 24L * 60 * 60 * 1000;
  /**
   * 1 January 2026. An earlier clock reading means the tablet did not know the date.
   */
  private static final long   CLOCK_OK = 1767225600000L;

  private Sorter() {
  }

  static boolean isPhoto(File f) {
    String n = f.getName().toLowerCase(Locale.ROOT);
    if (n.startsWith(".")) return false;
    for (String e : new String[]{".jpg", ".jpeg", ".png", ".webp", ".heic", ".heif", ".gif", ".bmp"})
      if (n.endsWith(e)) return true;
    return false;
  }

  /**
   * Photos in a folder and all its subfolders, one folder at a time, oldest first in each.
   */
  static List<File> photosIn(File dir, List<File> skip) {
    return photosIn(dir, skip, true);
  }

  /**
   * The same, or only the photos directly in the folder.
   */
  public static List<File> photosIn(File dir, List<File> skip, boolean subfolders) {
    List<File> out = new ArrayList<>();
    addPhotos(dir, skip, subfolders ? DEPTH : 0, out);
    return out;
  }

  /**
   * Puts photos from photosIn in the chosen order, across all folders. FOLDER leaves them one folder at a time.
   */
  public static void sort(List<File> photos, int order) {
    if (order == FOLDER) return;
    final Map<File, Long> time = new HashMap<>(); // read once, so a date that changes meanwhile can't upset the sorting
    if (order != NAME) for (File f : photos) time.put(f, f.lastModified());
    Collections.sort(photos, (a, b) -> {
      int c = order == NAME ? 0 : order == OLDEST ? Long.compare(time.get(a), time.get(b)) : Long.compare(time.get(b), time.get(a));
      if (c == 0) c = a.getName().compareToIgnoreCase(b.getName());
      return c != 0 ? c : a.compareTo(b);
    });
  }

  // ---- Companion files: same name, different extension (IMG_1.jpg with IMG_1.xmp or IMG_1.jpg.xmp) ----

  private static void addPhotos(File dir, List<File> skip, int depth, List<File> out) {
    File[] all = depth < 0 || skip.contains(dir) ? null : dir.listFiles();
    if (all == null) return;
    List<File>            here = new ArrayList<>(), subs = new ArrayList<>();
    final Map<File, Long> time = new HashMap<>();
    for (File f : all) {
      if (f.getName().startsWith(".")) continue;
      if (f.isDirectory()) subs.add(f);
      else if (isPhoto(f)) {
        here.add(f);
        time.put(f, f.lastModified());
      }
    }
    Collections.sort(here, (a, b) -> {
      int c = Long.compare(time.get(a), time.get(b));
      return c != 0 ? c : a.getName().compareTo(b.getName());
    });
    Collections.sort(subs);
    out.addAll(here);
    for (File d : subs) addPhotos(d, skip, depth - 1, out);
  }

  /**
   * True if f is dir itself or anywhere below it.
   */
  public static boolean inside(File f, File dir) {
    return f.equals(dir) || f.getPath().startsWith(dir.getPath() + "/");
  }

  /**
   * Where a photo goes: the same place in the tree under "to" as it has under "from".
   */
  public static File sameTree(File photo, File from, File to) {
    String parent = photo.getParent(), base = from.getPath();
    return parent.equals(base) ? to : new File(to, parent.substring(base.length() + 1));
  }

  /**
   * Finds folders holding photos, leaving out hidden folders, app data and the two result folders.
   */
  static void findFolders(File dir, List<File> skip, int depth, Map<File, Integer> out) {
    if (depth < 0 || skip.contains(dir)) return;
    File[] all = dir.listFiles();
    if (all == null) return;
    int n = 0;
    for (File f : all) {
      if (f.getName().startsWith(".")) continue;
      if (f.isDirectory()) findFolders(f, skip, depth - 1, out);
      else if (isPhoto(f)) n++;
    }
    if (n > 0) out.put(dir, n);
  }

  public static String stem(String name) {
    int dot = name.lastIndexOf('.');
    return dot > 0 ? name.substring(0, dot) : name;
  }

  /**
   * Moves a photo and its companions by renaming, so no file is ever rewritten. If the name is taken, the whole
   * group becomes "name (1)", so it stays together and never joins or overwrites files already there.
   * Either all of them move or none do. Returns {was, now} pairs, the photo first.
   */
  public static List<File[]> move(Dir from, File photo, Dir to, String newStem) throws IOException {
    return move(from, photo, to, newStem, false);
  }

  /**
   * Undo and restore: the original names are used if they are free, even beside other files of that name (B.jpeg by B.jpg).
   */
  public static List<File[]> putBack(Dir from, File photo, Dir to, String stem) throws IOException {
    return move(from, photo, to, stem, true);
  }

  // ---- Prefix ----

  private static List<File[]> move(Dir from, File photo, Dir to, String newStem, boolean back) throws IOException {
    if (!photo.isFile()) throw new IOException("The photo is no longer there");
    if (!to.dir.isDirectory() && !to.dir.mkdirs()) throw new IOException("Could not create " + to.dir.getName());
    String       old   = stem(photo.getName());
    List<String> names = new ArrayList<>();
    names.add(photo.getName());
    for (String n : from.group(old)) if (!names.contains(n) && new File(from.dir, n).isFile()) names.add(n);
    String free = newStem;
    for (int i = 1; back && i == 1 ? exists(to, free, old, names) : taken(to, free, old, names); i++)
         free = newStem + " (" + i + ")";

    List<File[]> done = new ArrayList<>();
    for (String n : names) {
      File a    = new File(from.dir, n), b = new File(to.dir, free + n.substring(old.length()));
      long size = a.length();
      if (!a.renameTo(b) || !b.isFile() || b.length() != size) {
        for (File[] d : done)
          if (!d[0].exists() && d[1].renameTo(d[0])) {
            to.remove(d[1].getName());
            from.add(d[0].getName());
          }
        throw new IOException("Could not move " + n);
      }
      done.add(new File[]{a, b});
      from.remove(n);
      to.add(b.getName());
    }
    return done;
  }

  private static boolean taken(Dir to, String stem, String old, List<String> names) {
    for (String n : to.group(stem)) if (new File(to.dir, n).isFile()) return true;
    return exists(to, stem, old, names);
  }

  private static boolean exists(Dir to, String stem, String old, List<String> names) {
    for (String n : names) if (new File(to.dir, stem + n.substring(old.length())).exists()) return true;
    return false;
  }

  // ---- Trash: one numbered folder per photo, holding it, its companions and a note of where they came from ----

  public static boolean validPrefix(String p) {
    return !p.isEmpty() && p.length() <= 40 && !p.startsWith(".") && !p.startsWith(" ") && !p.matches(".*[/\\\\:*?\"<>|\\p{Cntrl}].*");
  }

  public static boolean hasPrefix(File f, String prefix) {
    return stem(f.getName()).startsWith(prefix);
  }

  /**
   * Adds or removes the prefix on a photo and its companions. Returns nothing if there is nothing to change.
   */
  public static List<File[]> setPrefix(Dir dir, File f, String prefix, boolean on) throws IOException {
    if (hasPrefix(f, prefix) == on) return Collections.emptyList();
    String s = stem(f.getName()), to = on ? prefix + s : s.substring(prefix.length());
    if (to.isEmpty() || to.startsWith(".")) throw new IOException("Removing the prefix would leave no file name");
    return move(dir, f, dir, to);
  }

  public static List<File[]> trash(Dir from, File f, File trashDir, long now) throws IOException {
    if (!f.isFile()) throw new IOException("The photo is no longer there");
    if (!trashDir.isDirectory() && !trashDir.mkdirs()) throw new IOException("Could not create the trash folder");
    new File(trashDir, ".nomedia").createNewFile();
    File box = newBox(trashDir, now);
    if (!box.mkdir()) throw new IOException("Could not use the trash folder");
    File note = new File(box, ORIGIN);
    try {
      Files.write(note.toPath(), f.getPath().getBytes(StandardCharsets.UTF_8));
      return move(from, f, new Dir(box), stem(f.getName()));
    } catch (IOException e) {
      if (f.isFile()) {
        note.delete();
        box.delete();
      } // only our own note; the photo never left
      throw e;
    }
  }

  private static File newBox(File trashDir, long now) {
    while (new File(trashDir, Long.toString(now)).exists()) now++;
    return new File(trashDir, Long.toString(now));
  }

  private static File[] boxes(File trashDir) {
    File[] b = trashDir.listFiles(f -> f.isDirectory() && f.getName().matches("[0-9]{1,18}"));
    return b == null ? new File[0] : b;
  }

  private static File origin(File box) throws IOException {
    return new File(new String(Files.readAllBytes(new File(box, ORIGIN).toPath()), StandardCharsets.UTF_8));
  }

  private static File photoInBox(File box) {
    try {
      File p = new File(box, origin(box).getName());
      return p.isFile() ? p : null;
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * Photos in the trash, most recent first.
   */
  public static List<File> trashed(File trashDir) {
    List<File> out = new ArrayList<>();
    for (File b : boxes(trashDir)) {
      File p = photoInBox(b);
      if (p != null) out.add(p);
    }
    Collections.sort(out, (x, y) -> Long.compare(stamp(y), stamp(x)));
    return out;
  }

  private static long stamp(File trashedPhoto) {
    return Long.parseLong(trashedPhoto.getParentFile().getName());
  }

  public static int daysLeft(File trashedPhoto, long now) {
    return (int) Math.max(0, Math.min(30, (stamp(trashedPhoto) + KEEP_MS - now + DAY - 1) / DAY));
  }

  /**
   * Puts a photo and its companions back where they came from.
   */
  public static List<File[]> restore(File trashedPhoto) throws IOException {
    File box = trashedPhoto.getParentFile();
    if (!trashedPhoto.isFile()) throw new IOException("The photo is no longer in the trash");
    File         was  = origin(box);
    List<File[]> back = putBack(new Dir(box), trashedPhoto, new Dir(was.getParentFile()), stem(was.getName()));
    new File(box, ORIGIN).delete();
    box.delete();
    return back;
  }

  /**
   * Deletes one trashed photo and its companions for good. The only place in the app that deletes photos.
   */
  public static boolean deleteForever(File trashedPhoto, File trashDir) {
    File box = trashedPhoto.getParentFile();
    if (!trashDir.equals(box.getParentFile()) || !box.getName().matches("[0-9]{1,18}")) return false;
    File[] all = box.listFiles();
    if (all == null) return false;
    for (File f : all) if (!f.getName().equals(ORIGIN) && !f.delete()) return false;
    new File(box, ORIGIN).delete();
    return box.delete();
  }

  /**
   * Deletes photos trashed over 30 days ago. If the clock was wrong when one was trashed, its 30 days start now.
   */
  public static int purge(File trashDir, long now) {
    if (now < CLOCK_OK) return 0;
    int n = 0;
    for (File p : trashed(trashDir)) {
      long t = stamp(p);
      if (t < CLOCK_OK || t > now + DAY) p.getParentFile().renameTo(newBox(trashDir, now));
      else if (now - t > KEEP_MS && deleteForever(p, trashDir)) n++;
    }
    return n;
  }

  /**
   * The file names in one folder, grouped by stem. Read once, then kept up to date, so big batches stay quick.
   */
  public static final class Dir {
    final         File                     dir;
    private final Map<String, Set<String>> byStem = new HashMap<>();

    public Dir(File dir) {
      this.dir = dir;
      String[] all = dir.list();
      if (all != null) for (String n : all) add(n);
    }

    private Dir(File dir, String name) {
      this.dir = dir;
      add(name);
    }

    /**
     * A view that knows of one file only, for moving it without its companions.
     */
    static Dir only(File f) {
      return new Dir(f.getParentFile(), f.getName());
    }

    private static String key(String s) {
      return s.toLowerCase(Locale.ROOT);
    }

    void add(String n) {
      if (n.lastIndexOf('.') > 0) byStem.computeIfAbsent(key(stem(n)), k -> new TreeSet<>()).add(n);
    }

    void remove(String n) {
      Set<String> g = byStem.get(key(stem(n)));
      if (g != null) g.remove(n);
    }

    /**
     * Every file that belongs with this stem, including IMG_1.jpg.xmp for IMG_1.jpg.
     */
    Set<String> group(String stem) {
      Set<String> out = new LinkedHashSet<>();
      collect(stem, out);
      return out;
    }

    private void collect(String stem, Set<String> out) {
      for (String n : byStem.getOrDefault(key(stem), Collections.emptySet())) if (out.add(n)) collect(n, out);
    }

    /**
     * For display: " + xmp, txt", or nothing.
     */
    public String extras(File photo) {
      StringBuilder b = new StringBuilder();
      for (String n : group(stem(photo.getName())))
        if (!n.equals(photo.getName())) b.append(b.length() == 0 ? " + " : ", ").append(n.substring(n.lastIndexOf('.') + 1));
      return b.toString();
    }
  }
}
