package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

/**
 * args: folder with pictures made by make_pictures.py
 */
public class RatingTest {
  static void ok(boolean b, String s) {
    if (!b) throw new AssertionError(s);
    System.out.println("ok  " + s);
  }

  static byte[] get(File f) throws Exception {
    return Files.readAllBytes(f.toPath());
  }

  static String str(File f) throws Exception {
    return new String(get(f), StandardCharsets.UTF_8);
  }

  static File put(File d, String n, String c) throws Exception {
    File f = new File(d, n);
    Files.write(f.toPath(), c.getBytes(StandardCharsets.UTF_8));
    return f;
  }

  static int rd(File f) {
    return Rating.read(new Sorter.Dir(f.getParentFile()), f);
  }

  static String wr(File f, int n) throws Exception {
    return Rating.write(new Sorter.Dir(f.getParentFile()), f, n);
  }

  static void un(File f, String u) throws Exception {
    Rating.undo(new Sorter.Dir(f.getParentFile()), f, u);
  }

  public static void main(String[] a) throws Exception {
    File d = new File(a[0]);
    for (String n : new String[]{"plain.jpg",
                                 "exif.jpg",
                                 "xmp.jpg",
                                 "rated.jpg",
                                 "mpf.jpg",
                                 "trailer.jpg",
                                 "full.jpg"}) {
      File f    = new File(d, n);
      long date = f.lastModified(), size = f.length();
      int  was  = rd(f);
      ok(was == (n.equals("rated.jpg") ? 3 : 0), n + ": read " + was);
      String  u    = wr(f, 5);
      boolean side = new File(d, n.replace(".jpg", ".xmp")).exists();
      ok(rd(f) == 5 && f.lastModified() == date && side == n.equals("full.jpg") && (side == (f.length() == size)), n + ": 5 stars " + (side ? "in a new .xmp (no room inside)" : "inside, date kept, size changed"));
      long s5 = f.length();
      wr(f, 2);
      ok(rd(f) == 2 && (side || f.length() != s5), n + ": changed to 2");
      un(f, u);
      ok(rd(f) == was, n + ": undo");
      ok(wr(f, was) == null, n + ": same rating changes nothing");
    }
    File   png = new File(d, "p.png");
    byte[] pb  = get(png);
    String u   = wr(png, 4);
    ok(rd(png) == 4 && Arrays.equals(pb, get(png)) && new File(d, "p.xmp").exists(), "png: new .xmp, picture untouched");
    un(png, u);
    ok(rd(png) == 0 && !new File(d, "p.xmp").exists(), "png: undo removes the .xmp it made");
    u = wr(png, 4);
    put(d, "p.xmp", str(new File(d, "p.xmp")).replace("<rdf:Description", "<rdf:Description xmlns:q=\"q\" q:me=\"1\""));
    un(png, u);
    ok(str(new File(d, "p.xmp")).contains("q:me") && rd(png) == 0, "png: undo keeps an .xmp someone else edited");

    String R  = "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"", X = "xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"";
    File   j  = new File(d, "plain.jpg");
    byte[] jb = get(j);
    String[][] cases = {
        {"attribute",
         "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF " + R + "><rdf:Description rdf:about=\"\" " + X + " xmp:Rating=\"1\" xmp:Label=\"Rödé ★\"/></rdf:RDF></x:xmpmeta>",
         "xmp:Rating=\"1\"",
         "xmp:Rating=\"4\""},
        {"element",
         "<rdf:RDF " + R + "><rdf:Description " + X + ">\r\n  <xmp:Rating>1</xmp:Rating><xmp:Label>x</xmp:Label></rdf:Description></rdf:RDF>",
         "<xmp:Rating>1<",
         "<xmp:Rating>4<"},
        {"old prefix",
         "<rdf:RDF " + R + "><rdf:Description xmlns:xap='http://ns.adobe.com/xap/1.0/' xap:Rating='-1'/></rdf:RDF>",
         "xap:Rating='-1'",
         "xap:Rating='4'"},
        {"no rating yet",
         "<rdf:RDF " + R + "><rdf:Description rdf:about=\"a>b\" " + X + " xmp:Label=\"L\"/></rdf:RDF>",
         "<rdf:Description",
         "<rdf:Description xmp:Rating=\"4\""},
        {"no namespace yet",
         "<rdf:RDF " + R + "><rdf:Description rdf:about=\"\"><a xmlns=\"k\"/></rdf:Description></rdf:RDF>",
         "<rdf:Description",
         "<rdf:Description " + X + " xmp:Rating=\"4\""}};
    for (String[] c : cases)
      for (String n : new String[]{"plain.xmp", "plain.jpg.xmp"}) {
        File s = put(d, n, c[1]);
        wr(j, 4);
        ok(str(s).equals(c[1].replace(c[2], c[3])) && rd(j) == 4 && Arrays.equals(jb, get(j)), n + " " + c[0] + ": only the rating changed");
        s.delete();
      }
    for (String bad : new String[]{"", "hello", "<a><b></a>", "<!DOCTYPE a [<!ENTITY b \"c\">]>" + cases[0][1]}) {
      File s = put(d, "plain.xmp", bad);
      try {
        wr(j, 4);
        ok(false, "bad xmp accepted");
      } catch (java.io.IOException e) {
        ok(str(s).equals(bad) && Arrays.equals(jb, get(j)), "damaged .xmp left alone: " + e.getMessage());
      }
      s.delete();
    }
    Files.write(new File(d, "cut.jpg").toPath(), Arrays.copyOf(jb, 300));
    File   cut = new File(d, "cut.jpg");
    byte[] cb  = get(cut);
    wr(cut, 3);
    ok(Arrays.equals(cb, get(cut)) && rd(cut) == 3, "damaged jpeg untouched, rating beside it");
    String[] left = d.list((x, n) -> n.endsWith(".tmp"));
    ok(left.length == 0, "no temporary files left");
    Random r     = new Random(1);
    int    tried = 0;
    for (int i = 0; i < 400; i++) {
      byte[] b = get(new File(d, "xmp.jpg"));
      for (int k = 0; k < 4; k++) b[r.nextInt(3000)] = (byte) r.nextInt();
      File z = new File(d, "fuzz.jpg");
      Files.write(z.toPath(), b);
      new File(d, "fuzz.xmp").delete();
      wr(z, 1 + i % 5);
      byte[] c = get(z);
      if (rd(z) != 1 + i % 5) throw new AssertionError("fuzz " + i);
      int t = 20000;
      if (!Arrays.equals(Arrays.copyOfRange(b, b.length - t, b.length), Arrays.copyOfRange(c, c.length - t, c.length)))
        throw new AssertionError("fuzz tail " + i);
      tried++;
    }
    ok(tried == 400, "400 randomly damaged headers: rating kept, picture data untouched");
  }
}
