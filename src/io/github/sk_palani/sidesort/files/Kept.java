package io.github.sk_palani.sidesort.files;

import java.io.File;
import java.util.*;
import java.util.function.Function;

/**
 * The kept photos of one folder. Each has a mark: its name, and the date and size it and its companions had when it was
 * kept. If any of these is different later, another program changed something, and the photo has to be looked at again.
 */
public final class Kept {
  private final Map<String, String> marks = new HashMap<>(); // by the name of the photo

  Kept(Set<String> saved) {
    for (String mark : saved) marks.put(mark.substring(0, mark.indexOf('/')), mark);
  }

  /**
   * Which of these photos are kept, and which of them changed since. The others are new and are left out. The list must
   * hold every photo of the folders in it, because marks of photos that are gone are forgotten.
   */
  public static Map<File, State> states(List<File> photos, Function<File, Sorter.Dir> names, Changes.Marks marks) {
    Map<File, List<File>> folders = new HashMap<>();
    for (File photo : photos) folders.computeIfAbsent(photo.getParentFile(), key -> new ArrayList<>()).add(photo);
    Map<File, State> out = new HashMap<>();
    folders.forEach((folder, inside) -> {
      Set<String> saved = marks.get(folder);
      if (saved.isEmpty()) return;
      Kept        kept  = new Kept(saved);
      Sorter.Dir  dir   = names.apply(folder);
      Set<String> there = new HashSet<>();
      for (File photo : inside) {
        there.add(photo.getName());
        State state = kept.state(dir, photo);
        if (state != null) out.put(photo, state);
      }
      kept.marks.keySet().retainAll(there);
      if (!kept.all().equals(saved)) marks.put(folder, kept.all());
    });
    return out;
  }

  /**
   * Companions are noted by what follows the shared name, so a new prefix changes nothing here.
   */
  private static String mark(Sorter.Dir dir, File photo) {
    String        stem = Sorter.stem(photo.getName());
    StringBuilder text = new StringBuilder(photo.getName() + "/" + photo.lastModified() + "/" + photo.length());
    for (String name : dir.group(stem)) {
      File file = new File(dir.dir, name);
      if (!name.equals(photo.getName()) && file.isFile())
        text.append('/').append(name.substring(stem.length())).append(':').append(file.lastModified()).append(':').append(file.length());
    }
    return text.toString();
  }

  /**
   * Null if this photo was never kept.
   */
  State state(Sorter.Dir dir, File photo) {
    String mark = marks.get(photo.getName());
    if (mark == null) return null;
    String now = mark(dir, photo);
    // Up to 2.10.0 a mark was only name and date. What such a photo and its companions are like now counts as kept.
    boolean older = mark.indexOf('/') == mark.lastIndexOf('/');
    if (older && now.startsWith(mark + "/")) marks.put(photo.getName(), now);
    else if (!mark.equals(now)) return State.CHANGED;
    return State.KEPT;
  }

  /**
   * The kept, unchanged photos among a photo and its companions. A change to one of these files concerns them all.
   */
  List<File> together(Sorter.Dir dir, File photo) {
    List<File> out = new ArrayList<>();
    if (marks.isEmpty()) return out;
    for (String name : dir.group(Sorter.stem(photo.getName()))) {
      File file = new File(dir.dir, name);
      if (state(dir, file) == State.KEPT) out.add(file);
    }
    return out;
  }

  void add(Sorter.Dir dir, File photo) {
    marks.put(photo.getName(), mark(dir, photo));
  }

  /**
   * After this app itself changed something: these photos are still kept, as they are now.
   */
  void again(Sorter.Dir dir, List<File> photos) {
    for (File photo : photos) if (photo.isFile()) add(dir, photo);
  }

  /**
   * The mark of a photo, or null if it was never kept.
   */
  String get(File photo) {
    return marks.get(photo.getName());
  }

  void set(File photo, String mark) {
    if (mark == null) marks.remove(photo.getName());
    else marks.put(photo.getName(), mark);
  }

  /**
   * Follows files that got another name in the same folder. A changed photo stays changed.
   */
  void rename(List<File[]> pairs) {
    for (File[] pair : pairs) {
      String was  = pair[0].getName();
      String mark = pair[0].getParentFile().equals(pair[1].getParentFile()) ? marks.remove(was) : null;
      if (mark != null) marks.put(pair[1].getName(), pair[1].getName() + mark.substring(was.length()));
    }
  }

  Set<String> all() {
    return new HashSet<>(marks.values());
  }

  public enum State {KEPT, CHANGED}
}
