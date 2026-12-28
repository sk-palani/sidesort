package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DuplicatesTest {
  static int run = 0;

  static void ok(boolean b, String s) {
    if (!b) throw new AssertionError(s);
    System.out.println("ok  " + s);
  }

  static File cp(File a, File dir, String n, long t) throws Exception {
    dir.mkdirs();
    File f = new File(dir, n);
    Files.write(f.toPath(), Files.readAllBytes(a.toPath()));
    f.setLastModified(t);
    return f;
  }

  static List<List<Duplicates.Copy>> find(File d, File... sorted) {
    return Duplicates.find(Sorter.photosIn(d, Collections.emptyList()), Arrays.asList(sorted), () -> false, p -> {
    });
  }

  static String wr(File f, int n) throws Exception {
    return Rating.write(new Sorter.Dir(f.getParentFile()), f, n);
  }

  public static void main(String[] a) throws Exception {
    File   pics = new File(a[0]), w = new File(pics, "w"), tr = new File(pics, "trash");
    long   now  = 1800000000000L;
    File   src  = new File(pics, "plain.jpg");
    File   d    = new File(w, "1");
    File   x    = cp(src, d, "x.jpg", 5000), y = cp(src, new File(d, "sub"), "y.jpg", 3000), z = cp(src, d, "z.jpg", 9000);
    byte[] b    = Files.readAllBytes(src.toPath());
    b[b.length / 2] ^= 1;
    Files.write(new File(d, "near.jpg").toPath(), b);
    cp(new File(pics, "p.png"), d, "p.png", 1);
    new File(d, "empty1.jpg").createNewFile();
    new File(d, "empty2.jpg").createNewFile();
    List<List<Duplicates.Copy>> r = find(d);
    ok(r.size() == 1 && r.get(0).size() == 3, "3 copies found; one changed bit is not a copy; empty files ignored");
    ok(r.get(0).get(0).file.equals(y) && r.get(0).get(0).keep && !r.get(0).get(1).keep, "oldest is kept");
    wr(z, 4);
    r = find(d);
    ok(r.get(0).size() == 3 && r.get(0).get(0).file.equals(z), "different rating is still a copy; the rated one is kept");
    wr(x, 2);
    wr(x, 0);
    r = find(d);
    ok(r.get(0).size() == 3, "a rating set and cleared is still a copy");
    ok(find(new File(w, "1"), new File(d, "sub")).get(0).get(0).file.equals(z), "a rating wins over an already sorted copy");
    for (String n : new String[]{"xmp.jpg", "rated.jpg", "mpf.jpg", "exif.jpg", "trailer.jpg"}) {
      File e = new File(w, "k" + n);
      File p = cp(new File(pics, n), e, "p.jpg", 1), q = cp(new File(pics, n), e, "q.jpg", 2);
      wr(q, 5);
      ok(find(e).size() == 1, n + ": copy with another rating found");
    }
    File   e  = new File(w, "caption");
    File   p  = cp(new File(pics, "xmp.jpg"), e, "p.jpg", 1), q = cp(new File(pics, "xmp.jpg"), e, "q.jpg", 1);
    byte[] c  = Files.readAllBytes(q.toPath());
    String s  = new String(c, StandardCharsets.ISO_8859_1);
    int    at = s.indexOf("image/jpeg");
    c[at] = 'I';
    Files.write(q.toPath(), c);
    ok(find(e).isEmpty(), "other information inside differs: not a copy");

    int moved = 0;
    for (List<File[]> m : Duplicates.trash(find(d).get(0), tr, now)) moved += m.size();
    ok(moved == 2 && z.exists() && !x.exists() && !y.exists() && find(d).isEmpty(), "copies trashed, rated one stays");
    List<File> t = Sorter.trashed(tr);
    for (File f : t) Sorter.restore(f);
    ok(x.exists() && y.exists(), "restored");

    File g   = new File(w, "names");
    File jpg = cp(src, g, "I.jpg", 1), jpeg = cp(src, g, "I.jpeg", 2);
    cp(src, g, "I.xmp", 2);
    Duplicates.trash(find(g).get(0), tr, now);
    ok(jpg.exists() && !jpeg.exists() && new File(g, "I.xmp").exists(), "I.jpeg trashed, I.jpg and its xmp stay");
    for (File q2 : Sorter.trashed(tr)) if (q2.getName().equals("I.jpeg")) Sorter.restore(q2);
    ok(jpeg.exists() && jpg.exists() && g.list().length == 3, "I.jpeg restored under its own name beside I.jpg");
    File h = new File(w, "raw");
    cp(src, new File(h, "a"), "R.jpg", 1);
    File r2 = cp(src, new File(h, "b"), "R.jpg", 2), dng = cp(src, new File(h, "b"), "R.dng", 2);
    Duplicates.trash(find(h).get(0), tr, now);
    ok(!r2.exists() && dng.exists(), "a raw file that exists once is never taken along");
    File i = new File(w, "side");
    cp(src, new File(i, "a"), "S.jpg", 1);
    File s2 = cp(src, new File(i, "b"), "S.jpg", 2);
    Files.write(new File(i, "b/S.txt").toPath(), new byte[]{65});
    Duplicates.trash(find(i).get(0), tr, now);
    ok(!s2.exists() && !new File(i, "b/S.txt").exists(), "its own txt goes along");
    File k  = new File(w, "race");
    File k1 = cp(src, k, "1.jpg", 1), k2 = cp(src, k, "2.jpg", 2);
    r = find(k);
    Files.write(k1.toPath(), b);
    try {
      Duplicates.trash(r.get(0), tr, now);
      ok(false, "race");
    } catch (java.io.IOException ex) {
      ok(k2.exists(), "kept copy changed meanwhile: nothing trashed");
    }
    k1.delete();
    try {
      Duplicates.trash(r.get(0), tr, now);
      ok(false, "race");
    } catch (java.io.IOException ex) {
      ok(k2.exists(), "kept copy gone meanwhile: nothing trashed");
    }
    ok(Duplicates.find(Sorter.photosIn(w, Collections.emptyList()), Collections.emptyList(), () -> ++run > 3, v -> {
    }) == null, "can be stopped");
  }
}
