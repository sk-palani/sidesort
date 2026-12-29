package io.github.sk_palani.sidesort.files;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Star ratings in the standard XMP form other photo programs read. An existing .xmp file is updated; otherwise a JPEG
 * gets the rating inside it, and any other picture gets a new .xmp file. Every change is made in a separate copy that is
 * checked first and only then takes the original's place, so an interrupted or failed change leaves the original as it was.
 */
public final class Rating {
  static final         String NEW         = "new"; // undo note: there was no rating and no .xmp file before
  private static final int    MAX_SEGMENT = 65533;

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
        Integer rating = Xmp.find(Xmp.load(sidecar));
        if (rating != null) return stars(rating);
      }
      Jpeg    jpeg   = Jpeg.parse(photo);
      Integer rating = jpeg == null || !jpeg.hasXmp() ? null : Xmp.find(jpeg.packet);
      return rating == null ? 0 : stars(rating);
    } catch (IOException | RuntimeException exception) {
      return 0;
    }
  }

  private static int stars(int rating) {
    return Math.max(0, Math.min(5, rating));
  }

  // ---- Comparing pictures, whatever their rating ----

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
    return photo.length() - (jpeg == null || !jpeg.hasXmp() ? 0 : jpeg.xmpLen);
  }

  /**
   * Equal for two files only if every byte is the same, apart from the rating inside a JPEG.
   */
  static String pictureKey(File photo) throws IOException {
    Jpeg          jpeg     = header(photo);
    boolean       hasXmp   = jpeg != null && jpeg.hasXmp();
    MessageDigest digest   = sha256();
    long          position = 0;
    try (InputStream in = new FileInputStream(photo)) {
      if (hasXmp) {
        position = digest(in, digest, jpeg.xmpAt);
        if (position == jpeg.xmpAt) skip(in, jpeg.xmpLen);
      }
      position += digest(in, digest, Long.MAX_VALUE);
    }
    digest.update(("\n" + position + "\n" + (hasXmp ? Xmp.withoutRating(jpeg.packet) : "")).getBytes(StandardCharsets.UTF_8));
    StringBuilder hex = new StringBuilder();
    for (byte value : digest.digest()) hex.append(String.format("%02x", value));
    return hex.toString();
  }

  private static MessageDigest sha256() throws IOException {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException exception) {
      throw new IOException(exception);
    }
  }

  /**
   * Adds up to "most" bytes to the digest. Returns how many there were.
   */
  private static long digest(InputStream in, MessageDigest digest, long most) throws IOException {
    byte[] buffer = new byte[1 << 16];
    long   total  = 0;
    while (total < most) {
      int count = in.read(buffer, 0, (int) Math.min(buffer.length, most - total));
      if (count < 0) break;
      digest.update(buffer, 0, count);
      total += count;
    }
    return total;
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
    if (!cars.isEmpty()) writeSidecars(cars, stars);
    else if (!writeJpeg(photo, stars)) {
      File sidecar = new File(dir.dir, Sorter.stem(photo.getName()) + ".xmp");
      if (sidecar.exists()) throw new IOException("Could not create " + sidecar.getName());
      save(Xmp.fresh(stars).getBytes(StandardCharsets.UTF_8), sidecar);
      dir.add(sidecar.getName());
      if (old == 0) return NEW;
    }
    return Integer.toString(old);
  }

  /**
   * Prepares every change first, so a damaged file stops it before anything is written.
   */
  private static void writeSidecars(List<File> cars, int stars) throws IOException {
    List<byte[]> next = new ArrayList<>();
    for (File sidecar : cars)
      next.add(Xmp.edit(Xmp.load(sidecar), stars, sidecar.getName()).getBytes(StandardCharsets.UTF_8));
    for (int index = 0; index < cars.size(); index++) save(next.get(index), cars.get(index));
  }

  private static void save(byte[] bytes, File file) throws IOException {
    File temporary = temp(file);
    try {
      try (FileOutputStream output = new FileOutputStream(temporary)) {
        output.write(bytes);
        output.getFD().sync();
      }
      if (!Arrays.equals(Files.readAllBytes(temporary.toPath()), bytes))
        throw new IOException("Could not save " + file.getName());
      replace(temporary, file);
    } finally {
      temporary.delete();
    }
  }

  /**
   * Puts back the rating from an undo note. An .xmp file this app made, and nobody changed since, goes away again.
   */
  public static void undo(Sorter.Dir dir, File photo, String note) throws IOException {
    if (note.equals(NEW)) {
      List<File> cars = sidecars(dir, photo);
      if (cars.size() == 1 && Xmp.load(cars.get(0)).equals(Xmp.fresh(read(dir, photo)))) {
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

  /**
   * False if this is not a JPEG that can safely hold the rating; nothing has been changed then.
   */
  private static boolean writeJpeg(File photo, int stars) throws IOException {
    Jpeg   jpeg;
    String xmp;
    try {
      jpeg = Jpeg.parse(photo);
      if (jpeg == null) return false;
      xmp = jpeg.hasXmp() ? Xmp.edit(jpeg.packet, stars, photo.getName())
          : "<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n" + Xmp.fresh(stars) + spaces(1024) + "\n<?xpacket end=\"w\"?>";
    } catch (IOException exception) {
      return false;
    }
    byte[] part = segment(xmp, jpeg.fixedSize ? jpeg.xmpLen : -1, jpeg.xmpLen);
    if (part == null) return false;
    int at = jpeg.hasXmp() ? jpeg.xmpAt : jpeg.insertAt, oldLen = jpeg.hasXmp() ? jpeg.xmpLen : 0;
    long date      = photo.lastModified();
    File temporary = temp(photo);
    try {
      copyWith(part, photo, temporary, at, oldLen);
      if (!savedWell(photo, temporary, at, oldLen, part.length, stars))
        throw new IOException("The rating could not be saved safely, so the photo was left alone");
      temporary.setLastModified(date);
      replace(temporary, photo);
      return true;
    } finally {
      temporary.delete();
    }
  }

  /**
   * Copies a photo, with this part in place of the old one.
   */
  private static void copyWith(byte[] part, File photo, File copy, int at, int oldLen) throws IOException {
    try (InputStream in = new BufferedInputStream(new FileInputStream(photo), 1 << 16);
         FileOutputStream output = new FileOutputStream(copy)) {
      copy(in, output, at);
      output.write(part);
      skip(in, oldLen);
      copy(in, output, Long.MAX_VALUE);
      output.getFD().sync();
    }
  }

  /**
   * True only if the copy holds the rating and everything else in it is unchanged.
   */
  private static boolean savedWell(File photo, File copy, int at, int oldLen, int newLen, int stars) throws IOException {
    Jpeg saved = Jpeg.parse(copy);
    return saved != null && saved.xmpAt == at && saved.xmpLen == newLen && Xmp.hasRating(saved.packet, stars)
        && copy.length() == photo.length() - oldLen + newLen && sameOutside(photo, copy, at, oldLen, newLen);
  }

  /**
   * Builds the XMP part. Its size always changes a little if it may, so sync programs notice the edit.
   */
  private static byte[] segment(String xmp, int exact, int old) {
    int end = xmp.lastIndexOf("<?xpacket end");
    if (end < 0) end = xmp.length();
    int body  = textEnd(xmp, end);
    String head  = xmp.substring(0, body), pad = xmp.substring(body, end), tail = xmp.substring(end);
    int fixed = 4 + Jpeg.HEAD.length + utf8(head) + utf8(tail), want = exact > 0 ? exact : fixed + pad.length();
    if (exact <= 0 && want == old) want++;
    if (want > MAX_SEGMENT + 2) want = MAX_SEGMENT + 1;
    if (want < fixed) return null;
    int room = want - fixed;
    pad = room <= pad.length() ? pad.substring(0, room) : pad + spaces(room - pad.length());
    ByteArrayOutputStream output = new ByteArrayOutputStream(want);
    output.write(0xFF);
    output.write(0xE1);
    output.write((want - 2) >> 8);
    output.write(want - 2);
    for (byte[] part : new byte[][]{Jpeg.HEAD, (head + pad + tail).getBytes(StandardCharsets.UTF_8)})
      output.write(part, 0, part.length);
    return output.size() == want ? output.toByteArray() : null;
  }

  /**
   * Where the text before "end" stops and only padding follows.
   */
  private static int textEnd(String xmp, int end) {
    while (end > 0 && " \n\r\t".indexOf(xmp.charAt(end - 1)) >= 0) end--;
    return end;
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
}
