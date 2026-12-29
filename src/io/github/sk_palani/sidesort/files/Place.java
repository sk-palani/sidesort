package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.util.List;

/**
 * How far a list of photos was scrolled, kept so that it can be found again after photos were added or taken away.
 */
public final class Place {
  /**
   * The photos on the screen, from the top.
   */
  public final List<File> seen;
  /**
   * Where the first of them was in the list, and how long the list was.
   */
  public final int        index, total;
  /**
   * How many pixels of the top row were scrolled away.
   */
  public final int        offset;

  public Place(List<File> seen, int index, int total, int offset) {
    this.seen   = seen;
    this.index  = index;
    this.total  = total;
    this.offset = offset;
  }

  /**
   * The photo to show in the top row now: the first one seen that is still there, or else one equally far down.
   * A list that was at the top stays there, so new photos are not missed.
   */
  public int find(List<File> photos) {
    if (index <= 0 || total <= 0 || photos.isEmpty()) return 0;
    for (File file : seen) {
      int now = photos.indexOf(file);
      if (now >= 0) return now;
    }
    return (int) Math.min(photos.size() - 1, (long) index * photos.size() / total);
  }
}
