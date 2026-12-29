package io.github.sk_palani.sidesort.files;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * The parts of a JPEG header that matter for the rating. Positions include the two marker bytes.
 */
final class Jpeg {
  static final         byte[] HEAD      = (Xmp.NAMESPACE + "\0").getBytes(StandardCharsets.US_ASCII);
  private static final byte[] EXIF      = "Exif".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] PICTURES  = "MPF".getBytes(StandardCharsets.US_ASCII);
  private static final int    START     = 0xFFD8, MARKER = 0xFF, SCAN = 0xDA, END = 0xD9;
  private static final int    APP0      = 0xE0, APP1 = 0xE1, APP2 = 0xE2;
  int xmpAt = -1, xmpLen, insertAt = 2;
  boolean fixedSize; // an index of further pictures comes before the XMP part, so its size must not change
  String  packet;
  private boolean leading = true, indexed;

  private Jpeg() {
  }

  /**
   * Null if this is not a JPEG, or one with a header that can't be followed.
   */
  static Jpeg parse(File photo) throws IOException {
    try (RandomAccessFile in = new RandomAccessFile(photo, "r")) {
      if (in.length() < 4 || in.readUnsignedShort() != START) return null;
      Jpeg jpeg = new Jpeg();
      while (true) {
        long at = in.getFilePointer();
        if (at > Xmp.MAX_FILE || in.readUnsignedByte() != MARKER) return null;
        int marker = in.readUnsignedByte();
        if (marker == MARKER) { // a filler byte
          in.seek(at + 1);
          jpeg.leading = false;
          continue;
        }
        if (marker == SCAN || marker == END) return jpeg;
        if (hasNoLength(marker)) return null;
        int len = in.readUnsignedShort();
        if (len < 2 || at + 2 + len > in.length()) return null;
        byte[] data = new byte[marker == APP1 ? len - 2 : Math.min(len - 2, 4)];
        in.readFully(data);
        jpeg.add(marker, (int) at, len, data, photo.getName());
        in.seek(at + 2 + len);
      }
    } catch (EOFException exception) {
      return null;
    }
  }

  private static boolean hasNoLength(int marker) {
    return marker == 0 || marker == 1 || marker >= 0xD0 && marker <= 0xD8;
  }

  private static boolean starts(byte[] data, byte[] beginning) {
    return data.length >= beginning.length && Arrays.equals(Arrays.copyOf(data, beginning.length), beginning);
  }

  private void add(int marker, int at, int len, byte[] data, String name) throws IOException {
    if (marker == APP2 && starts(data, PICTURES)) indexed = true;
    if (marker == APP1 && xmpAt < 0 && starts(data, HEAD)) {
      xmpAt     = at;
      xmpLen    = len + 2;
      fixedSize = indexed;
      packet    = Xmp.decode(Arrays.copyOfRange(data, HEAD.length, data.length), name);
    }
    if (marker != APP0 && !(marker == APP1 && starts(data, EXIF))) leading = false;
    if (leading) insertAt = at + 2 + len; // a new XMP part goes after the first parts, where others expect it
  }

  boolean hasXmp() {
    return xmpAt >= 0;
  }
}
