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
  private static final String XMP = "http://ns.adobe.com/xap/1.0/", RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
  private static final byte[] HEAD        = (XMP + "\0").getBytes(StandardCharsets.US_ASCII);
  private static final int    MAX_SEGMENT = 65533, BIG = 16 << 20;
  private static final String EMPTY = ("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"" + RDF
      + "\"><rdf:Description rdf:about=\"\"/></rdf:RDF></x:xmpmeta>").replaceAll("\\s+", "");

  // ---- Reading ----

  private Rating() {
  }

  static List<File> sidecars(Sorter.Dir dir, File photo) {
    List<File> out = new ArrayList<>();
    for (String name : dir.group(Sorter.stem(photo.getName()))) {
      File file = new File(dir.dir, name);
      if ((name.equalsIgnoreCase(Sorter.stem(photo.getName()) + ".xmp")
          || name.equalsIgnoreCase(photo.getName() + ".xmp")) && file.isFile())
        out.add(file);
    }
    return out;
  }

  /**
   * 0 to 5; 0 also when there is no rating or it can't be read.
   */
  public static int read(Sorter.Dir dir, File photo) {
    try {
      for (File sidecar : sidecars(dir, photo)) {
        Integer rating = find(load(sidecar));
        if (rating != null) return stars(rating);
      }
      Jpeg    jpeg   = Jpeg.parse(photo);
      Integer rating = jpeg == null || jpeg.xmpAt < 0 ? null : find(jpeg.packet);
      return rating == null ? 0 : stars(rating);
    } catch (IOException | RuntimeException exception) {
      return 0;
    }
  }

  private static int stars(int rating) {
    return Math.max(0, Math.min(5, rating));
  }

  private static String load(File file) throws IOException {
    if (file.length() > BIG) throw new IOException(file.getName() + " is too large to edit");
    return decode(Files.readAllBytes(file.toPath()), file.getName());
  }

  // ---- Comparing pictures, whatever their rating ----

  private static String decode(byte[] bytes, String name) throws IOException {
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException exception) {
      throw new IOException(name + " could not be read, so it was left alone");
    }
  }

  /**
   * The XMP text without its rating, padding or spacing; empty if it held nothing but a rating.
   */
  private static String withoutRating(String xmp) {
    for (String prefix : prefixes(xmp, XMP)) {
      String quoted = Pattern.quote(prefix);
      xmp = xmp.replaceAll("\\s" + quoted + ":Rating\\s*=\\s*(\"[^\"<]*\"|'[^'<]*')", " ")
          .replaceAll("<" + quoted + ":Rating(?:\\s[^>/]*)?>[^<]*</" + quoted + ":Rating\\s*>", "")
          .replaceAll("xmlns:" + quoted + "\\s*=\\s*[\"']" + Pattern.quote(XMP) + "[\"']", "");
    }
    xmp = xmp.replaceAll("<\\?xpacket[^>]*\\?>", "").replaceAll("[\\s\\x00\uFEFF]+", "");
    return xmp.replaceAll("(?:/>|></rdf:Description>)", "/>").equals(EMPTY) ? "" : xmp;
  }

  private static Jpeg header(File photo) {
    try {
      return Jpeg.parse(photo);
    } catch (IOException | RuntimeException exception) {
      return null;
    } // then the whole file is compared
  }

  /**
   * Size without the XMP part. Equal pictures always have equal sizes here.
   */
  static long pictureSize(File photo) throws IOException {
    if (!photo.isFile() || photo.length() == 0) throw new IOException("Not a readable file");
    Jpeg jpeg = header(photo);
    return photo.length() - (jpeg == null || jpeg.xmpAt < 0 ? 0 : jpeg.xmpLen);
  }

  /**
   * Equal for two files only if every byte is the same, apart from the rating inside a JPEG.
   */
  static String pictureKey(File photo) throws IOException {
    Jpeg                        jpeg = header(photo);
    java.security.MessageDigest digest;
    try {
      digest = java.security.MessageDigest.getInstance("SHA-256");
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new IOException(exception);
    }
    long position = 0;
    try (InputStream in = new FileInputStream(photo)) {
      byte[] buffer = new byte[1 << 16];
      long   until  = jpeg == null || jpeg.xmpAt < 0 ? Long.MAX_VALUE : jpeg.xmpAt;
      while (true) {
        int count = in.read(buffer, 0, (int) Math.min(buffer.length, until - position));
        if (count < 0) break;
        digest.update(buffer, 0, count);
        position += count;
        if (position == until) {
          skip(in, jpeg.xmpLen);
          until = Long.MAX_VALUE;
        }
      }
    }
    digest.update(("\n" + position + "\n"
        + (jpeg == null || jpeg.xmpAt < 0 ? "" : withoutRating(jpeg.packet))).getBytes(StandardCharsets.UTF_8));
    StringBuilder hex = new StringBuilder();
    for (byte value : digest.digest()) hex.append(String.format("%02x", value));
    return hex.toString();
  }

  // ---- XMP text: only the rating changes, every other character stays ----

  private static Set<String> prefixes(String xmp, String namespace) {
    Set<String> out     = new LinkedHashSet<>();
    Matcher     matcher = Pattern.compile("xmlns:([\\w.-]+)\\s*=\\s*[\"']" + Pattern.quote(namespace) + "[\"']").matcher(xmp);
    while (matcher.find()) out.add(matcher.group(1));
    return out;
  }

  private static Matcher attribute(String xmp, String prefix) {
    return Pattern.compile("(\\s" + Pattern.quote(prefix) + ":Rating\\s*=\\s*[\"'])([^\"'<]*)").matcher(xmp);
  }

  private static Matcher element(String xmp, String prefix) {
    return Pattern.compile("(<" + Pattern.quote(prefix) + ":Rating(?:\\s[^>/]*)?>)([^<]*)(?=</)").matcher(xmp);
  }

  static Integer find(String xmp) {
    for (String prefix : prefixes(xmp, XMP))
      for (Matcher matcher : new Matcher[]{attribute(xmp, prefix), element(xmp, prefix)})
        if (matcher.find())
          try {
            return (int) Math.floor(Double.parseDouble(matcher.group(2).trim()));
          } catch (NumberFormatException exception) {
            return null;
          }
    return null;
  }

  static String edit(String xmp, int stars, String name) throws IOException {
    String out = null;
    for (String prefix : prefixes(xmp, XMP)) {
      for (Matcher matcher : new Matcher[]{attribute(xmp, prefix), element(xmp, prefix)})
        if (out == null && matcher.find())
          out = xmp.substring(0, matcher.start(2)) + stars + xmp.substring(matcher.end(2));
    }
    if (out == null) for (String rdfPrefix : prefixes(xmp, RDF)) {
      Matcher description = Pattern.compile("<" + Pattern.quote(rdfPrefix) + ":Description(?=[\\s/>])").matcher(xmp);
      if (!description.find()) continue;
      String tag = xmp.substring(description.start(), tagEnd(xmp, description.end())), use = null;
      for (String prefix : prefixes(tag, XMP)) use = prefix;
      String add = "";
      if (use == null) {
        use = "xmp";
        for (int number = 1; Pattern.compile("xmlns:" + use + "\\s*=").matcher(tag).find(); number++) use = "xmp" + number;
        add = " xmlns:" + use + "=\"" + XMP + "\"";
      }
      out = xmp.substring(0, description.end()) + add + " " + use + ":Rating=\"" + stars + "\"" + xmp.substring(description.end());
      break;
    }
    if (out == null || !wellFormed(xmp) || !wellFormed(out) || find(out) == null || find(out) != stars)
      throw new IOException(name + " is not a normal XMP file, so it was left alone");
    return out;
  }

  /**
   * End of a start tag, skipping any > inside quotes.
   */
  private static int tagEnd(String xmp, int index) {
    for (char quote = 0; index < xmp.length(); index++) {
      char character = xmp.charAt(index);
      if (quote != 0) {
        if (character == quote) quote = 0;
      } else if (character == '"' || character == '\'') quote = character;
      else if (character == '>') return index;
    }
    return xmp.length();
  }

  private static boolean wellFormed(String xmp) {
    if (xmp.contains("<!DOCTYPE")) return false;
    int start = xmp.indexOf('<'), end = xmp.lastIndexOf('>');
    if (start < 0 || end < start) return false;
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setNamespaceAware(true);
      javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
      builder.setErrorHandler(null);
      builder.parse(new InputSource(new StringReader(xmp.substring(start, end + 1))));
      return true;
    } catch (Exception exception) {
      return false;
    }
  }

  private static String fresh(int stars) {
    return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n <rdf:RDF xmlns:rdf=\"" + RDF + "\">\n  <rdf:Description rdf:about=\"\" xmlns:xmp=\""
        + XMP + "\" xmp:Rating=\"" + stars + "\"/>\n </rdf:RDF>\n</x:xmpmeta>\n";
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
      for (File sidecar : cars) next.add(edit(load(sidecar), stars, sidecar.getName()).getBytes(StandardCharsets.UTF_8));
      for (int index = 0; index < cars.size(); index++) {
        byte[] bytes   = next.get(index);
        File   sidecar = cars.get(index), temporary = temp(sidecar);
        try {
          try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(bytes);
            output.getFD().sync();
          }
          if (!Arrays.equals(Files.readAllBytes(temporary.toPath()), bytes))
            throw new IOException("Could not save " + sidecar.getName());
          replace(temporary, sidecar);
        } finally {
          temporary.delete();
        }
      }
      return Integer.toString(old);
    }
    if (writeJpeg(photo, stars)) return Integer.toString(old);
    File sidecar = new File(dir.dir, Sorter.stem(photo.getName()) + ".xmp"), temporary = temp(sidecar);
    try {
      if (sidecar.exists()) throw new IOException("Could not create " + sidecar.getName());
      try (FileOutputStream output = new FileOutputStream(temporary)) {
        output.write(fresh(stars).getBytes(StandardCharsets.UTF_8));
        output.getFD().sync();
      }
      replace(temporary, sidecar);
    } finally {
      temporary.delete();
    }
    dir.add(sidecar.getName());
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

  private static File temp(File file) {
    return new File(file.getParentFile(), "." + file.getName() + ".psort.tmp");
  }

  private static void replace(File temporary, File original) throws IOException {
    long size = temporary.length();
    if (!temporary.renameTo(original) || original.length() != size) throw new IOException("Could not save " + original.getName());
  }

  // ---- JPEG ----

  private static boolean starts(byte[] data, byte[] beginning) {
    if (data.length < beginning.length) return false;
    for (int index = 0; index < beginning.length; index++) if (data[index] != beginning[index]) return false;
    return true;
  }

  /**
   * False if this is not a JPEG that can safely hold the rating; nothing has been changed then.
   */
  private static boolean writeJpeg(File photo, int stars) throws IOException {
    Jpeg   jpeg;
    String xmp;
    try {
      jpeg = Jpeg.parse(photo);
      if (jpeg == null) return false;
      xmp = jpeg.xmpAt >= 0 ? edit(jpeg.packet, stars, photo.getName())
          : "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n" + fresh(stars) + spaces(1024) + "\n<?xpacket end=\"w\"?>";
    } catch (IOException exception) {
      return false;
    }
    byte[] seg = segment(xmp, jpeg.fixedSize ? jpeg.xmpLen : -1, jpeg.xmpLen);
    if (seg == null) return false;
    int  at        = jpeg.xmpAt >= 0 ? jpeg.xmpAt : jpeg.insertAt, oldLen = jpeg.xmpAt >= 0 ? jpeg.xmpLen : 0;
    long date      = photo.lastModified();
    File temporary = temp(photo);
    try {
      try (InputStream in = new BufferedInputStream(new FileInputStream(photo), 1 << 16);
          FileOutputStream output = new FileOutputStream(temporary)) {
        copy(in, output, at);
        output.write(seg);
        skip(in, oldLen);
        copy(in, output, Long.MAX_VALUE);
        output.getFD().sync();
      }
      Jpeg saved = Jpeg.parse(temporary);
      if (saved == null || saved.xmpAt != at || saved.xmpLen != seg.length || find(saved.packet) == null || find(saved.packet) != stars
          || temporary.length() != photo.length() - oldLen + seg.length || !sameOutside(photo, temporary, at, oldLen, seg.length))
        throw new IOException("The rating could not be saved safely, so the photo was left alone");
      temporary.setLastModified(date);
      replace(temporary, photo);
      return true;
    } finally {
      temporary.delete();
    }
  }

  /**
   * Builds the XMP part. Its size always changes a little if it may, so sync programs notice the edit.
   */
  private static byte[] segment(String xmp, int exact, int old) {
    int end = xmp.lastIndexOf("<?xpacket end");
    if (end < 0) end = xmp.length();
    int body = end;
    while (body > 0 && " \n\r\t".indexOf(xmp.charAt(body - 1)) >= 0) body--;
    String head  = xmp.substring(0, body), pad = xmp.substring(body, end), tail = xmp.substring(end);
    int    fixed = 4 + HEAD.length + utf8(head) + utf8(tail), want = exact > 0 ? exact : fixed + pad.length();
    if (exact <= 0 && want == old) want++;
    if (want > MAX_SEGMENT + 2) want = MAX_SEGMENT + 1;
    if (want < fixed) return null;
    pad = want - fixed <= pad.length() ? pad.substring(0, want - fixed) : pad + spaces(want - fixed - pad.length());
    ByteArrayOutputStream output = new ByteArrayOutputStream(want);
    output.write(0xFF);
    output.write(0xE1);
    output.write((want - 2) >> 8);
    output.write(want - 2);
    for (byte[] part : new byte[][]{HEAD, (head + pad + tail).getBytes(StandardCharsets.UTF_8)})
      output.write(part, 0, part.length);
    return output.size() == want ? output.toByteArray() : null;
  }

  private static int utf8(String text) {
    return text.getBytes(StandardCharsets.UTF_8).length;
  }

  private static String spaces(int count) {
    char[] characters = new char[count];
    Arrays.fill(characters, ' ');
    return new String(characters);
  }

  private static void copy(InputStream in, OutputStream output, long remaining) throws IOException {
    byte[] buffer = new byte[1 << 16];
    while (remaining > 0) {
      int count = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
      if (count < 0) {
        if (remaining > 1L << 40) return;
        throw new IOException("The photo ended too soon");
      }
      output.write(buffer, 0, count);
      remaining -= count;
    }
  }

  private static void skip(InputStream in, long remaining) throws IOException {
    while (remaining > 0) {
      long skipped = in.skip(remaining);
      if (skipped <= 0) throw new IOException("The photo ended too soon");
      remaining -= skipped;
    }
  }

  /**
   * Compares every byte of both files except the XMP part.
   */
  private static boolean sameOutside(File first, File second, int at, int lenA, int lenB) throws IOException {
    try (InputStream firstIn = new BufferedInputStream(new FileInputStream(first), 1 << 16);
        InputStream secondIn = new BufferedInputStream(new FileInputStream(second), 1 << 16)) {
      for (int index = 0; index < at; index++) if (firstIn.read() != secondIn.read()) return false;
      skip(firstIn, lenA);
      skip(secondIn, lenB);
      byte[] firstBuffer = new byte[1 << 16], secondBuffer = new byte[1 << 16];
      while (true) {
        int firstCount = full(firstIn, firstBuffer), secondCount = full(secondIn, secondBuffer);
        if (firstCount != secondCount) return false;
        for (int index = 0; index < firstCount; index++) if (firstBuffer[index] != secondBuffer[index]) return false;
        if (firstCount < firstBuffer.length) return true;
      }
    }
  }

  private static int full(InputStream in, byte[] buffer) throws IOException {
    int filled = 0;
    while (filled < buffer.length) {
      int count = in.read(buffer, filled, buffer.length - filled);
      if (count < 0) break;
      filled += count;
    }
    return filled;
  }

  /**
   * The parts of a JPEG header that matter here. Positions include the two marker bytes.
   */
  private static final class Jpeg {
    int xmpAt = -1, xmpLen, insertAt = 2;
    boolean fixedSize; // an index of further pictures comes before the XMP part, so its size must not change
    String  packet;

    static Jpeg parse(File photo) throws IOException {
      try (RandomAccessFile in = new RandomAccessFile(photo, "r")) {
        if (in.length() < 4 || in.readUnsignedShort() != 0xFFD8) return null;
        Jpeg    jpeg    = new Jpeg();
        boolean leading = true, mpf = false;
        while (true) {
          long at = in.getFilePointer();
          if (at > BIG || in.readUnsignedByte() != 0xFF) return null;
          int marker = in.readUnsignedByte();
          if (marker == 0xFF) {
            in.seek(at + 1);
            leading = false;
            continue;
          }
          if (marker == 0xDA || marker == 0xD9) return jpeg;
          if (marker == 0 || marker == 1 || marker >= 0xD0 && marker <= 0xD8) return null;
          int len = in.readUnsignedShort();
          if (len < 2 || at + 2 + len > in.length()) return null;
          byte[] data = new byte[Math.min(len - 2, marker == 0xE1 ? len - 2 : 4)];
          in.readFully(data);
          boolean xmp = marker == 0xE1 && starts(data, HEAD),
              exif = marker == 0xE1 && starts(data, "Exif".getBytes(StandardCharsets.US_ASCII));
          if (marker == 0xE2 && starts(data, "MPF".getBytes(StandardCharsets.US_ASCII))) mpf = true;
          if (xmp && jpeg.xmpAt < 0) {
            jpeg.xmpAt     = (int) at;
            jpeg.xmpLen    = len + 2;
            jpeg.fixedSize = mpf;
            jpeg.packet    = decode(Arrays.copyOfRange(data, HEAD.length, data.length), photo.getName());
          }
          if (marker != 0xE0 && !exif) leading = false;
          if (leading) jpeg.insertAt = (int) at + 2 + len;
          in.seek(at + 2 + len);
        }
      } catch (java.io.EOFException exception) {
        return null;
      }
    }
  }
}
