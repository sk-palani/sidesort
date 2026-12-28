package io.github.sk_palani.sidesort.files;

import org.xml.sax.InputSource;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Star ratings in the standard XMP form other photo programs read. An existing .xmp file is updated; otherwise a JPEG
 * gets the rating inside it, and any other picture gets a new .xmp file. Every change is made in a separate copy that is
 * checked first and only then takes the original's place, so an interrupted or failed change leaves the original as it was.
 */
public final class Rating {
  static final         String NEW = "new"; // undo note: there was no rating and no .xmp file before
  private static final String NS  = "http://ns.adobe.com/xap/1.0/", RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
  private static final byte[] HEAD        = (NS + "\0").getBytes(StandardCharsets.US_ASCII);
  private static final int    MAX_SEGMENT = 65533, BIG = 16 << 20;
  private static final String EMPTY = ("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"" + RDF
      + "\"><rdf:Description rdf:about=\"\"/></rdf:RDF></x:xmpmeta>").replaceAll("\\s+", "");

  // ---- Reading ----

  private Rating() {
  }

  static List<File> sidecars(Sorter.Dir dir, File photo) {
    List<File> out = new ArrayList<>();
    for (String n : dir.group(Sorter.stem(photo.getName()))) {
      File f = new File(dir.dir, n);
      if ((n.equalsIgnoreCase(Sorter.stem(photo.getName()) + ".xmp") || n.equalsIgnoreCase(photo.getName() + ".xmp")) && f.isFile())
        out.add(f);
    }
    return out;
  }

  /**
   * 0 to 5; 0 also when there is no rating or it can't be read.
   */
  public static int read(Sorter.Dir dir, File photo) {
    try {
      for (File s : sidecars(dir, photo)) {
        Integer r = find(load(s));
        if (r != null) return stars(r);
      }
      Jpeg    j = Jpeg.parse(photo);
      Integer r = j == null || j.xmpAt < 0 ? null : find(j.packet);
      return r == null ? 0 : stars(r);
    } catch (IOException | RuntimeException e) {
      return 0;
    }
  }

  private static int stars(int r) {
    return Math.max(0, Math.min(5, r));
  }

  private static String load(File f) throws IOException {
    if (f.length() > BIG) throw new IOException(f.getName() + " is too large to edit");
    return decode(Files.readAllBytes(f.toPath()), f.getName());
  }

  // ---- Comparing pictures, whatever their rating ----

