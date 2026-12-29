package io.github.sk_palani.sidesort.files;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.xml.sax.InputSource;

/**
 * The rating inside XMP text. Only the rating changes; every other character stays as it was.
 */
final class Xmp {
  static final         String NAMESPACE = "http://ns.adobe.com/xap/1.0/";
  static final         int    MAX_FILE  = 16 << 20;
  private static final String RDF       = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
  private static final String EMPTY     = ("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"" + RDF
      + "\"><rdf:Description rdf:about=\"\"/></rdf:RDF></x:xmpmeta>").replaceAll("\\s+", "");

  private Xmp() {
  }

  // ---- Reading ----

  static String load(File file) throws IOException {
    if (file.length() > MAX_FILE) throw new IOException(file.getName() + " is too large to edit");
    return decode(Files.readAllBytes(file.toPath()), file.getName());
  }

  static String decode(byte[] bytes, String name) throws IOException {
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException exception) {
      throw new IOException(name + " could not be read, so it was left alone");
    }
  }

  /**
   * The rating as written, or null if there is none.
   */
  static Integer find(String xmp) {
    Matcher rating = rating(xmp);
    if (rating == null) return null;
    try {
      return (int) Math.floor(Double.parseDouble(rating.group(2).trim()));
    } catch (NumberFormatException exception) {
      return null;
    }
  }

  static boolean hasRating(String xmp, int stars) {
    Integer rating = find(xmp);
    return rating != null && rating == stars;
  }

  /**
   * Stands on the first rating, with its value as group 2. Null if there is none.
   */
  private static Matcher rating(String xmp) {
    for (String prefix : prefixes(xmp, NAMESPACE))
      for (Matcher matcher : new Matcher[]{attribute(xmp, prefix), element(xmp, prefix)})
        if (matcher.find()) return matcher;
    return null;
  }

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

  /**
   * The XMP text without its rating, padding or spacing; empty if it held nothing but a rating.
   */
  static String withoutRating(String xmp) {
    for (String prefix : prefixes(xmp, NAMESPACE)) {
      String quoted = Pattern.quote(prefix);
      xmp = xmp.replaceAll("\\s" + quoted + ":Rating\\s*=\\s*(\"[^\"<]*\"|'[^'<]*')", " ")
          .replaceAll("<" + quoted + ":Rating(?:\\s[^>/]*)?>[^<]*</" + quoted + ":Rating\\s*>", "")
          .replaceAll("xmlns:" + quoted + "\\s*=\\s*[\"']" + Pattern.quote(NAMESPACE) + "[\"']", "");
    }
    xmp = xmp.replaceAll("<\\?xpacket[^>]*\\?>", "").replaceAll("[\\s\\x00\uFEFF]+", "");
    return xmp.replaceAll("(?:/>|></rdf:Description>)", "/>").equals(EMPTY) ? "" : xmp;
  }

  // ---- Changing ----

  static String fresh(int stars) {
    return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n <rdf:RDF xmlns:rdf=\"" + RDF + "\">\n  <rdf:Description rdf:about=\"\" xmlns:xmp=\""
        + NAMESPACE + "\" xmp:Rating=\"" + stars + "\"/>\n </rdf:RDF>\n</x:xmpmeta>\n";
  }

  static String edit(String xmp, int stars, String name) throws IOException {
    Matcher rating = rating(xmp);
    String  out    = rating == null ? addRating(xmp, stars)
        : xmp.substring(0, rating.start(2)) + stars + xmp.substring(rating.end(2));
    if (out == null || !wellFormed(xmp) || !wellFormed(out) || !hasRating(out, stars))
      throw new IOException(name + " is not a normal XMP file, so it was left alone");
    return out;
  }

  /**
   * Adds the rating to the first description. Null if there is no description.
   */
  private static String addRating(String xmp, int stars) {
    for (String rdfPrefix : prefixes(xmp, RDF)) {
      Matcher description = Pattern.compile("<" + Pattern.quote(rdfPrefix) + ":Description(?=[\\s/>])").matcher(xmp);
      if (!description.find()) continue;
      String tag = xmp.substring(description.start(), tagEnd(xmp, description.end())), use = null, add = "";
      for (String prefix : prefixes(tag, NAMESPACE)) use = prefix;
      if (use == null) {
        use = freePrefix(tag);
        add = " xmlns:" + use + "=\"" + NAMESPACE + "\"";
      }
      return xmp.substring(0, description.end()) + add + " " + use + ":Rating=\"" + stars + "\"" + xmp.substring(description.end());
    }
    return null;
  }

  private static String freePrefix(String tag) {
    String free = "xmp";
    for (int number = 1; Pattern.compile("xmlns:" + free + "\\s*=").matcher(tag).find(); number++) free = "xmp" + number;
    return free;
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
      DocumentBuilder builder = factory.newDocumentBuilder();
      builder.setErrorHandler(null);
      builder.parse(new InputSource(new StringReader(xmp.substring(start, end + 1))));
      return true;
    } catch (Exception exception) {
      return false;
    }
  }
}
