package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

public class SorterTest {
  static void ok(boolean b, String s) {
    if (!b) throw new AssertionError(s);
    System.out.println("ok  " + s);
  }

  static File put(File d, String n, String c, long t) throws Exception {
    d.mkdirs();
    File f = new File(d, n);
    Files.write(f.toPath(), c.getBytes());
    f.setLastModified(t);
    return f;
  }

  static String get(File f) throws Exception {
    return new String(Files.readAllBytes(f.toPath()));
  }

  static File mv(File f, File to, String stem) throws Exception {
    return Sorter.move(new Sorter.Dir(f.getParentFile()), f, new Sorter.Dir(to), stem).get(0)[1];
  }

  static File tr(File f, File t, long now) throws Exception {
    return Sorter.trash(new Sorter.Dir(f.getParentFile()), f, t, now).get(0)[1];
  }

  static File rs(File f) throws Exception {
    return Sorter.restore(f).get(0)[1];
  }

  static File px(File f, boolean on) throws Exception {
    List<File[]> l = Sorter.setPrefix(new Sorter.Dir(f.getParentFile()), f, "FAV_", on);
    return l.isEmpty() ? f : l.get(0)[1];
  }

  static String ls(File d) {
    String[] n = d.list((x, s) -> !s.startsWith("."));
    if (n == null) return "none";
    Arrays.sort(n);
    return String.join(" ", n);
  }

