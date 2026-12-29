package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Finding the same row again in a list that changed.
 */
public class PlaceTest {
  static void ok(boolean passed, String what) {
    if (!passed) throw new AssertionError(what);
    System.out.println("ok  " + what);
  }

  static List<File> photos(int from, int until) {
    List<File> out = new ArrayList<>();
    for (int number = from; number < until; number++) out.add(new File("/p/IMG_" + number + ".jpg"));
    return out;
  }

  public static void main(String[] args) {
    List<File> all   = photos(0, 100);
    Place      place = new Place(all.subList(40, 52), 40, 100, 7);
    ok(place.find(all) == 40, "place: nothing changed, same photo");
    List<File> more = photos(200, 230);
    more.addAll(all);
    ok(place.find(more) == 70, "place: 30 new photos above, same photo");
    List<File> fewer = new ArrayList<>(all);
    fewer.removeAll(all.subList(38, 45));
    ok(fewer.get(place.find(fewer)).equals(all.get(45)), "place: photo gone, the next one that was on the screen");
    ok(place.find(photos(300, 350)) == 20, "place: all of them gone, equally far down");
    ok(place.find(Collections.emptyList()) == 0, "place: empty folder");
    ok(new Place(all.subList(90, 100), 90, 100, 0).find(photos(300, 301)) == 0, "place: never past the end");
    ok(new Place(all.subList(0, 12), 0, 100, 0).find(more) == 0, "place: at the top stays at the top, so new photos show");
  }
}
