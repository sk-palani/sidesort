package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

/**
 * args: folder with pictures made by make_pictures.py.
 */
public class RatingTest {
  static final String     RDF   = "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"", XMP = "xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"";
  /**
   * Each: a name, the text before, and what changes into what.
   */
  static final String[][] CASES = {
      {"attribute",
       "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF " + RDF + "><rdf:Description rdf:about=\"\" "
           + XMP + " xmp:Rating=\"1\" xmp:Label=\"Rödé ★\"/></rdf:RDF></x:xmpmeta>",
       "xmp:Rating=\"1\"",
       "xmp:Rating=\"4\""},
      {"element",
       "<rdf:RDF " + RDF + "><rdf:Description " + XMP
           + ">\r\n  <xmp:Rating>1</xmp:Rating><xmp:Label>x</xmp:Label></rdf:Description></rdf:RDF>",
       "<xmp:Rating>1<",
       "<xmp:Rating>4<"},
      {"old prefix",
       "<rdf:RDF " + RDF + "><rdf:Description xmlns:xap='http://ns.adobe.com/xap/1.0/' xap:Rating='-1'/></rdf:RDF>",
       "xap:Rating='-1'",
       "xap:Rating='4'"},
      {"no rating yet",
       "<rdf:RDF " + RDF + "><rdf:Description rdf:about=\"a>b\" " + XMP + " xmp:Label=\"L\"/></rdf:RDF>",
       "<rdf:Description",
       "<rdf:Description xmp:Rating=\"4\""},
      {"no namespace yet",
       "<rdf:RDF " + RDF + "><rdf:Description rdf:about=\"\"><a xmlns=\"k\"/></rdf:Description></rdf:RDF>",
       "<rdf:Description",
       "<rdf:Description " + XMP + " xmp:Rating=\"4\""}};

  static void ok(boolean passed, String what) {
    if (!passed) throw new AssertionError(what);
    System.out.println("ok  " + what);
  }

  static byte[] get(File file) throws Exception {
    return Files.readAllBytes(file.toPath());
  }

  static String text(File file) throws Exception {
    return new String(get(file), StandardCharsets.UTF_8);
  }

  static File put(File dir, String name, String content) throws Exception {
    File file = new File(dir, name);
    Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    return file;
  }

  static int read(File photo) {
    return Rating.read(new Sorter.Dir(photo.getParentFile()), photo);
  }

  static String rate(File photo, int stars) throws Exception {
    return Rating.write(new Sorter.Dir(photo.getParentFile()), photo, stars);
  }

  static void undo(File photo, String note) throws Exception {
    Rating.undo(new Sorter.Dir(photo.getParentFile()), photo, note);
  }

  static void jpegs(File dir) throws Exception {
    for (String name : new String[]{"plain.jpg",
                                 "exif.jpg",
                                 "xmp.jpg",
                                 "rated.jpg",
                                 "mpf.jpg",
                                 "trailer.jpg",
                                 "full.jpg"}) {
      File photo = new File(dir, name);
      long date  = photo.lastModified(), size = photo.length();
      int  was   = read(photo);
      ok(was == (name.equals("rated.jpg") ? 3 : 0), name + ": read " + was);
      String  note = rate(photo, 5);
      boolean side = new File(dir, name.replace(".jpg", ".xmp")).exists();
      ok(read(photo) == 5 && photo.lastModified() == date
          && side == name.equals("full.jpg") && (side == (photo.length() == size)),
          name + ": 5 stars " + (side ? "in a new .xmp (no room inside)" : "inside, date kept, size changed"));
      long sizeRated = photo.length();
      rate(photo, 2);
      ok(read(photo) == 2 && (side || photo.length() != sizeRated), name + ": changed to 2");
      undo(photo, note);
      ok(read(photo) == was, name + ": undo");
      ok(rate(photo, was) == null, name + ": same rating changes nothing");
    }
  }