  public static void main(String[] a) throws Exception {
    File r   = Files.createTempDirectory(Paths.get(a[0]), "t").toFile(), cam = new File(r, "DCIM/Camera"), acc = new File(r, "Pictures/Accepted");
    File one = put(cam, "a.jpg", "one", 2000000), two = put(cam, "b.JPG", "two", 1000000);
    put(cam, "notes.txt", "x", 1);
    put(cam, ".hidden.jpg", "x", 1);
    put(new File(r, "Android/x"), "z.jpg", "x", 1);
    put(acc, "a.jpg", "older", 5000);
    ok(Sorter.photosIn(cam, Collections.emptyList()).equals(Arrays.asList(two, one)), "only photos, oldest first");
    Map<File, Integer> m = new TreeMap<>();
    Sorter.findFolders(r, Arrays.asList(acc, new File(r, "Android")), 6, m);
    ok(m.size() == 1 && m.get(cam) == 2, "folder list leaves out results and app data");
    File to = mv(one, acc, "a");
    ok(to.getName().equals("a (1).jpg") && get(to).equals("one") && get(new File(acc, "a.jpg")).equals("older"), "same name never overwrites");
    ok(!one.exists() && to.lastModified() == 2000000, "moved, date kept");
    ok(get(mv(to, cam, "a")).equals("one") && one.exists() && !to.exists(), "undo restores the original name");
    File rej = new File(r, "Pictures/Rejected");
    ok(get(mv(two, rej, "b")).equals("two"), "creates a missing folder");
    try {
      mv(two, rej, "b");
      ok(false, "missing file");
    } catch (java.io.IOException e) {
      ok(true, "missing file reported, not crashed");
    }
    File blocked = put(r, "blocked", "file", 1);
    try {
      mv(one, blocked, "a");
      ok(false, "bad target");
    } catch (java.io.IOException e) {
      ok(get(one).equals("one"), "failed move leaves photo in place");
    }

    ok(Sorter.validPrefix("FAV_") && !Sorter.validPrefix("a/b") && !Sorter.validPrefix(".x") && !Sorter.validPrefix("") && !Sorter.validPrefix("a\\b") && !Sorter.validPrefix("a\nb"), "prefix check");
    File p = px(one, true);
    ok(p.getName().equals("FAV_a.jpg") && get(p).equals("one") && !one.exists(), "prefix added");
    ok(px(p, true).equals(p), "prefix not added twice");
    ok(px(p, false).equals(one) && one.exists(), "prefix removed");
    File bare = put(cam, "FAV_.jpg", "bare", 1);
    try {
      px(bare, false);
      ok(false, "bare");
    } catch (java.io.IOException e) {
      ok(bare.exists(), "never leaves an empty name");
    }

    long now  = 1800000000000L, day = 86400000L;
    File tr   = new File(r, "Pictures/.PhotoSorterTrash");
    File t1   = tr(one, tr, now);
    File same = put(cam, "a.jpg", "new", 3);
    File t2   = tr(same, tr, now);
    ok(!one.exists() && get(t1).equals("one") && get(t2).equals("new"), "same name twice in trash");
    ok(Sorter.trashed(tr).size() == 2 && Sorter.daysLeft(t1, now) == 30 && Sorter.daysLeft(t1, now + 29 * day) == 1, "trash list and days left");
    ok(rs(t1).equals(one) && get(one).equals("one") && !t1.getParentFile().exists(), "restored");
    ok(rs(t2).getName().equals("a (1).jpg"), "restore never overwrites");
    File t3 = tr(one, tr, now);
    ok(Sorter.purge(tr, now + 30 * day) == 0 && t3.exists(), "day 30: still there");
    ok(Sorter.purge(tr, 5) == 0 && t3.exists(), "clock reset: nothing deleted");
    ok(Sorter.purge(tr, now + 30 * day + 1) == 1 && Sorter.trashed(tr).isEmpty(), "after 30 days: deleted");
    File t4 = tr(new File(cam, "a (1).jpg"), tr, 1000);
    ok(Sorter.purge(tr, now) == 0 && get(Sorter.trashed(tr).get(0)).equals("new"), "trashed with a wrong clock: 30 days start now");
    ok(!Sorter.deleteForever(bare, tr) && bare.exists(), "cannot delete outside the trash");

    File g = new File(r, "g"), out = new File(r, "out");
    File j = put(g, "I_1.jpg", "J", 5);
    put(g, "I_1.xmp", "X", 5);
    put(g, "I_1.TXT", "T", 5);
    put(g, "I_1.jpg.xmp", "JX", 5);
    put(g, "I_10.xmp", "no", 5);
    put(g, "I_1.2.xmp", "no", 5);
    put(g, "I_1", "no", 5);
    new File(g, "I_1.dir").mkdir();
    ok(new Sorter.Dir(g).extras(j).contains("xmp"), "companions listed");
    File m1 = mv(j, out, "I_1");
    ok(ls(out).equals("I_1.TXT I_1.jpg I_1.jpg.xmp I_1.xmp"), "companions move too: " + ls(out));
    ok(ls(g).equals("I_1 I_1.2.xmp I_1.dir I_10.xmp"), "similar names stay: " + ls(g));
    ok(mv(m1, g, "I_1").equals(j) && ls(out).isEmpty(), "undo brings all back");
    put(out, "I_1.xmp", "other", 5);
    File m2 = mv(j, out, "I_1");
    ok(ls(out).equals("I_1 (1).TXT I_1 (1).jpg I_1 (1).jpg.xmp I_1 (1).xmp I_1.xmp") && get(new File(out, "I_1.xmp")).equals("other"), "name taken: whole group renamed, stays paired");
    j = mv(m2, g, "I_1");
    ok(ls(out).equals("I_1.xmp"), "undo leaves the other file alone");
    File q = px(j, true);
    ok(ls(g).equals("FAV_I_1.TXT FAV_I_1.jpg FAV_I_1.jpg.xmp FAV_I_1.xmp I_1 I_1.2.xmp I_1.dir I_10.xmp"), "prefix renames all");
    ok(px(q, false).equals(j) && ls(g).equals("I_1 I_1.2.xmp I_1.TXT I_1.dir I_1.jpg I_1.jpg.xmp I_1.xmp I_10.xmp"), "prefix off renames all");
    File o = put(g, "origin.jpg", "O", 5);
    put(g, "origin.txt", "OT", 5);
    File ot = tr(o, tr, now);
    ok(!new File(g, "origin.txt").exists() && rs(ot).equals(o) && get(new File(g, "origin.txt")).equals("OT"), "trash and restore together, even origin.txt");
    ot = tr(j, tr, now);
    ok(Sorter.trashed(tr).contains(ot) && Sorter.deleteForever(ot, tr) && !ot.getParentFile().exists(), "deleted for good together");
    List<File> many = new ArrayList<>();
    File       big  = new File(r, "big");
    for (int i = 0; i < 2000; i++) {
      many.add(put(big, "P" + i + ".jpg", "p", 5));
      put(big, "P" + i + ".xmp", "x", 5);
    }
    long       t0 = System.nanoTime();
    Sorter.Dir bf = new Sorter.Dir(big), bt = new Sorter.Dir(new File(r, "bigout"));
    for (File f : many) Sorter.move(bf, f, bt, Sorter.stem(f.getName()));
    ok(bt.dir.list().length == 4000 && ls(big).isEmpty(), "2000 pairs moved in " + (System.nanoTime() - t0) / 1000000 + " ms");

    File st = new File(r, "tree"), acc2 = new File(st, "Accepted"), far = new File(r, "far");
    File a1 = put(st, "z.jpg", "z", 9), a2 = put(new File(st, "Trip/Day1"), "a.jpg", "a", 2), a3 = put(new File(st, "Trip"), "t.jpg", "t", 5);
    put(new File(st, "Trip/Day1"), "a.xmp", "ax", 2);
    put(acc2, "done.jpg", "d", 1);
    put(new File(st, ".stversions"), "v.jpg", "v", 1);
    ok(Sorter.photosIn(st, Collections.singletonList(acc2)).equals(Arrays.asList(a1, a3, a2)), "subfolders included; hidden and result folders left out");
    ok(Sorter.photosIn(st, Collections.singletonList(acc2), false).equals(Collections.singletonList(a1)), "subfolders left out when switched off");
    put(st, "B.jpg", "b", 7);
    put(st, "C.jpg", "c", 5);
    List<File> l  = Sorter.photosIn(st, Collections.singletonList(acc2)), was = new ArrayList<>(l);
    File       b7 = new File(st, "B.jpg"), c5 = new File(st, "C.jpg");
    Sorter.sort(l, Sorter.FOLDER);
    ok(l.equals(was), "folder by folder: unchanged");
    Sorter.sort(l, Sorter.NEWEST);
    ok(l.equals(Arrays.asList(a1, b7, c5, a3, a2)), "newest first across folders, same date by name");
    Sorter.sort(l, Sorter.OLDEST);
    ok(l.equals(Arrays.asList(a2, c5, a3, b7, a1)), "oldest first across folders");
    Sorter.sort(l, Sorter.NAME);
    ok(l.equals(Arrays.asList(a2, b7, c5, a3, a1)), "by name, capitals make no difference");
    ok(Sorter.sameTree(a1, st, far).equals(far) && Sorter.sameTree(a2, st, far).equals(new File(far, "Trip/Day1")), "same place in the tree");
    File a2b = mv(a2, Sorter.sameTree(a2, st, far), "a");
    ok(a2b.equals(new File(far, "Trip/Day1/a.jpg")) && new File(far, "Trip/Day1/a.xmp").exists(), "folders created, companion too");
    ok(mv(a2b, new File(st, "Trip/Day1"), "a").equals(a2), "undo to the subfolder");
    ok(Sorter.inside(a2, st) && Sorter.inside(st, st) && !Sorter.inside(new File(r, "tree2/x.jpg"), st), "tree2 is not inside tree");
  }
}
