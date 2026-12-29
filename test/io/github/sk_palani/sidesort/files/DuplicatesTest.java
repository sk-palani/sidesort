package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DuplicatesTest {
  static final long NOW = 1800000000000L;
  static int run = 0;
  // The tests run in order and share these files.
  static File pics, work, trash, src, dir;

  static void ok(boolean passed, String what) {
    if (!passed) throw new AssertionError(what);
    System.out.println("ok  " + what);
  }

  static File copy(File source, File dir, String name, long time) throws Exception {
    dir.mkdirs();
    File file = new File(dir, name);
    Files.write(file.toPath(), Files.readAllBytes(source.toPath()));
    file.setLastModified(time);
    return file;
  }

  static List<List<Duplicates.Copy>> find(File dir, File... sorted) {
    return Duplicates.find(Sorter.photosIn(dir, Collections.emptyList()), Arrays.asList(sorted), () -> false, percent -> {
    });
  }

  static String rate(File photo, int stars) throws Exception {
    return Rating.write(new Sorter.Dir(photo.getParentFile()), photo, stars);
  }

  static byte[] oneBitChanged() throws Exception {
    byte[] bytes = Files.readAllBytes(src.toPath());
    bytes[bytes.length / 2] ^= 1;
    return bytes;
  }

  static void finding() throws Exception {
    File   photoX  = copy(src, dir, "x.jpg", 5000),
        photoY = copy(src, new File(dir, "sub"), "y.jpg", 3000),
        photoZ = copy(src, dir, "z.jpg", 9000);
    Files.write(new File(dir, "near.jpg").toPath(), oneBitChanged());
    copy(new File(pics, "p.png"), dir, "p.png", 1);
    new File(dir, "empty1.jpg").createNewFile();
    new File(dir, "empty2.jpg").createNewFile();
    List<List<Duplicates.Copy>> sets = find(dir);
    ok(sets.size() == 1 && sets.get(0).size() == 3, "3 copies found; one changed bit is not a copy; empty files ignored");
    ok(sets.get(0).get(0).file.equals(photoY) && sets.get(0).get(0).keep && !sets.get(0).get(1).keep, "oldest is kept");
    rate(photoZ, 4);
    sets = find(dir);
    ok(sets.get(0).size() == 3 && sets.get(0).get(0).file.equals(photoZ), "different rating is still a copy; the rated one is kept");
    rate(photoX, 2);
    rate(photoX, 0);
    sets = find(dir);
    ok(sets.get(0).size() == 3, "a rating set and cleared is still a copy");
    ok(find(new File(work, "1"), new File(dir, "sub")).get(0).get(0).file.equals(photoZ), "a rating wins over an already sorted copy");
  }

  static void otherRatings() throws Exception {
    for (String name : new String[]{"xmp.jpg", "rated.jpg", "mpf.jpg", "exif.jpg", "trailer.jpg"}) {
      File ratedDir = new File(work, "k" + name);
      File first    = copy(new File(pics, name), ratedDir, "p.jpg", 1), second = copy(new File(pics, name), ratedDir, "q.jpg", 2);
      rate(second, 5);
      ok(find(ratedDir).size() == 1, name + ": copy with another rating found");
    }
  }

  static void otherInformation() throws Exception {
    File   captions = new File(work, "caption");
    File   original = copy(new File(pics, "xmp.jpg"), captions, "p.jpg", 1), edited = copy(new File(pics, "xmp.jpg"), captions, "q.jpg", 1);
    byte[] bytes    = Files.readAllBytes(edited.toPath());
    String text     = new String(bytes, StandardCharsets.ISO_8859_1);
    int    at       = text.indexOf("image/jpeg");
    bytes[at] = 'I';
    Files.write(edited.toPath(), bytes);
    ok(find(captions).isEmpty(), "other information inside differs: not a copy");
  }

  static void trashing() throws Exception {
    File photoX = new File(dir, "x.jpg"), photoY = new File(dir, "sub/y.jpg"), photoZ = new File(dir, "z.jpg");
    int  moved  = 0;
    for (List<File[]> pairs : Duplicates.trash(find(dir).get(0), trash, NOW)) moved += pairs.size();
    ok(moved == 2 && photoZ.exists() && !photoX.exists() && !photoY.exists() && find(dir).isEmpty(), "copies trashed, rated one stays");
    List<File> trashed = Sorter.trashed(trash);
    for (File file : trashed) Sorter.restore(file);
    ok(photoX.exists() && photoY.exists(), "restored");
  }

  static void sameNames() throws Exception {
    File sameNames = new File(work, "names");
    File jpg       = copy(src, sameNames, "I.jpg", 1), jpeg = copy(src, sameNames, "I.jpeg", 2);
    copy(src, sameNames, "I.xmp", 2);
    Duplicates.trash(find(sameNames).get(0), trash, NOW);
    ok(jpg.exists() && !jpeg.exists() && new File(sameNames, "I.xmp").exists(), "I.jpeg trashed, I.jpg and its xmp stay");
    for (File photo : Sorter.trashed(trash)) if (photo.getName().equals("I.jpeg")) Sorter.restore(photo);
    ok(jpeg.exists() && jpg.exists() && sameNames.list().length == 3, "I.jpeg restored under its own name beside I.jpg");
  }

  static void rawFile() throws Exception {
    File rawDir = new File(work, "raw");
    copy(src, new File(rawDir, "a"), "R.jpg", 1);
    File copy = copy(src, new File(rawDir, "b"), "R.jpg", 2), dng = copy(src, new File(rawDir, "b"), "R.dng", 2);
    Duplicates.trash(find(rawDir).get(0), trash, NOW);
    ok(!copy.exists() && dng.exists(), "a raw file that exists once is never taken along");
  }

  static void sideFile() throws Exception {
    File sideDir = new File(work, "side");
    copy(src, new File(sideDir, "a"), "S.jpg", 1);
    File sideCopy = copy(src, new File(sideDir, "b"), "S.jpg", 2);
    Files.write(new File(sideDir, "b/S.txt").toPath(), new byte[]{65});
    Duplicates.trash(find(sideDir).get(0), trash, NOW);
    ok(!sideCopy.exists() && !new File(sideDir, "b/S.txt").exists(), "its own txt goes along");
  }

  static void keptCopyChanged() throws Exception {
    File raceDir = new File(work, "race");
    File kept    = copy(src, raceDir, "1.jpg", 1), extra = copy(src, raceDir, "2.jpg", 2);
    List<List<Duplicates.Copy>> sets = find(raceDir);
    Files.write(kept.toPath(), oneBitChanged());
    try {
      Duplicates.trash(sets.get(0), trash, NOW);
      ok(false, "race");
    } catch (java.io.IOException exception) {
      ok(extra.exists(), "kept copy changed meanwhile: nothing trashed");
    }
    kept.delete();
    try {
      Duplicates.trash(sets.get(0), trash, NOW);
      ok(false, "race");
    } catch (java.io.IOException exception) {
      ok(extra.exists(), "kept copy gone meanwhile: nothing trashed");
    }
  }

  static void stopping() throws Exception {
    ok(Duplicates.find(Sorter.photosIn(work, Collections.emptyList()), Collections.emptyList(), () -> ++run > 3, percent -> {
    }) == null, "can be stopped");
  }

  public static void main(String[] args) throws Exception {
    pics  = new File(args[0]);
    work  = new File(pics, "w");
    trash = new File(pics, "trash");
    src   = new File(pics, "plain.jpg");
    dir   = new File(work, "1");
    finding();
    otherRatings();
    otherInformation();
    trashing();
    sameNames();
    rawFile();
    sideFile();
    keptCopyChanged();
    stopping();
  }
}