  static void png(File dir) throws Exception {
    File   png      = new File(dir, "p.png");
    byte[] pngBytes = get(png);
    String pngNote  = rate(png, 4);
    ok(read(png) == 4 && Arrays.equals(pngBytes, get(png)) && new File(dir, "p.xmp").exists(), "png: new .xmp, picture untouched");
    undo(png, pngNote);
    ok(read(png) == 0 && !new File(dir, "p.xmp").exists(), "png: undo removes the .xmp it made");
    pngNote = rate(png, 4);
    put(dir, "p.xmp", text(new File(dir, "p.xmp")).replace("<rdf:Description", "<rdf:Description xmlns:q=\"q\" q:me=\"1\""));
    undo(png, pngNote);
    ok(text(new File(dir, "p.xmp")).contains("q:me") && read(png) == 0, "png: undo keeps an .xmp someone else edited");
  }

  static void sidecars(File dir) throws Exception {
    File   jpeg      = new File(dir, "plain.jpg");
    byte[] jpegBytes = get(jpeg);
    for (String[] testCase : CASES)
      for (String name : new String[]{"plain.xmp", "plain.jpg.xmp"}) {
        File sidecar = put(dir, name, testCase[1]);
        rate(jpeg, 4);
        ok(text(sidecar).equals(testCase[1].replace(testCase[2], testCase[3])) && read(jpeg) == 4 && Arrays.equals(jpegBytes, get(jpeg)),
            name + " " + testCase[0] + ": only the rating changed");
        sidecar.delete();
      }
  }

  static void damaged(File dir) throws Exception {
    File   jpeg      = new File(dir, "plain.jpg");
    byte[] jpegBytes = get(jpeg);
    for (String bad : new String[]{"", "hello", "<a><b></a>", "<!DOCTYPE a [<!ENTITY b \"c\">]>" + CASES[0][1]}) {
      File sidecar = put(dir, "plain.xmp", bad);
      try {
        rate(jpeg, 4);
        ok(false, "bad xmp accepted");
      } catch (java.io.IOException exception) {
        ok(text(sidecar).equals(bad) && Arrays.equals(jpegBytes, get(jpeg)), "damaged .xmp left alone: " + exception.getMessage());
      }
      sidecar.delete();
    }
    Files.write(new File(dir, "cut.jpg").toPath(), Arrays.copyOf(jpegBytes, 300));
    File   cut      = new File(dir, "cut.jpg");
    byte[] cutBytes = get(cut);
    rate(cut, 3);
    ok(Arrays.equals(cutBytes, get(cut)) && read(cut) == 3, "damaged jpeg untouched, rating beside it");
    String[] left = dir.list((folder, name) -> name.endsWith(".tmp"));
    ok(left.length == 0, "no temporary files left");
  }

  static void randomDamage(File dir) throws Exception {
    Random random = new Random(1);
    int    tried  = 0;
    for (int index = 0; index < 400; index++) {
      byte[] damaged = get(new File(dir, "xmp.jpg"));
      for (int change = 0; change < 4; change++) damaged[random.nextInt(3000)] = (byte) random.nextInt();
      File fuzzed = new File(dir, "fuzz.jpg");
      Files.write(fuzzed.toPath(), damaged);
      new File(dir, "fuzz.xmp").delete();
      rate(fuzzed, 1 + index % 5);
      byte[] saved = get(fuzzed);
      if (read(fuzzed) != 1 + index % 5) throw new AssertionError("fuzz " + index);
      int tailSize = 20000;
      if (!Arrays.equals(Arrays.copyOfRange(damaged, damaged.length - tailSize, damaged.length),
          Arrays.copyOfRange(saved, saved.length - tailSize, saved.length)))
        throw new AssertionError("fuzz tail " + index);
      tried++;
    }
    ok(tried == 400, "400 randomly damaged headers: rating kept, picture data untouched");
  }

  public static void main(String[] args) throws Exception {
    File dir = new File(args[0]);
    jpegs(dir);
    png(dir);
    sidecars(dir);
    damaged(dir);
    randomDamage(dir);
  }
}
