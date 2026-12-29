package io.github.sk_palani.sidesort.ui;

import java.io.File;
import java.util.*;

import android.content.Context;
import android.content.SharedPreferences;
import io.github.sk_palani.sidesort.files.Changes;
import io.github.sk_palani.sidesort.files.Place;
import io.github.sk_palani.sidesort.files.Sorter;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * What the app remembers: the cards with their settings, the photos kept in each folder, and the steps for undo.
 * The names of the settings must never change, or people lose what they set up.
 */
final class Cards implements Changes.Marks {
  private static final int               MOST_STEPS = 100;
  private final        SharedPreferences prefs, kept;
  private final        List<String[]>    undo = new ArrayList<>(); // each: {kind, was, now, kind, was, now, ...}

  Cards(Context context) {
    prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE);
    kept  = context.getSharedPreferences("kept", Context.MODE_PRIVATE);
    loadUndo();
  }

  // ---- The list of cards ----

  List<File> folders() {
    List<File> out = new ArrayList<>();
    try {
      JSONArray array = new JSONArray(prefs.getString("folders", "[]"));
      for (int index = 0; index < array.length(); index++) out.add(new File(array.getString(index)));
    } catch (JSONException exception) {
      out.clear();
    }
    return out;
  }

  void add(File folder) {
    List<File> list = folders();
    if (!list.contains(folder)) list.add(0, folder);
    save(list);
  }

  void remove(File folder) {
    List<File> list = folders();
    list.remove(folder);
    save(list);
  }

  private void save(List<File> list) {
    JSONArray array = new JSONArray();
    for (File file : list) array.put(file.getPath());
    prefs.edit().putString("folders", array.toString()).apply();
  }

  // ---- Settings of one card ----

  /**
   * The folder photos go to when swiped to this side, or null if not set.
   */
  File target(int side, File card) {
    String path = prefs.getString(sideKey(side, card), null);
    return path == null ? null : new File(path);
  }

  void setTarget(int side, File card, File target) {
    prefs.edit().putString(sideKey(side, card), target.getPath()).apply();
  }

  private static String sideKey(int side, File card) {
    return (side == PhotoView.LEFT ? "left:" : "right:") + card.getPath();
  }

  /**
   * The prefix belongs to one card, so each folder can have its own. Null if not set.
   */
  String prefix(File card) {
    return prefs.getString("prefix:" + card.getPath(), null);
  }

  /**
   * Sets the prefix, or clears it with null.
   */
  void setPrefix(File card, String prefix) {
    prefs.edit().putString("prefix:" + card.getPath(), prefix).apply();
  }

  /**
   * What to suggest for a card without a prefix: the one that older versions shared.
   */
  String suggestedPrefix() {
    return prefs.getString("prefix", "");
  }

  /**
   * Whether a card also covers the folders inside it.
   */
  boolean subfolders(File card) {
    return prefs.getBoolean("subfolders:" + card.getPath(), true);
  }

  void setSubfolders(File card, boolean on) {
    prefs.edit().putBoolean("subfolders:" + card.getPath(), on).apply();
  }

  /**
   * Double-tap is favourite everywhere, except on cards where it was changed to the prefix.
   */
  boolean prefixTap(File card) {
    return prefs.getBoolean("prefixTap:" + card.getPath(), false);
  }

  void setPrefixTap(File card, boolean on) {
    prefs.edit().putBoolean("prefixTap:" + card.getPath(), on).apply();
  }

  /**
   * The order of the grid, and of the photos one by one.
   */
  int order(File card) {
    int order = prefs.getInt("order:" + card.getPath(), Sorter.NEWEST);
    return order >= Sorter.NEWEST && order <= Sorter.FOLDER ? order : Sorter.NEWEST;
  }

  void setOrder(File card, int order) {
    prefs.edit().putInt("order:" + card.getPath(), order).apply();
  }

  /**
   * Whether the card was last left in the grid, and not one by one.
   */
  boolean inGrid(File card) {
    return prefs.getBoolean("grid:" + card.getPath(), false);
  }

  void setInGrid(File card, boolean on) {
    prefs.edit().putBoolean("grid:" + card.getPath(), on).apply();
  }

  /**
   * Where the grid, or the photos one by one, were left. Null if that is not known.
   */
  Place place(File card, boolean inGrid) {
    try {
      JSONObject saved = new JSONObject(prefs.getString(placeKey(card, inGrid), "{}"));
      JSONArray  names = saved.getJSONArray("seen");
      List<File> seen  = new ArrayList<>();
      for (int index = 0; index < names.length(); index++) seen.add(new File(names.getString(index)));
      return new Place(seen, saved.getInt("index"), saved.getInt("total"), saved.getInt("offset"));
    } catch (JSONException exception) {
      return null;
    }
  }

  void setPlace(File card, boolean inGrid, Place place) {
    JSONArray names = new JSONArray();
    for (File file : place.seen) names.put(file.getPath());
    try {
      prefs.edit().putString(placeKey(card, inGrid), new JSONObject().put("seen", names).put("index", place.index)
          .put("total", place.total).put("offset", place.offset).toString()).apply();
    } catch (JSONException exception) {
      forgetPlaces(card);
    }
  }

  void forgetPlaces(File card) {
    prefs.edit().remove(placeKey(card, true)).remove(placeKey(card, false)).apply();
  }

  private static String placeKey(File card, boolean inGrid) {
    return (inGrid ? "place:" : "photo:") + card.getPath();
  }

  boolean showAll() {
    return prefs.getBoolean("showKept", false);
  }

  void setShowAll(boolean on) {
    prefs.edit().putBoolean("showKept", on).apply();
  }

  // ---- Kept photos ----

  @Override
  public Set<String> get(File dir) {
    return kept.getStringSet(dir.getPath(), Collections.emptySet());
  }

  @Override
  public void put(File dir, Set<String> marks) {
    kept.edit().putStringSet(dir.getPath(), marks).apply();
  }

  // ---- Undo ----

  boolean canUndo() {
    return !undo.isEmpty();
  }

  void remember(List<String> steps) {
    if (steps.isEmpty()) return;
    undo.add(steps.toArray(new String[0]));
    saveUndo();
  }

  /**
   * Takes the last action off the list. It is only forgotten for good by saveUndo.
   */
  String[] takeLast() {
    return undo.remove(undo.size() - 1);
  }

  void saveUndo() {
    while (undo.size() > MOST_STEPS) undo.remove(0);
    JSONArray array = new JSONArray();
    for (String[] steps : undo) array.put(new JSONArray(Arrays.asList(steps)));
    prefs.edit().putString("undo", array.toString()).apply();
  }

  private void loadUndo() {
    try {
      JSONArray array = new JSONArray(prefs.getString("undo", "[]"));
      for (int index = 0; index < array.length(); index++) {
        JSONArray saved = array.getJSONArray(index);
        String[]  steps = new String[saved.length()];
        for (int step = 0; step < steps.length; step++) steps[step] = saved.getString(step);
        undo.add(steps);
      }
    } catch (JSONException exception) {
      undo.clear();
    }
  }
}