  private static String decode(byte[] b, String name) throws IOException {
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
    } catch (CharacterCodingException e) {
      throw new IOException(name + " could not be read, so it was left alone");
    }
  }

  /**
   * The XMP text without its rating, padding or spacing; empty if it held nothing but a rating.
   */
  private static String withoutRating(String x) {
    for (String p : prefixes(x, NS)) {
      String q = Pattern.quote(p);
      x = x.replaceAll("\\s" + q + ":Rating\\s*=\\s*(\"[^\"<]*\"|'[^'<]*')", " ").replaceAll("<" + q + ":Rating(?:\\s[^>/]*)?>[^<]*</" + q + ":Rating\\s*>", "")
          .replaceAll("xmlns:" + q + "\\s*=\\s*[\"']" + Pattern.quote(NS) + "[\"']", "");
    }
    x = x.replaceAll("<\\?xpacket[^>]*\\?>", "").replaceAll("[\\s\\x00\uFEFF]+", "");
    return x.replaceAll("(?:/>|></rdf:Description>)", "/>").equals(EMPTY) ? "" : x;
  }

  private static Jpeg header(File f) {
    try {
      return Jpeg.parse(f);
    } catch (IOException | RuntimeException e) {
      return null;
    } // then the whole file is compared
  }

  /**
   * Size without the XMP part. Equal pictures always have equal sizes here.
   */
  static long pictureSize(File f) throws IOException {
    if (!f.isFile() || f.length() == 0) throw new IOException("Not a readable file");
    Jpeg j = header(f);
    return f.length() - (j == null || j.xmpAt < 0 ? 0 : j.xmpLen);
  }

  /**
   * Equal for two files only if every byte is the same, apart from the rating inside a JPEG.
   */
  static String pictureKey(File f) throws IOException {
    Jpeg                        j = header(f);
    java.security.MessageDigest h;
    try {
      h = java.security.MessageDigest.getInstance("SHA-256");
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
    long n = 0;
    try (InputStream in = new FileInputStream(f)) {
      byte[] b     = new byte[1 << 16];
      long   until = j == null || j.xmpAt < 0 ? Long.MAX_VALUE : j.xmpAt;
      while (true) {
        int r = in.read(b, 0, (int) Math.min(b.length, until - n));
        if (r < 0) break;
        h.update(b, 0, r);
        n += r;
        if (n == until) {
          skip(in, j.xmpLen);
          until = Long.MAX_VALUE;
        }
      }
    }
    h.update(("\n" + n + "\n" + (j == null || j.xmpAt < 0 ? "" : withoutRating(j.packet))).getBytes(StandardCharsets.UTF_8));
    StringBuilder s = new StringBuilder();
    for (byte x : h.digest()) s.append(String.format("%02x", x));
    return s.toString();
  }

  // ---- XMP text: only the rating changes, every other character stays ----

  private static Set<String> prefixes(String x, String ns) {
    Set<String> out = new LinkedHashSet<>();
    Matcher     m   = Pattern.compile("xmlns:([\\w.-]+)\\s*=\\s*[\"']" + Pattern.quote(ns) + "[\"']").matcher(x);
    while (m.find()) out.add(m.group(1));
    return out;
  }

  private static Matcher attribute(String x, String p) {
    return Pattern.compile("(\\s" + Pattern.quote(p) + ":Rating\\s*=\\s*[\"'])([^\"'<]*)").matcher(x);
  }

  private static Matcher element(String x, String p) {
    return Pattern.compile("(<" + Pattern.quote(p) + ":Rating(?:\\s[^>/]*)?>)([^<]*)(?=</)").matcher(x);
  }

  static Integer find(String x) {
    for (String p : prefixes(x, NS))
      for (Matcher m : new Matcher[]{attribute(x, p), element(x, p)})
        if (m.find())
          try {
            return (int) Math.floor(Double.parseDouble(m.group(2).trim()));
          } catch (NumberFormatException e) {
            return null;
          }
    return null;
  }

  static String edit(String x, int stars, String name) throws IOException {
    String out = null;
    for (String p : prefixes(x, NS)) {
      for (Matcher m : new Matcher[]{attribute(x, p), element(x, p)})
        if (out == null && m.find())
          out = x.substring(0, m.start(2)) + stars + x.substring(m.end(2));
    }
    if (out == null) for (String r : prefixes(x, RDF)) {
      Matcher m = Pattern.compile("<" + Pattern.quote(r) + ":Description(?=[\\s/>])").matcher(x);
      if (!m.find()) continue;
      String tag = x.substring(m.start(), tagEnd(x, m.end())), use = null;
      for (String p : prefixes(tag, NS)) use = p;
      String add = "";
      if (use == null) {
        use = "xmp";
        for (int i = 1; Pattern.compile("xmlns:" + use + "\\s*=").matcher(tag).find(); i++) use = "xmp" + i;
        add = " xmlns:" + use + "=\"" + NS + "\"";
      }
      out = x.substring(0, m.end()) + add + " " + use + ":Rating=\"" + stars + "\"" + x.substring(m.end());
      break;
    }
    if (out == null || !wellFormed(x) || !wellFormed(out) || find(out) == null || find(out) != stars)
      throw new IOException(name + " is not a normal XMP file, so it was left alone");
    return out;
  }

  /**
   * End of a start tag, skipping any > inside quotes.
   */
  private static int tagEnd(String x, int i) {
    for (char q = 0; i < x.length(); i++) {
      char c = x.charAt(i);
      if (q != 0) {
        if (c == q) q = 0;
      } else if (c == '"' || c == '\'') q = c;
      else if (c == '>') return i;
    }
    return x.length();
  }

  private static boolean wellFormed(String x) {
    if (x.contains("<!DOCTYPE")) return false;
    int a = x.indexOf('<'), b = x.lastIndexOf('>');
    if (a < 0 || b < a) return false;
    try {
      DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
      f.setNamespaceAware(true);
      javax.xml.parsers.DocumentBuilder d = f.newDocumentBuilder();
      d.setErrorHandler(null);
      d.parse(new InputSource(new StringReader(x.substring(a, b + 1))));
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  private static String fresh(int stars) {
    return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n <rdf:RDF xmlns:rdf=\"" + RDF + "\">\n  <rdf:Description rdf:about=\"\" xmlns:xmp=\""
        + NS + "\" xmp:Rating=\"" + stars + "\"/>\n </rdf:RDF>\n</x:xmpmeta>\n";
  }

  // ---- Writing ----

  /**
   * Sets the rating. Returns a note for undo, or null if it already had that rating.
   */
  public static String write(Sorter.Dir dir, File photo, int stars) throws IOException {
    if (!photo.isFile()) throw new IOException("The photo is no longer there");
    List<File> cars = sidecars(dir, photo);
    int        old  = read(dir, photo);
    if (old == stars) return null;
    if (!cars.isEmpty()) {
      List<byte[]> next = new ArrayList<>();
      for (File c : cars) next.add(edit(load(c), stars, c.getName()).getBytes(StandardCharsets.UTF_8));
      for (int i = 0; i < cars.size(); i++) {
        byte[] b = next.get(i);
        File   c = cars.get(i), t = temp(c);
        try {
          try (FileOutputStream o = new FileOutputStream(t)) {
            o.write(b);
            o.getFD().sync();
          }
          if (!Arrays.equals(Files.readAllBytes(t.toPath()), b))
            throw new IOException("Could not save " + c.getName());
          replace(t, c);
        } finally {
          t.delete();
        }
      }
      return Integer.toString(old);
    }
    if (writeJpeg(photo, stars)) return Integer.toString(old);
    File c = new File(dir.dir, Sorter.stem(photo.getName()) + ".xmp"), t = temp(c);
    try {
      if (c.exists()) throw new IOException("Could not create " + c.getName());
      try (FileOutputStream o = new FileOutputStream(t)) {
        o.write(fresh(stars).getBytes(StandardCharsets.UTF_8));
        o.getFD().sync();
      }
      replace(t, c);
    } finally {
      t.delete();
    }
    dir.add(c.getName());
    return old == 0 ? NEW : Integer.toString(old);
  }

  /**
   * Puts back the rating from an undo note. An .xmp file this app made, and nobody changed since, goes away again.
   */
  public static void undo(Sorter.Dir dir, File photo, String note) throws IOException {
    if (note.equals(NEW)) {
      List<File> cars = sidecars(dir, photo);
      if (cars.size() == 1 && load(cars.get(0)).equals(fresh(read(dir, photo)))) {
        if (!cars.get(0).delete()) throw new IOException("Could not undo the rating");
        dir.remove(cars.get(0).getName());
        return;
      }
    }
    write(dir, photo, note.equals(NEW) ? 0 : Integer.parseInt(note));
  }

  private static File temp(File f) {
    return new File(f.getParentFile(), "." + f.getName() + ".psort.tmp");
  }

  private static void replace(File t, File f) throws IOException {
    long n = t.length();
    if (!t.renameTo(f) || f.length() != n) throw new IOException("Could not save " + f.getName());
  }

  // ---- JPEG ----

  private static boolean starts(byte[] d, byte[] p) {
    if (d.length < p.length) return false;
    for (int i = 0; i < p.length; i++) if (d[i] != p[i]) return false;
    return true;
  }

  /**
   * False if this is not a JPEG that can safely hold the rating; nothing has been changed then.
   */
  private static boolean writeJpeg(File f, int stars) throws IOException {
    Jpeg   j;
    String x;
    try {
      j = Jpeg.parse(f);
      if (j == null) return false;
      x = j.xmpAt >= 0 ? edit(j.packet, stars, f.getName())
          : "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n" + fresh(stars) + spaces(1024) + "\n<?xpacket end=\"w\"?>";
    } catch (IOException e) {
      return false;
    }
    byte[] seg = segment(x, j.fixedSize ? j.xmpLen : -1, j.xmpLen);
    if (seg == null) return false;
    int  at   = j.xmpAt >= 0 ? j.xmpAt : j.insertAt, oldLen = j.xmpAt >= 0 ? j.xmpLen : 0;
    long date = f.lastModified();
    File t    = temp(f);
    try {
      try (InputStream in = new BufferedInputStream(new FileInputStream(f), 1 << 16); FileOutputStream o = new FileOutputStream(t)) {
        copy(in, o, at);
        o.write(seg);
        skip(in, oldLen);
        copy(in, o, Long.MAX_VALUE);
        o.getFD().sync();
      }
      Jpeg n = Jpeg.parse(t);
      if (n == null || n.xmpAt != at || n.xmpLen != seg.length || find(n.packet) == null || find(n.packet) != stars
          || t.length() != f.length() - oldLen + seg.length || !sameOutside(f, t, at, oldLen, seg.length))
        throw new IOException("The rating could not be saved safely, so the photo was left alone");
      t.setLastModified(date);
      replace(t, f);
      return true;
    } finally {
      t.delete();
    }
  }

  /**
   * Builds the XMP part. Its size always changes a little if it may, so sync programs notice the edit.
   */
  private static byte[] segment(String x, int exact, int old) {
    int end = x.lastIndexOf("<?xpacket end");
    if (end < 0) end = x.length();
    int body = end;
    while (body > 0 && " \n\r\t".indexOf(x.charAt(body - 1)) >= 0) body--;
    String head  = x.substring(0, body), pad = x.substring(body, end), tail = x.substring(end);
    int    fixed = 4 + HEAD.length + utf8(head) + utf8(tail), want = exact > 0 ? exact : fixed + pad.length();
    if (exact <= 0 && want == old) want++;
    if (want > MAX_SEGMENT + 2) want = MAX_SEGMENT + 1;
    if (want < fixed) return null;
    pad = want - fixed <= pad.length() ? pad.substring(0, want - fixed) : pad + spaces(want - fixed - pad.length());
    ByteArrayOutputStream o = new ByteArrayOutputStream(want);
    o.write(0xFF);
    o.write(0xE1);
    o.write((want - 2) >> 8);
    o.write(want - 2);
    for (byte[] b : new byte[][]{HEAD, (head + pad + tail).getBytes(StandardCharsets.UTF_8)})
      o.write(b, 0, b.length);
    return o.size() == want ? o.toByteArray() : null;
  }

  private static int utf8(String s) {
    return s.getBytes(StandardCharsets.UTF_8).length;
  }

  private static String spaces(int n) {
    char[] c = new char[n];
    Arrays.fill(c, ' ');
    return new String(c);
  }

  private static void copy(InputStream in, OutputStream o, long n) throws IOException {
    byte[] b = new byte[1 << 16];
    while (n > 0) {
      int r = in.read(b, 0, (int) Math.min(b.length, n));
      if (r < 0) {
        if (n > 1L << 40) return;
        throw new IOException("The photo ended too soon");
      }
      o.write(b, 0, r);
      n -= r;
    }
  }

  private static void skip(InputStream in, long n) throws IOException {
    while (n > 0) {
      long s = in.skip(n);
      if (s <= 0) throw new IOException("The photo ended too soon");
      n -= s;
    }
  }

  /**
   * Compares every byte of both files except the XMP part.
   */
  private static boolean sameOutside(File a, File b, int at, int lenA, int lenB) throws IOException {
    try (InputStream x = new BufferedInputStream(new FileInputStream(a), 1 << 16); InputStream y = new BufferedInputStream(new FileInputStream(b), 1 << 16)) {
      for (int i = 0; i < at; i++) if (x.read() != y.read()) return false;
      skip(x, lenA);
      skip(y, lenB);
      byte[] p = new byte[1 << 16], q = new byte[1 << 16];
      while (true) {
        int n = full(x, p), m = full(y, q);
        if (n != m) return false;
        for (int i = 0; i < n; i++) if (p[i] != q[i]) return false;
        if (n < p.length) return true;
      }
    }
  }

  private static int full(InputStream in, byte[] b) throws IOException {
    int n = 0;
    while (n < b.length) {
      int r = in.read(b, n, b.length - n);
      if (r < 0) break;
      n += r;
    }
    return n;
  }

  /**
   * The parts of a JPEG header that matter here. Positions include the two marker bytes.
   */
  private static final class Jpeg {
    int xmpAt = -1, xmpLen, insertAt = 2;
    boolean fixedSize; // an index of further pictures comes before the XMP part, so its size must not change
    String  packet;

    static Jpeg parse(File f) throws IOException {
      try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
        if (in.length() < 4 || in.readUnsignedShort() != 0xFFD8) return null;
        Jpeg    j       = new Jpeg();
        boolean leading = true, mpf = false;
        while (true) {
          long at = in.getFilePointer();
          if (at > BIG || in.readUnsignedByte() != 0xFF) return null;
          int m = in.readUnsignedByte();
          if (m == 0xFF) {
            in.seek(at + 1);
            leading = false;
            continue;
          }
          if (m == 0xDA || m == 0xD9) return j;
          if (m == 0 || m == 1 || m >= 0xD0 && m <= 0xD8) return null;
          int len = in.readUnsignedShort();
          if (len < 2 || at + 2 + len > in.length()) return null;
          byte[] d = new byte[Math.min(len - 2, m == 0xE1 ? len - 2 : 4)];
          in.readFully(d);
          boolean xmp = m == 0xE1 && starts(d, HEAD), exif = m == 0xE1 && starts(d, "Exif".getBytes(StandardCharsets.US_ASCII));
          if (m == 0xE2 && starts(d, "MPF".getBytes(StandardCharsets.US_ASCII))) mpf = true;
          if (xmp && j.xmpAt < 0) {
            j.xmpAt     = (int) at;
            j.xmpLen    = len + 2;
            j.fixedSize = mpf;
            j.packet    = decode(Arrays.copyOfRange(d, HEAD.length, d.length), f.getName());
          }
          if (m != 0xE0 && !exif) leading = false;
          if (leading) j.insertAt = (int) at + 2 + len;
          in.seek(at + 2 + len);
        }
      } catch (java.io.EOFException e) {
        return null;
      }
    }
  }
}
