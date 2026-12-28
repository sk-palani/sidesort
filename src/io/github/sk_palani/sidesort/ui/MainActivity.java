package io.github.sk_palani.sidesort.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import io.github.sk_palani.sidesort.R;
import io.github.sk_palani.sidesort.files.Duplicates;
import io.github.sk_palani.sidesort.files.Rating;
import io.github.sk_palani.sidesort.files.Sorter;
import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;

@SuppressWarnings("deprecation") // Plain file access is what lets photos move without a prompt each time.
public final class MainActivity extends Activity {
  private static final int LEFT = PhotoView.LEFT, RIGHT = PhotoView.RIGHT, KEEP = PhotoView.UP, TRASH = PhotoView.DOWN, PREFIX = 4;
  private static final int HOME = 0, SINGLE = 1, GRID = 2, BIN = 3, COPIES = 4;
  private static final int[]                    ICONS           = {R.drawable.ic_left,
                                                                   R.drawable.ic_right,
                                                                   R.drawable.ic_check,
                                                                   R.drawable.ic_trash};
  private static final int[]                    GLOW            = {0xFF1F6391, 0xFF2A6E3F, 0xFF7A5900, 0xFFA83B2C};
  private static final String[]                 ORDERS          = {"Newest first",
                                                                   "Oldest first",
                                                                   "By name",
                                                                   "Folder by folder"};
  private final        File                     root            = Environment.getExternalStorageDirectory();
  private final        File                     pictures        = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
  // DECISION: the trash folder keeps its first name, so photos trashed with an older version can still be restored.
  private final        File                     trashDir        = new File(pictures, ".PhotoSorterTrash");
  private final        File                     android         = new File(root, "Android");
  private final        ExecutorService          work            = Executors.newSingleThreadExecutor(); // every file change happens here, in order
  private final        ExecutorService          look            = Executors.newSingleThreadExecutor(); // loads photos, so that never delays a change
  private final        ExecutorService          thumbs          = Executors.newFixedThreadPool(3);
  private final        LruCache<String, Bitmap> cache           = new LruCache<String, Bitmap>(24 << 20) {
    @Override
    protected int sizeOf(String k, Bitmap b) {
      return b.getByteCount();
    }
  };
  private final        List<String[]>           undo            = new ArrayList<>(); // each: {kind, was, now, kind, was, now, ...}
  private final        Map<File, Integer>       ratings         = new ConcurrentHashMap<>();
  private final        Map<File, Integer>       beforeFavourite = new HashMap<>();
  private final        Map<File, Sorter.Dir>    names           = new HashMap<>(); // folder contents for display; guarded by itself
  private final        View[]                   actions         = new View[4];
  private final        TextView[]               actionText      = new TextView[4];
  private final        ImageView[]              stars           = new ImageView[5];
  private              SharedPreferences        prefs, kept;
  private Ui  ui;
  private int screen = HOME, pos;
  private volatile int               request;
  private          File              folder;
  private          List<File>        photos  = new ArrayList<>();
  private          Map<File, String> extras  = new HashMap<>(); // companions, for display: " + xmp"
  private          Set<File>         handled = new HashSet<>();
  private          boolean           asked, busy;
  private File      nextFile;               // preloaded photo; both used only on the look thread
  private Drawable  nextImage;
  private PhotoView photo;
  private PhotoGrid grid;
  private TextView  title, subtitle;
  private View                        done;
  private FrameLayout                 hint;
  private ImageView                   hintIcon;
  private TextView                    hintText;
  private int                         hintFor;
  private List<List<Duplicates.Copy>> copies; // null until a search has finished
  private boolean                     armed;

  // ---- Life cycle ----
  private View undoButton, prefixButton, restoreButton;

  private static Drawable decode(File f, int max) {
    try {
      return ImageDecoder.decodeDrawable(ImageDecoder.createSource(f), (d, info, src) -> {
        Size  s = info.getSize();
        float k = (float) max / Math.max(s.getWidth(), s.getHeight());
        if (k < 1)
          d.setTargetSize(Math.max(1, Math.round(s.getWidth() * k)), Math.max(1, Math.round(s.getHeight() * k)));
      });
    } catch (IOException | RuntimeException | OutOfMemoryError e) {
      return null;
    }
  }

  private static String problem(int failed, String error) {
    return failed == 0 ? null : failed == 1 ? error : failed + " photos were not changed: " + error;
  }

  /**
   * Recognises a kept photo by name and date, so a new photo that reuses a name is still shown.
   */
  private static String mark(File f) {
    return f.getName() + "/" + f.lastModified();
  }

  private static void enable(View b, boolean on) {
    b.setEnabled(on);
    b.setAlpha(on ? 1 : .4f);
  }

  // ---- Home ----

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    ui = new Ui(this);
    getWindow().getDecorView().setBackgroundColor(ui.bg);
    getWindow().setStatusBarColor(ui.bg);
    getWindow().setNavigationBarColor(ui.bg);
    if (!ui.dark) getWindow().getDecorView().setSystemUiVisibility(
        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    prefs = getSharedPreferences("prefs", MODE_PRIVATE);
    kept  = getSharedPreferences("kept", MODE_PRIVATE);
    loadUndo();
    if (b != null && b.getString("folder") != null) {
      folder = new File(b.getString("folder"));
      screen = b.getInt("screen");
      pos    = b.getInt("pos");
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    if (folder != null) {
      b.putString("folder", folder.getPath());
      b.putInt("screen", screen);
      b.putInt("pos", pos);
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
      if (!asked) {
        asked = true;
        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                                        Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
      } else showNoPermission();
    } else if (screen == BIN) showTrash();
    else if (folder == null) showHome();
    else if (screen == COPIES) {
      if (copies == null) showCopies();
    } else reload(pos < photos.size() ? photos.get(pos) : null); // files may have changed while away
  }

  @Override
  protected void onDestroy() {
    work.shutdown(); // lets moves already started finish
    look.shutdownNow();
    thumbs.shutdownNow();
    super.onDestroy();
  }

  @Override
  public void onBackPressed() {
    if (busy) return;
    if (grid != null && !grid.selected.isEmpty()) {
      grid.selected.clear();
      selectionChanged();
    } else if (screen != HOME) showHome();
    else super.onBackPressed();
  }

  private void leave(int next) {
    request++;
    screen = next;
    photo  = null;
    grid   = null;
    title  = subtitle = null;
    done   = undoButton = prefixButton = restoreButton = null;
    hint   = null;
    copies = null;
    Arrays.fill(actions, null);
    Arrays.fill(stars, null);
  }

  private void showNoPermission() {
    LinearLayout l = ui.column();
    l.setGravity(Gravity.CENTER);
    l.addView(center(ui.text("SideSort needs permission to move your photos.", 18, ui.text, false)));
    l.addView(ui.pill("Open settings", 0, ui.accent, ui.onAccent, v -> startActivity(new Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)))), ui.gap(-2, -2, 0, 20, 0, 0));
    setContentView(l);
  }

  private void showHome() {
    leave(HOME);
    folder = null;
    final int        r    = request;
    final List<File> mine = folders();
    LinearLayout     l    = ui.column();
    LinearLayout     top  = ui.row();
    top.setPadding(ui.dp(20), ui.dp(12), ui.dp(8), ui.dp(8));
    top.addView(ui.one(ui.text("SideSort", 28, ui.text, true)), Ui.share(-2));
    top.addView(ui.iconButton(R.drawable.ic_trash, "Trash", v -> showTrash()));
    l.addView(top);
    View add = ui.pill("Add folder", R.drawable.ic_add, ui.accent, ui.onAccent, v -> addFolder());
    add.setMinimumHeight(ui.dp(56));
    if (mine.isEmpty()) {
      LinearLayout e = ui.column();
      e.setGravity(Gravity.CENTER);
      e.setPadding(ui.dp(32), 0, ui.dp(32), ui.dp(64));
      e.addView(ui.icon(R.drawable.ic_image, Ui.alpha(ui.accent, .7f), null), new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88)));
      e.addView(center(ui.text("Nothing to sort yet", 22, ui.text, true)));
      e.addView(center(ui.text("Add a folder of photos to begin.", 16, ui.dim, false)));
      e.addView(add, ui.gap(-2, -2, 0, 24, 0, 0));
      l.addView(e, new LinearLayout.LayoutParams(-1, 0, 1));
      setContentView(l);
    } else {
      LinearLayout list = ui.column();
      list.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(16));
      for (File f : mine) list.addView(card(f, r), ui.gap(-1, -2, 0, 0, 0, 12));
      ScrollView s = new ScrollView(this);
      s.addView(list);
      l.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
      LinearLayout.LayoutParams p = ui.gap(-2, -2, 0, 8, 0, 16);
      p.gravity = Gravity.CENTER;
      l.addView(add, p);
      setContentView(l);
    }
    work.execute(() -> Sorter.purge(trashDir, System.currentTimeMillis()));
  }

  private View card(File f, int r) {
    LinearLayout c = ui.row();
    c.setPadding(ui.dp(12), ui.dp(12), ui.dp(4), ui.dp(12));
    c.setBackground(ui.touch(ui.card, 24));
    c.setOnClickListener(v -> openFolder(f));
    ImageView pic = ui.icon(R.drawable.ic_folder, ui.dim, null);
    pic.setBackgroundColor(ui.high);
    pic.setPadding(ui.dp(22), ui.dp(22), ui.dp(22), ui.dp(22));
    ui.round(pic, 16);
    c.addView(pic, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
    LinearLayout t = ui.column();
    t.setPadding(ui.dp(16), 0, ui.dp(4), 0);
    t.addView(ui.one(ui.text(f.getName(), 19, ui.text, true)));
    TextView     count = ui.text(" ", 15, ui.accent, false);
    LinearLayout state = ui.row();
    state.addView(ui.one(count));
    boolean deep = subfolders(f);
    state.addView(ui.chip(deep ? R.drawable.ic_tree : R.drawable.ic_folder, deep ? "Subfolders" : "No subfolders", deep), ui.gap(-2, -2, 12, 2, 0, 2));
    t.addView(state);
    File a = target(LEFT, f), b = target(RIGHT, f);
    t.addView(ui.one(ui.text(a == null && b == null ? label(f)
        : "←  " + (a == null ? "not set" : a.getName()) + "     " + (b == null ? "not set" : b.getName()) + "  →", 14, ui.dim, false)));
    c.addView(t, Ui.share(-2));
    c.addView(ui.iconButton(R.drawable.ic_more, "Options for " + f.getName(), v -> folderOptions(f)));
    work.execute(() -> {
      if (r != request) return;
      List<File> all   = f.isDirectory() ? Sorter.photosIn(f, skipped(f), subfolders(f)) : null;
      int        fresh = 0;
      File       first = null;
      if (all != null) for (File p : all)
        if (!marks(p.getParentFile()).contains(mark(p))) {
          fresh++;
          if (first == null) first = p;
        }
      final String s    = all == null ? "Folder not found" : fresh == 0 ? all.isEmpty() ? "No photos" : "All done" : fresh + " new";
      final File   show = first != null ? first : all == null || all.isEmpty() ? null : all.get(0);
      runOnUiThread(() -> {
        if (r != request) return;
        count.setText(s);
        if (show != null) thumbnail(show, pic, () -> {
          pic.setPadding(0, 0, 0, 0);
          pic.setImageTintList(null);
          pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        });
      });
    });
    return c;
  }

  private void addFolder() {
    browse("Add a folder to sort", root, d -> !d.equals(root), d -> {
      List<File> l = folders();
      if (!l.contains(d)) l.add(0, d);
      saveFolders(l);
      showHome();
    });
  }

  private void folderOptions(File f) {
    File    a   = target(LEFT, f), b = target(RIGHT, f);
    String  p   = prefix(f);
    boolean tap = prefixTap(f);
    ui.new Sheet(this, f.getName(), label(f))
        .setting(R.drawable.ic_left, "Swipe left goes to", a == null ? null : label(a), () -> pickFolder(LEFT, f, this::showHome))
        .setting(R.drawable.ic_right, "Swipe right goes to", b == null ? null : label(b), () -> pickFolder(RIGHT, f, this::showHome))
        .toggle(R.drawable.ic_tree, "Subfolders", "Included", "Not included", subfolders(f), on -> {
          prefs.edit().putBoolean("subfolders:" + f.getPath(), on).apply();
          showHome();
        })
        .setting(R.drawable.ic_label, "Prefix for this folder", p, () -> askPrefix(f, () -> folderOptions(f)))
        .setting(tap ? R.drawable.ic_label : R.drawable.ic_star, "Double-tap in this folder", tap ? "Adds or removes the prefix. Tap to change to favourite"
            : "Favourite (5 stars). Tap to change to prefix", () -> {
          prefs.edit().putBoolean("prefixTap:" + f.getPath(), !tap).apply();
          folderOptions(f);
        })
        .divider()
        .action(R.drawable.ic_copy, "Find duplicates", "Exact copies only", () -> {
          folder = f;
          showCopies();
        })
        .action(R.drawable.ic_close, "Remove from this list", "The photos stay where they are", () -> {
          List<File> l = folders();
          l.remove(f);
          saveFolders(l);
          showHome();
        }).show();
  }

  /**
   * The prefix belongs to one card, so each folder can have its own. Null if not set.
   */
  private String prefix(File of) {
    return prefs.getString("prefix:" + of.getPath(), null);
  }

  // ---- Loading a folder ----

  /**
   * Whether a card also covers the folders inside it.
   */
  private boolean subfolders(File of) {
    return prefs.getBoolean("subfolders:" + of.getPath(), true);
  }

  /**
   * Double-tap is favourite everywhere, except on cards where it was changed to the prefix.
   */
  private boolean prefixTap(File of) {
    return prefs.getBoolean("prefixTap:" + of.getPath(), false);
  }

  /**
   * The order of the grid, and of the photos one by one.
   */
  private int order(File of) {
    int o = prefs.getInt("order:" + of.getPath(), Sorter.NEWEST);
    return o >= 0 && o < ORDERS.length ? o : Sorter.NEWEST;
  }

  private void chooseOrder() {
    if (busy) return;
    final File f = folder;
    Ui.Sheet   s = ui.new Sheet(this, "Sort photos", "For " + f.getName() + ", also when sorting one by one");
    for (int i = 0; i < ORDERS.length; i++) {
      final int o = i;
      Runnable pick = () -> {
        if (busy || o == order(f)) return;
        prefs.edit().putInt("order:" + f.getPath(), o).apply();
        pos  = 0;
        grid = null; // so the new order starts at the top
        reload(null);
      };
      String under = o == Sorter.FOLDER ? "Oldest first in each" : null;
      if (o == order(f)) s.item(R.drawable.ic_check, ORDERS[o], under, pick);
      else s.action(0, ORDERS[o], under, pick);
    }
    s.show();
  }

  /**
   * Places never shown while sorting a folder. Its own left and right folders may be inside it (DCIM/Accepted).
   */
  private List<File> skipped(File dir) {
    List<File> out = new ArrayList<>(Arrays.asList(trashDir, android));
    for (int side : new int[]{LEFT, RIGHT}) {
      File t = target(side, dir);
      if (t != null && Sorter.inside(t, dir)) out.add(t);
    }
    return out;
  }

  private void openFolder(File f) {
    folder = f;
    photos = new ArrayList<>();
    pos    = 0;
    screen = SINGLE;
    reload(null);
  }

  // ---- Sorting screens ----

  /**
   * Reads the folder again, then shows it at the given photo if that is still there.
   */
  private void reload(File focus) {
    final int     r     = ++request;
    final File    f     = folder;
    final boolean all   = showAll();
    final int     order = order(f);
    work.execute(() -> {
      forgetNames();
      List<File>             show  = new ArrayList<>();
      Set<File>              old   = new HashSet<>();
      Map<File, String>      with  = new HashMap<>();
      Map<File, Set<String>> live  = new HashMap<>(); // handled marks are stored with the folder each photo is in
      List<File>             found = Sorter.photosIn(f, skipped(f), subfolders(f));
      Sorter.sort(found, order);
      for (File p : found) {
        File d = p.getParentFile();
        with.put(p, names(d).extras(p));
        Set<String> marks = marks(d), seen = live.computeIfAbsent(d, x -> new HashSet<>());
        boolean     k     = !marks.isEmpty() && marks.contains(mark(p));
        if (k) {
          seen.add(mark(p));
          old.add(p);
        }
        if (all || !k) show.add(p);
      }
      for (Map.Entry<File, Set<String>> e : live.entrySet()) // forget handled photos that are gone
        if (e.getValue().size() < marks(e.getKey()).size())
          kept.edit().putStringSet(e.getKey().getPath(), e.getValue()).apply();
      runOnUiThread(() -> {
        if (r != request || !f.equals(folder)) return;
        photos  = show;
        extras  = with;
        handled = old;
        ratings.clear();
        int i = focus == null ? -1 : photos.indexOf(focus);
        pos = i >= 0 ? i : Math.min(pos, Math.max(0, photos.size() - 1));
        if (screen == GRID) showGrid();
        else showSingle();
      });
    });
  }

  private boolean showAll() {
    return prefs.getBoolean("showKept", false);
  }

  /**
   * What is in a folder, read once and shared by the display threads.
   */
  private Sorter.Dir names(File d) {
    synchronized (names) {
      return names.computeIfAbsent(d, Sorter.Dir::new);
    }
  }

  private void forgetNames() {
    synchronized (names) {
      names.clear();
    }
  }

  private LinearLayout chrome(FrameLayout stage, int otherIcon, String otherName, Runnable other) {
    LinearLayout l   = ui.column();
    LinearLayout top = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", v -> onBackPressed()));
    LinearLayout t = ui.column();
    t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    t.addView(title = ui.one(ui.text("", 17, ui.text, true)));
    t.addView(subtitle = ui.one(ui.text("", 14, ui.dim, false)));
    top.addView(t, Ui.share(-2));
    CheckBox all = ui.check("Show all", showAll());
    all.setOnCheckedChangeListener((v, on) -> {
      prefs.edit().putBoolean("showKept", on).apply();
      if (!busy) reload(pos < photos.size() ? photos.get(pos) : null);
    });
    top.addView(all);
    top.addView(ui.iconButton(otherIcon, otherName, v -> {
      if (!busy) other.run();
    }));
    l.addView(top);

    hint = new FrameLayout(this);
    hint.setVisibility(View.GONE);
    LinearLayout h = ui.column();
    h.setGravity(Gravity.CENTER);
    h.addView(hintIcon = ui.icon(R.drawable.ic_check, 0xFFFFFFFF, null), new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
    hintText = ui.text("", 24, 0xFFFFFFFF, true);
    hintText.setGravity(Gravity.CENTER);
    hintText.setShadowLayer(ui.dp(6), 0, 0, 0x99000000);
    hintText.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
    h.addView(hintText);
    hint.addView(h, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
    stage.addView(hint, new FrameLayout.LayoutParams(-1, -1));
    hintFor = PhotoView.NONE;
    ui.round(stage, 20);
    l.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout tools = ui.row();
    tools.setGravity(Gravity.CENTER);
    tools.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), 0);
    tools.addView(undoButton = ui.iconButton(R.drawable.ic_undo, "Undo", v -> undoLast()));
    tools.addView(new View(this), Ui.share(1));
    for (int i = 0; i < 5; i++) {
      final int n = i + 1;
      tools.addView(stars[i] = ui.iconButton(R.drawable.ic_star_off, n + (n == 1 ? " star" : " stars"), v -> {
        List<File> c = current();
        rate(c, common(c) == n ? 0 : n); // the same star again clears the rating
      }));
      stars[i].setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
    }
    tools.addView(new View(this), Ui.share(1));
    tools.addView(prefixButton = ui.iconButton(R.drawable.ic_label, "Prefix", v -> act(PREFIX, current())));
    prefixButton.setOnLongClickListener(v -> {
      if (!busy) askPrefix(folder, () -> {
      });
      return true;
    });
    l.addView(tools);

    LinearLayout big = ui.row();
    big.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(12));
    for (int a : new int[]{LEFT, KEEP, TRASH, RIGHT}) {
      LinearLayout b = ui.column();
      b.setGravity(Gravity.CENTER);
      b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
      b.setBackground(ui.touch(Ui.alpha(ui.action[a], .16f), 20));
      b.addView(ui.icon(ICONS[a], ui.action[a], null), new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)));
      b.addView(actionText[a] = ui.one(ui.text("", 14, ui.text, false)));
      actionText[a].setGravity(Gravity.CENTER);
      b.setOnClickListener(v -> {
        if (busy) return;
        if ((a == LEFT || a == RIGHT) && target(a) == null && current().isEmpty())
          pickFolder(a, folder, () -> reload(null));
        else act(a, current());
      });
      if (a == LEFT || a == RIGHT) b.setOnLongClickListener(v -> {
        if (!busy) pickFolder(a, folder, () -> reload(pos < photos.size() ? photos.get(pos) : null));
        return true;
      });
      actions[a] = b;
      LinearLayout.LayoutParams p = Ui.share(ui.dp(68));
      p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
      big.addView(b, p);
    }
    l.addView(big);
    return l;
  }

  private void showSingle() {
    leave(SINGLE);
    FrameLayout stage = new FrameLayout(this);
    photo = new PhotoView(this, new PhotoView.Listener() {
      @Override
      public void onSwipe(int d) {
        if (!act(d, current())) photo.home(true);
      }

      @Override
      public void onDrag(int d, float p) {
        drag(d, p);
      }

      @Override
      public void onDoubleTap() {
        if (prefixTap(folder)) act(PREFIX, current());
        else favourite();
      }
    });
    stage.addView(photo);
    LinearLayout e = ui.column();
    e.setGravity(Gravity.CENTER);
    e.setPadding(ui.dp(32), 0, ui.dp(32), 0);
    done = e;
    stage.addView(e, new FrameLayout.LayoutParams(-1, -1));
    setContentView(chrome(stage, R.drawable.ic_grid, "Grid", this::showGrid));
    showPhoto();
  }

  private void showGrid() {
    int first = grid != null ? grid.getFirstVisiblePosition() : pos;
    leave(GRID);
    FrameLayout stage = new FrameLayout(this);
    grid = makeGrid(photos, false);
    stage.addView(grid);
    if (photos.isEmpty()) {
      LinearLayout e = ui.column();
      e.setGravity(Gravity.CENTER);
      message(e);
      stage.addView(e, new FrameLayout.LayoutParams(-1, -1));
    }
    LinearLayout l = chrome(stage, R.drawable.ic_image, "One by one", this::showSingle), bar = ui.row();
    bar.addView(ui.pill(ORDERS[order(folder)], R.drawable.ic_sort, ui.card, ui.text, v -> chooseOrder()), new LinearLayout.LayoutParams(-2, ui.dp(40)));
    bar.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(8));
    l.addView(bar, 1);
    setContentView(l);
    grid.setSelection(first);
    selectionChanged();
  }

  // ---- One photo ----

  /**
   * Fills the middle of the screen when there is nothing left to sort.
   */
  private void message(LinearLayout e) {
    e.removeAllViews();
    e.addView(ui.icon(R.drawable.ic_check, ui.accent, null), new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
    e.addView(center(ui.text("All done", 24, ui.text, true)));
    e.addView(center(ui.text(handled.isEmpty() ? "Nothing left to sort here." : "Tick Show all to see the "
        + handled.size() + (handled.size() == 1 ? " photo" : " photos") + " you kept here.", 16, ui.dim, false)));
  }

  private String actionName(int a) {
    if (a == KEEP) return "Keep";
    if (a == TRASH) return "Trash";
    File d = target(a);
    return d == null ? "Choose" : d.getName();
  }

  /**
   * While dragging: the photo is tinted from the side it is heading to, with an icon that grows until letting go would act.
   */
  private void drag(int d, float p) {
    if (hint == null) return;
    if (d == PhotoView.NONE || p < .15f) {
      hint.setVisibility(View.GONE);
      hintFor = PhotoView.NONE;
      armed   = false;
      return;
    }
    if (hintFor != d) {
      hintFor = d;
      armed   = false;
      GradientDrawable.Orientation[] o = {GradientDrawable.Orientation.LEFT_RIGHT,
                                          GradientDrawable.Orientation.RIGHT_LEFT,
                                          GradientDrawable.Orientation.TOP_BOTTOM,
                                          GradientDrawable.Orientation.BOTTOM_TOP};
      hint.setBackground(new GradientDrawable(o[d], new int[]{Ui.alpha(GLOW[d], .8f), 0x80101010, 0x26000000}));
      hintIcon.setImageResource(ICONS[d]);
      hintText.setText(actionName(d));
    }
    hint.animate().cancel();
    hint.setVisibility(View.VISIBLE);
    hint.setAlpha(Math.min(1, p * .9f));
    boolean now = p >= 1;
    if (now != armed) {
      armed = now;
      hintIcon.animate().scaleX(now ? 1.15f : .75f).scaleY(now ? 1.15f : .75f).setDuration(120);
      if (now) hint.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    } else if (!now) {
      hintIcon.setScaleX(.75f);
      hintIcon.setScaleY(.75f);
    }
  }

  /**
   * A short message in the middle of the photo that fades away.
   */
  private void flash(int icon, String s) {
    if (hint == null) return;
    hintFor = PhotoView.NONE;
    hint.setBackgroundColor(0x59000000);
    hintIcon.setImageResource(icon);
    hintText.setText(s);
    hint.setVisibility(View.VISIBLE);
    hint.setAlpha(1);
    hintIcon.setScaleX(.6f);
    hintIcon.setScaleY(.6f);
    hintIcon.animate().scaleX(1.1f).scaleY(1.1f).setDuration(180);
    final View h = hint;
    h.animate().alpha(0).setStartDelay(450).setDuration(250).withEndAction(() -> {
      if (hintFor == PhotoView.NONE) h.setVisibility(View.GONE);
      h.animate().setStartDelay(0);
    });
  }

  private void showPhoto() {
    final int r = ++request;
    photo.show(null);
    photo.setEnabled(false);
    if (pos >= photos.size()) pos = 0;
    refreshButtons();
    showTitle();
    done.setVisibility(photos.isEmpty() ? View.VISIBLE : View.GONE);
    if (photos.isEmpty()) {
      message((LinearLayout) done);
      return;
    }
    final File f   = photos.get(pos), after = pos + 1 < photos.size() ? photos.get(pos + 1) : null;
    final int  max = 2 * Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
    look.execute(() -> {
      if (r != request) return;
      Drawable d = f.equals(nextFile) ? nextImage : decode(f, max);
      nextFile  = null;
      nextImage = null;
      ratings.computeIfAbsent(f, x -> Rating.read(names(x.getParentFile()), x));
      runOnUiThread(() -> {
        if (r != request) return;
        photo.show(d);
        photo.setAlpha(0f); // 0f, not 0: an ImageView takes a whole number as something else
        photo.animate().alpha(1).setDuration(100);
        if (d == null) {
          LinearLayout e = (LinearLayout) done;
          e.removeAllViews();
          e.addView(center(ui.text("This picture can't be shown, but you can still sort it.", 18, ui.dim, false)));
          e.setVisibility(View.VISIBLE);
        }
        photo.setEnabled(true); // only now, so an unseen photo can't be sorted by accident
        refreshButtons();
      });
      if (after != null && r == request) {
        nextImage = decode(after, max);
        nextFile  = after;
      }
    });
  }

  // ---- Grid ----

  private void showTitle() {
    if (photos.isEmpty()) {
      title.setText(folder.getName());
      subtitle.setText(label(folder));
      return;
    }
    File f = photos.get(pos);
    title.setText(name(f) + extra(f));
    subtitle.setText(showAll() ? (pos + 1) + " of " + photos.size() + (handled.contains(f) ? "  ·  kept" : "  ·  new")
        : photos.size() + " left in " + folder.getName());
  }

  /**
   * The name, with its subfolder if it is in one: Trip/Day1/IMG_1.jpg
   */
  private String name(File f) {
    return folder != null && Sorter.inside(f, folder) ? f.getPath().substring(folder.getPath().length() + 1) : f.getName();
  }

  private String extra(File f) {
    return extras.getOrDefault(f, "");
  }

  private PhotoGrid makeGrid(List<File> items, boolean bin) {
    PhotoGrid g = new PhotoGrid(this, new PhotoGrid.Listener() {
      @Override
      public void onSelection() {
        selectionChanged();
      }

      @Override
      public void onSwipe(int d) {
        act(d, current());
      }

      @Override
      public void onDrag(int d, float p) {
        drag(d, p);
      }

      @Override
      public void onOpen(int i) {
        if (!busy) {
          pos = i;
          showSingle();
        }
      }
    });
    g.items      = items;
    g.swipes     = !bin;
    g.tapSelects = bin;
    g.setNumColumns(GridView.AUTO_FIT);
    g.setColumnWidth(ui.dp(112));
    g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    g.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    g.setSelector(new GradientDrawable());
    g.setVerticalScrollBarEnabled(false);
    g.setAdapter(new BaseAdapter() {
      @Override
      public int getCount() {
        return g.items.size();
      }

      @Override
      public Object getItem(int i) {
        return g.items.get(i);
      }

      @Override
      public long getItemId(int i) {
        return i;
      }

      @Override
      public View getView(int i, View old, ViewGroup parent) {
        Tile c = old != null ? (Tile) old : new Tile();
        File f = g.items.get(i);
        c.show(f, g.selected.contains(f), bin);
        return c;
      }
    });
    return g;
  }

  // ---- Trash ----

  /**
   * Fills in a thumbnail, and the rating for the grid. "then" runs once both are known.
   */
  private void thumbnail(File f, ImageView v, Runnable then) {
    String  key  = f.getPath();
    Bitmap  b    = cache.get(key);
    boolean same = key.equals(v.getTag()) && v.getDrawable() != null, rated = ratings.containsKey(f);
    v.setTag(key);
    if (!same) v.setImageBitmap(b);
    if (b != null && (rated || screen != GRID)) {
      if (then != null) then.run();
      return;
    }
    if (thumbs.isShutdown()) return;
    final boolean wantRating = screen == GRID;
    thumbs.execute(() -> {
      if (!key.equals(v.getTag())) return; // scrolled past already
      Bitmap t = b;
      try {
        if (t == null) t = ThumbnailUtils.createImageThumbnail(f, new Size(320, 320), null);
      } catch (IOException | RuntimeException | OutOfMemoryError e) {
        t = null;
      }
      if (t != null) cache.put(key, t);
      if (wantRating) ratings.computeIfAbsent(f, x -> Rating.read(names(x.getParentFile()), x));
      final Bitmap got = t;
      runOnUiThread(() -> {
        if (!key.equals(v.getTag())) return;
        if (got != null) v.setImageBitmap(got);
        if (then != null && (got != null || wantRating)) then.run();
        if (wantRating && screen == GRID) refreshStars();
      });
    });
  }

  private void selectionChanged() {
    ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
    int n = grid.selected.size();
    if (screen == BIN) {
      title.setText(n > 0 ? n + " selected" : "Trash");
      subtitle.setText(grid.items.isEmpty() ? "Empty" : "Deleted for good after 30 days. Tap photos to select.");
      enable(restoreButton, n > 0);
      return;
    }
    title.setText(n > 0 ? n + " selected" : folder.getName());
    subtitle.setText(n > 0 ? "Swipe a selected photo, or use the buttons" : photos.isEmpty() ? label(folder)
        : photos.size() + (showAll() ? " photos" : " left") + ". Hold one to select");
    refreshButtons();
  }

  private void showTrash() {
    leave(BIN);
    folder = null;
    final int    r   = request;
    LinearLayout l   = ui.column();
    LinearLayout top = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", v -> onBackPressed()));
    LinearLayout t = ui.column();
    t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    t.addView(title = ui.one(ui.text("", 20, ui.text, true)));
    t.addView(subtitle = ui.one(ui.text("", 14, ui.dim, false)));
    top.addView(t, Ui.share(-2));
    l.addView(top);
    grid = makeGrid(new ArrayList<>(), true);
    l.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout row = ui.row();
    row.setGravity(Gravity.CENTER);
    row.setPadding(0, ui.dp(8), 0, ui.dp(16));
    row.addView(ui.pill("Empty trash", R.drawable.ic_trash, Ui.alpha(ui.action[TRASH], .16f), ui.action[TRASH], v -> confirmEmpty()));
    row.addView(restoreButton = ui.pill("Restore", R.drawable.ic_undo, ui.accent, ui.onAccent, v -> restoreSelected()), ui.gap(-2, -2, 12, 0, 0, 0));
    l.addView(row);
    setContentView(l);
    selectionChanged();
    work.execute(() -> {
      List<File> list = Sorter.trashed(trashDir);
      runOnUiThread(() -> {
        if (r != request) return;
        grid.items = list;
        selectionChanged();
      });
    });
  }

  private void restoreSelected() {
    if (busy || grid.selected.isEmpty()) return;
    busy = true;
    final List<File> files = new ArrayList<>(grid.selected);
    work.execute(() -> {
      List<File[]> changed = new ArrayList<>();
      String       error   = null;
      int          n       = 0;
      for (File f : files)
        try {
          changed.addAll(Sorter.restore(f));
          n++;
        } catch (IOException | RuntimeException e) {
          error = e.getMessage();
        }
      tellGallery(changed);
      finishTrash(error != null ? error : n + " put back where they came from");
    });
  }

  // ---- Duplicates ----

  private void confirmEmpty() {
    if (busy || grid.items.isEmpty()) return;
    final List<File> files = new ArrayList<>(grid.items);
    ui.new Sheet(this, "Empty trash?", files.size() + (files.size() == 1 ? " photo" : " photos")
        + ", and any files with the same names, will be deleted for good. This can't be undone.")
        .button("Cancel", false, null)
        .button("Delete for good", true, () -> {
          busy = true;
          work.execute(() -> {
            int n = 0;
            for (File f : files) if (Sorter.deleteForever(f, trashDir)) n++;
            finishTrash(n + " deleted");
          });
        }).show();
  }

  private void finishTrash(String s) {
    runOnUiThread(() -> {
      busy = false;
      toast(s);
      if (screen == BIN) showTrash();
    });
  }

  private void showCopies() {
    leave(COPIES);
    final int    r   = request;
    final File   f   = folder;
    LinearLayout l   = ui.column();
    LinearLayout top = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", v -> onBackPressed()));
    LinearLayout t = ui.column();
    t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    t.addView(title = ui.one(ui.text("Duplicates in " + f.getName(), 20, ui.text, true)));
    t.addView(subtitle = ui.one(ui.text("Looking for exact copies…", 14, ui.dim, false)));
    top.addView(t, Ui.share(-2));
    top.addView(undoButton = ui.iconButton(R.drawable.ic_undo, "Undo", v -> undoLast()));
    enable(undoButton, !undo.isEmpty());
    l.addView(top);
    FrameLayout stage = new FrameLayout(this);
    l.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(l);
    look.execute(() -> {
      List<File> sorted = new ArrayList<>();
      for (int side : new int[]{LEFT, RIGHT}) if (target(side, f) != null) sorted.add(target(side, f));
      int[] shown = {-1};
      List<List<Duplicates.Copy>> found = Duplicates.find(Sorter.photosIn(f, Arrays.asList(trashDir, android), subfolders(f)), sorted, () -> r != request, p -> {
        if (p == shown[0]) return;
        shown[0] = p;
        runOnUiThread(() -> {
          if (r == request && copies == null) subtitle.setText("Comparing photos… " + p + "%");
        });
      });
      if (found != null) runOnUiThread(() -> {
        if (r == request) showFound(l, stage, found);
      });
    });
  }

  private void showFound(LinearLayout l, FrameLayout stage, List<List<Duplicates.Copy>> found) {
    copies = found;
    if (found.isEmpty()) {
      subtitle.setText(label(folder));
      LinearLayout e = ui.column();
      e.setGravity(Gravity.CENTER);
      e.addView(ui.icon(R.drawable.ic_check, ui.accent, null), new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
      e.addView(center(ui.text("No exact copies", 24, ui.text, true)));
      stage.addView(e, new FrameLayout.LayoutParams(-1, -1));
      return;
    }
    LinearLayout go = ui.pill("", R.drawable.ic_trash, ui.accent, ui.onAccent, v -> trashCopies());
    go.setMinimumHeight(ui.dp(56));
    TextView goText = (TextView) go.getChildAt(1);
    Runnable count = () -> {
      int  n    = 0;
      long size = 0;
      for (List<Duplicates.Copy> s : found)
        for (Duplicates.Copy c : s)
          if (!c.keep) {
            n++;
            size += c.file.length();
          }
      subtitle.setText(found.size() + (found.size() == 1 ? " set. " : " sets. ") + "Tap a photo to keep or trash it");
      goText.setText("Move " + n + (n == 1 ? " copy" : " copies") + " to trash  ·  " + Formatter.formatShortFileSize(this, size));
      enable(go, n > 0);
    };
    ListView list = new ListView(this);
    list.setDivider(null);
    list.setSelector(new GradientDrawable());
    list.setPadding(ui.dp(12), 0, ui.dp(12), 0);
    list.setAdapter(new BaseAdapter() {
      @Override
      public int getCount() {
        return found.size();
      }

      @Override
      public Object getItem(int i) {
        return found.get(i);
      }

      @Override
      public long getItemId(int i) {
        return i;
      }

      @Override
      public View getView(int i, View old, ViewGroup parent) {
        List<Duplicates.Copy> set = found.get(i);
        LinearLayout          row = ui.row();
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        for (Duplicates.Copy c : set)
          row.addView(copyTile(c, () -> {
            int keeping = 0;
            for (Duplicates.Copy x : set) if (x.keep) keeping++;
            if (c.keep && keeping == 1) {
              toast("One copy always stays. Tap another one first to keep that instead.");
              return;
            }
            c.keep = !c.keep;
            count.run();
            notifyDataSetChanged();
          }));
        HorizontalScrollView s = new HorizontalScrollView(MainActivity.this);
        s.setHorizontalScrollBarEnabled(false);
        s.setBackground(ui.shape(ui.card, 24));
        ui.round(s, 24);
        s.addView(row);
        FrameLayout outer = new FrameLayout(MainActivity.this);
        outer.setPadding(0, 0, 0, ui.dp(12));
        outer.addView(s, new FrameLayout.LayoutParams(-1, -2));
        return outer;
      }
    });
    stage.addView(list);
    LinearLayout.LayoutParams p = ui.gap(-2, -2, 0, 8, 0, 16);
    p.gravity = Gravity.CENTER;
    l.addView(go, p);
    count.run();
  }

  // ---- Actions ----

  private View copyTile(Duplicates.Copy c, Runnable tap) {
    int          color = ui.action[c.keep ? KEEP : TRASH];
    LinearLayout t     = ui.column();
    t.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    t.setBackground(ui.touch(c.keep ? Ui.alpha(color, .16f) : 0, 18));
    ImageView pic = ui.icon(0, 0, null);
    pic.setImageTintList(null);
    pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
    pic.setBackgroundColor(ui.high);
    pic.setAlpha(c.keep ? 1f : .5f);
    ui.round(pic, 14);
    t.addView(pic, new LinearLayout.LayoutParams(ui.dp(148), ui.dp(120)));
    LinearLayout state = ui.row();
    state.setPadding(ui.dp(2), ui.dp(8), 0, 0);
    state.addView(ui.icon(ICONS[c.keep ? KEEP : TRASH], color, null), new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
    TextView s = ui.text("  " + (c.keep ? "Keep" : "Trash") + (c.rating > 0 ? "   ★" + c.rating : "") + (c.notes ? "   xmp" : ""), 14, color, true);
    state.addView(ui.one(s));
    t.addView(state);
    t.addView(ui.one(ui.text(c.file.getName(), 14, ui.text, false)), new LinearLayout.LayoutParams(ui.dp(148), -2));
    t.addView(ui.one(ui.text(c.file.getParentFile().equals(folder) ? folder.getName() : name(c.file.getParentFile()), 13, ui.dim, false)), new LinearLayout.LayoutParams(ui.dp(148), -2));
    t.addView(ui.text(DateFormat.getMediumDateFormat(this).format(new java.util.Date(c.date)), 13, ui.dim, false));
    t.setContentDescription((c.keep ? "Keep " : "Trash ") + name(c.file));
    t.setOnClickListener(v -> {
      if (!busy) tap.run();
    });
    thumbnail(c.file, pic, null);
    return t;
  }

  private void trashCopies() {
    if (busy || copies == null) return;
    busy = true;
    final List<List<Duplicates.Copy>> sets = copies;
    subtitle.setText("Checking once more and moving…");
    work.execute(() -> {
      List<String> ops     = new ArrayList<>();
      List<File[]> changed = new ArrayList<>();
      String       error   = null;
      int          failed  = 0;
      for (List<Duplicates.Copy> s : sets)
        for (Duplicates.Copy c : s) {
          if (c.keep) continue;
          List<Duplicates.Copy> one = new ArrayList<>(); // this copy and the kept ones
          for (Duplicates.Copy x : s) if (x.keep || x == c) one.add(x);
          try {
            for (List<File[]> moved : Duplicates.trash(one, trashDir, System.currentTimeMillis())) {
              Collections.addAll(ops, "trash", moved.get(0)[0].getPath(), moved.get(0)[1].getPath());
              changed.addAll(moved);
            }
          } catch (IOException | RuntimeException e) {
            failed++;
            error = e.getMessage();
          }
        }
      forgetNames();
      tellGallery(changed);
      final String problem = problem(failed, error);
      runOnUiThread(() -> {
        busy = false;
        remember(ops);
        int n = ops.size() / 3;
        toast(problem != null ? problem : n + (n == 1 ? " copy" : " copies") + " moved to trash. Undo puts them back.");
        if (screen == COPIES) showCopies();
      });
    });
  }

  private List<File> current() {
    if (screen == GRID) return new ArrayList<>(grid.selected);
    return photo != null && photo.isEnabled() && pos < photos.size()
        ? Collections.singletonList(photos.get(pos)) : Collections.emptyList();
  }

  private void refreshButtons() {
    if (undoButton == null) return;
    if (actions[0] == null) {
      enable(undoButton, !busy && !undo.isEmpty());
      return;
    } // the duplicates screen has only Undo
    boolean any = !busy && !current().isEmpty();
    for (int a = 0; a < 4; a++) {
      actionText[a].setText(actionName(a));
      actions[a].setContentDescription(actionName(a));
      actions[a].setAlpha(any ? 1 : .45f); // still pressable, so a missing folder can always be chosen
    }
    enable(prefixButton, any);
    String  prefix = prefix(folder);
    boolean on     = any && prefix != null;
    if (on) for (File f : current()) on &= Sorter.hasPrefix(f, prefix);
    ((ImageView) prefixButton).setImageTintList(ColorStateList.valueOf(on ? ui.accent : ui.text)); // lit like the stars
    enable(undoButton, !busy && !undo.isEmpty());
    refreshStars();
  }

  private void refreshStars() {
    if (stars[0] == null) return;
    List<File> c = current();
    int        n = common(c);
    for (int i = 0; i < 5; i++) {
      stars[i].setImageResource(i < n ? R.drawable.ic_star : R.drawable.ic_star_off);
      stars[i].setImageTintList(ColorStateList.valueOf(i < n ? ui.accent : ui.dim));
      enable(stars[i], !busy && !c.isEmpty());
    }
  }

  /**
   * The rating all these photos share, or 0.
   */
  private int common(List<File> files) {
    int n = -1;
    for (File f : files) {
      int r = ratings.getOrDefault(f, 0);
      if (n >= 0 && r != n) return 0;
      n = r;
    }
    return Math.max(0, n);
  }

  private void favourite() {
    List<File> c = current();
    if (busy || c.isEmpty()) return;
    File f   = c.get(0);
    int  now = ratings.getOrDefault(f, 0);
    if (now == 5) {
      int back = beforeFavourite.getOrDefault(f, 0);
      flash(R.drawable.ic_star_off, back == 0 ? "Not favourite" : back + (back == 1 ? " star" : " stars"));
      rate(c, back);
    } else {
      beforeFavourite.put(f, now);
      flash(R.drawable.ic_star, "Favourite");
      rate(c, 5);
    }
  }

  private void rate(List<File> files, int n) {
    if (busy || files.isEmpty()) return;
    busy = true;
    work.execute(() -> {
      Map<File, Sorter.Dir> dirs    = new HashMap<>();
      List<String>          ops     = new ArrayList<>();
      List<File[]>          changed = new ArrayList<>();
      Map<File, String>     with    = new HashMap<>();
      Set<File>             ok      = new HashSet<>();
      String                error   = null;
      int                   failed  = 0;
      for (File f : files)
        try {
          Sorter.Dir d    = dirs.computeIfAbsent(f.getParentFile(), Sorter.Dir::new);
          String     note = Rating.write(d, f, n);
          ok.add(f);
          if (note == null) continue;
          Collections.addAll(ops, "rate", f.getPath(), note);
          changed.add(new File[]{f, f});
          with.put(f, d.extras(f));
        } catch (IOException | RuntimeException e) {
          failed++;
          error = e.getMessage();
        }
      forgetNames();
      tellGallery(changed);
      final String problem = problem(failed, error);
      runOnUiThread(() -> {
        busy = false;
        remember(ops);
        for (File f : ok) ratings.put(f, n);
        extras.putAll(with);
        if (problem != null) {
          toast(problem);
          if (hint != null) hint.setVisibility(View.GONE);
        }
        if (screen == GRID) selectionChanged();
        else if (screen == SINGLE) {
          showTitle();
          refreshButtons();
        }
      });
    });
  }

  private void remember(List<String> ops) {
    if (ops.isEmpty()) return;
    undo.add(ops.toArray(new String[0]));
    saveUndo();
  }

  /**
   * Returns false if nothing was started.
   */
  private boolean act(int a, List<File> chosen) {
    if (busy || chosen.isEmpty()) return false;
    final File   to     = a == LEFT || a == RIGHT ? target(a) : null;
    final String prefix = prefix(folder);
    if ((a == LEFT || a == RIGHT) && to == null) {
      pickFolder(a, folder, () -> {
        File dir = target(a);
        if (Sorter.inside(dir, folder)) { // photos already in the chosen folder no longer need sorting
          File now = pos < photos.size() ? photos.get(pos) : null;
          photos.removeIf(f -> Sorter.inside(f, dir));
          if (grid != null) grid.selected.removeIf(f -> Sorter.inside(f, dir));
          pos = Math.max(0, photos.indexOf(now));
        }
        if (!act(a, chosen)) reload(null);
      });
      return false;
    }
    if (a == PREFIX && prefix == null) {
      askPrefix(folder, () -> act(a, chosen));
      return false;
    }
    final List<File> files = new ArrayList<>(chosen);
    // The chosen folder may itself hold some of these photos; they are already in place.
    if (to != null && Sorter.inside(to, folder)) files.removeIf(f -> Sorter.inside(f, to));
    if (files.isEmpty()) return false;
    busy = true;
    refreshButtons();
    final boolean flying = screen == SINGLE && a != PREFIX;
    if (flying) photo.fly(a);
    final long start = System.currentTimeMillis();
    final File here  = folder;
    work.execute(() -> {
      List<String> ops     = new ArrayList<>();       // one entry per photo, for undo
      List<File[]> changed = new ArrayList<>();   // every file moved, companions included
      Set<File>    did     = new HashSet<>();
      String       error   = null;
      int          failed  = 0;
      boolean      add     = false;
      if (a == PREFIX) for (File f : files) add |= !Sorter.hasPrefix(f, prefix); // mixed: add to the rest
      Map<File, Set<String>> kepts = new HashMap<>();
      Map<File, Sorter.Dir>  dirs  = new HashMap<>();
      for (File f : files)
        try {
          if (did.contains(f)) continue; // already went along with a photo of the same name
          List<File[]> moved;
          File         in    = f.getParentFile();
          Set<String>  marks = kepts.computeIfAbsent(in, d -> new HashSet<>(marks(d)));
          Sorter.Dir   from  = a == KEEP ? null : dirs.computeIfAbsent(in, Sorter.Dir::new);
          if (a == KEEP) {
            marks.add(mark(f));
            moved = Collections.singletonList(new File[]{f, f});
          } else if (a == TRASH) moved = Sorter.trash(from, f, trashDir, System.currentTimeMillis());
          else if (a == PREFIX) moved = Sorter.setPrefix(from, f, prefix, add);
          else
            moved = Sorter.move(from, f, dirs.computeIfAbsent(Sorter.sameTree(f, here, to), Sorter.Dir::new), Sorter.stem(f.getName()));
          if (moved.isEmpty()) continue;
          for (File[] m : moved) {
            did.add(m[0]);
            changed.add(m);
            if (a == PREFIX && marks.remove(m[0].getName() + "/" + m[1].lastModified()))
              marks.add(mark(m[1]));
          }
          Collections.addAll(ops, a == KEEP ? "keep" : a == TRASH ? "trash" : "move", f.getPath(), moved.get(0)[1].getPath());
        } catch (IOException | RuntimeException e) {
          failed++;
          error = e.getMessage();
        }
      if (a == KEEP || a == PREFIX) for (Map.Entry<File, Set<String>> e : kepts.entrySet())
        kept.edit().putStringSet(e.getKey().getPath(), e.getValue()).apply();
      forgetNames();
      if (a != KEEP) tellGallery(changed);
      final String problem = problem(failed, error);
      final long   wait    = flying ? Math.max(0, start + PhotoView.FLY - System.currentTimeMillis()) : 0;
      getWindow().getDecorView().postDelayed(() -> acted(a, ops, changed, problem), wait);
    });
    return true;
  }

  private void acted(int a, List<String> ops, List<File[]> changed, String problem) {
    busy = false;
    remember(ops);
    if (problem != null) toast(problem);
    if (screen != SINGLE && screen != GRID) return;
    if (a == PREFIX) {
      for (File[] m : changed) {
        File was = m[0], now = m[1];
        if (extras.containsKey(was)) extras.put(now, extras.remove(was));
        if (ratings.containsKey(was)) ratings.put(now, ratings.remove(was));
        if (handled.remove(was)) handled.add(now);
        int at = photos.indexOf(was);
        if (at >= 0) photos.set(at, now);
        if (grid != null && grid.selected.remove(was)) grid.selected.add(now);
      }
    } else {
      Set<File> gone = new HashSet<>();
      for (File[] m : changed) gone.add(m[0]);
      if (a == KEEP) handled.addAll(gone);
      else handled.removeAll(gone);
      if (a == KEEP && showAll()) pos++; // stays in the list, so go on to the next
      else photos.removeAll(gone);
      if (grid != null) grid.selected.removeAll(gone);
    }
    if (screen == GRID) {
      if (photos.isEmpty()) showGrid();
      else selectionChanged();
    } else if (a == PREFIX || ops.isEmpty()) {
      photo.home(true);
      showTitle();
      refreshButtons();
    } else showPhoto();
  }

  // ---- Choosing folders and the prefix ----

  private void undoLast() {
    if (busy || undo.isEmpty()) return;
    final String[] u = undo.remove(undo.size() - 1);
    busy = true;
    refreshButtons();
    work.execute(() -> {
      List<File[]>          changed = new ArrayList<>();
      Map<File, Sorter.Dir> dirs    = new HashMap<>();
      String                error   = null;
      File                  back    = null;
      for (int i = u.length - 3; i >= 0; i -= 3)
        try {
          File        was   = new File(u[i + 1]), now = new File(u[i + 2]);
          String      key   = was.getParent();
          Set<String> marks = new HashSet<>(kept.getStringSet(key, Collections.emptySet()));
          if (u[i].equals("keep")) {
            marks.remove(mark(was));
            back = was;
          } else if (u[i].equals("rate")) {
            Rating.undo(dirs.computeIfAbsent(was.getParentFile(), Sorter.Dir::new), was, u[i + 2]);
            changed.add(new File[]{was, was});
            back = was;
          } else {
            List<File[]> moved = u[i].equals("trash") ? Sorter.restore(now)
                : Sorter.putBack(dirs.computeIfAbsent(now.getParentFile(), Sorter.Dir::new), now,
                dirs.computeIfAbsent(was.getParentFile(), Sorter.Dir::new), Sorter.stem(was.getName()));
            for (File[] m : moved)
              if (marks.remove(m[0].getName() + "/" + m[1].lastModified())) marks.add(mark(m[1]));
            changed.addAll(moved);
            back = moved.get(0)[1];
          }
          kept.edit().putStringSet(key, marks).apply();
        } catch (IOException | RuntimeException e) {
          error = e.getMessage();
        }
      tellGallery(changed);
      final String problem = error;
      final File   focus   = back;
      runOnUiThread(() -> {
        busy = false;
        saveUndo(); // only now, so an interrupted undo can be tried again
        if (problem != null) toast(problem);
        if (folder == null) return;
        if (screen == COPIES) {
          showCopies();
          return;
        }
        if (focus != null && !Sorter.inside(focus, folder))
          toast("Put back in " + label(focus.getParentFile()));
        reload(focus);
      });
    });
  }

  private List<File> folders() {
    List<File> out = new ArrayList<>();
    try {
      JSONArray a = new JSONArray(prefs.getString("folders", "[]"));
      for (int i = 0; i < a.length(); i++) out.add(new File(a.getString(i)));
    } catch (JSONException e) {
      out.clear();
    }
    return out;
  }

  private void saveFolders(List<File> l) {
    JSONArray a = new JSONArray();
    for (File f : l) a.put(f.getPath());
    prefs.edit().putString("folders", a.toString()).apply();
  }

  private File target(int side) {
    return target(side, folder);
  }

  private File target(int side, File dir) {
    String p = prefs.getString((side == LEFT ? "left:" : "right:") + dir.getPath(), null);
    return p == null ? null : new File(p);
  }

  private void pickFolder(int side, File of, Runnable then) {
    File now = target(side, of);
    browse(side == LEFT ? "Swipe left goes to" : "Swipe right goes to",
        now != null && now.isDirectory() ? now : pictures.isDirectory() ? pictures : root,
        d -> !d.equals(of) && !d.equals(root), d -> {
          prefs.edit().putString((side == LEFT ? "left:" : "right:") + of.getPath(), d.getPath()).apply();
          then.run();
        });
  }

  private void browse(String what, File dir, Predicate<File> allowed, Consumer<File> use) {
    List<File> subs = new ArrayList<>();
    File[]     all  = dir.listFiles();
    if (all != null) for (File f : all)
      if (f.isDirectory() && !f.getName().startsWith(".") && !f.equals(android)) subs.add(f);
    Collections.sort(subs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
    Ui.Sheet s = ui.new Sheet(this, what, label(dir));
    if (!dir.equals(root))
      s.item(R.drawable.ic_up, "Up to " + label(dir.getParentFile()), null, () -> browse(what, dir.getParentFile(), allowed, use));
    for (File f : subs) s.item(R.drawable.ic_folder, f.getName(), null, () -> browse(what, f, allowed, use));
    s.button("New folder", false, () -> newFolder(what, dir, allowed, use));
    if (allowed.test(dir)) s.button("Use this folder", true, () -> use.accept(dir));
    s.show();
  }

  private void newFolder(String what, File dir, Predicate<File> allowed, Consumer<File> use) {
    EditText e = input("");
    Ui.Sheet s = ui.new Sheet(this, "New folder", "In " + label(dir));
    s.body.addView(e);
    s.button("Cancel", false, () -> browse(what, dir, allowed, use)).button("Create", true, () -> {
      String n = e.getText().toString().trim();
      File   f = new File(dir, n);
      if (Sorter.validPrefix(n) && (f.isDirectory() || f.mkdir())) browse(what, f, allowed, use);
      else {
        toast("That name can't be used");
        browse(what, dir, allowed, use);
      }
    }).show();
  }

  // ---- Small helpers ----

  private void askPrefix(File of, Runnable then) {
    String   now = prefix(of), key = "prefix:" + of.getPath();
    EditText e   = input(now != null ? now : prefs.getString("prefix", "")); // suggests the one older versions shared
    Ui.Sheet s   = ui.new Sheet(this, "Prefix for " + of.getName(), "Added to the start of file names. FAV_ turns IMG_1.jpg into FAV_IMG_1.jpg");
    s.body.addView(e);
    s.button("Cancel", false, null);
    if (now != null) s.button("Clear", false, () -> prefs.edit().remove(key).apply());
    s.button("Save", true, () -> {
      String p = e.getText().toString();
      if (!Sorter.validPrefix(p)) {
        toast("Use 1 to 40 characters, without / \\ : * ? \" < > | or a dot at the start");
        return;
      }
      prefs.edit().putString(key, p).apply();
      then.run();
    }).show();
  }

  private Set<String> marks(File dir) {
    return kept.getStringSet(dir.getPath(), Collections.emptySet());
  }

  private String label(File f) {
    return f.equals(root) ? "Main storage" : f.getPath().startsWith(root.getPath() + "/")
        ? f.getPath().substring(root.getPath().length() + 1) : f.getPath();
  }

  /**
   * Lets gallery apps know, so they show each photo in its new place.
   */
  private void tellGallery(Collection<File[]> changed) {
    Set<String> paths = new HashSet<>();
    for (File[] m : changed) for (File f : m) if (!Sorter.inside(f, trashDir)) paths.add(f.getPath());
    if (!paths.isEmpty())
      MediaScannerConnection.scanFile(getApplicationContext(), paths.toArray(new String[0]), null, null);
  }

  private void saveUndo() {
    while (undo.size() > 100) undo.remove(0);
    JSONArray a = new JSONArray();
    for (String[] u : undo) a.put(new JSONArray(Arrays.asList(u)));
    prefs.edit().putString("undo", a.toString()).apply();
  }

  private void loadUndo() {
    try {
      JSONArray a = new JSONArray(prefs.getString("undo", "[]"));
      for (int i = 0; i < a.length(); i++) {
        JSONArray u = a.getJSONArray(i);
        String[]  s = new String[u.length()];
        for (int j = 0; j < s.length; j++) s[j] = u.getString(j);
        undo.add(s);
      }
    } catch (JSONException e) {
      undo.clear();
    }
  }

  private void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  private TextView center(TextView t) {
    t.setGravity(Gravity.CENTER);
    t.setPadding(0, ui.dp(8), 0, 0);
    return t;
  }

  private EditText input(String s) {
    EditText e = new EditText(this);
    e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    e.setText(s);
    e.setSelection(s.length());
    e.setTextSize(18);
    e.setTextColor(ui.text);
    e.setBackground(ui.shape(ui.high, 16));
    e.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
    return e;
  }

  private final class Tile extends LinearLayout {
    private final ImageView pic = ui.icon(0, 0, null), badge = ui.icon(R.drawable.ic_check, ui.onAccent, null);
    private final ImageView label = ui.icon(R.drawable.ic_label, ui.bg, "Prefixed"), star = ui.icon(R.drawable.ic_star, ui.onAccent, null);
    private final TextView count = ui.text("", 13, ui.bg, true), text = ui.one(ui.text("", 12, ui.text, false));
    private final LinearLayout rated = ui.row(), marks = ui.row();
    private final FrameLayout frame = new FrameLayout(MainActivity.this);

    Tile() {
      super(MainActivity.this);
      setOrientation(VERTICAL);
      setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      pic.setImageTintList(null);
      pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
      pic.setBackgroundColor(ui.card);
      ui.round(pic, 14);
      frame.addView(pic, new FrameLayout.LayoutParams(-1, ui.dp(112)));
      badge.setBackground(ui.shape(ui.accent, 12));
      badge.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.TOP | Gravity.END);
      p.setMargins(0, ui.dp(6), ui.dp(6), 0);
      frame.addView(badge, p);
      // What double-tap or the buttons did, on the picture itself: a star for the rating, a label for the prefix.
      rated.setGravity(Gravity.CENTER);
      rated.setMinimumWidth(ui.dp(24));
      rated.addView(star, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
      rated.addView(count, ui.gap(-2, -2, 3, 0, 2, 0));
      marks.addView(rated, ui.gap(-2, ui.dp(24), 0, 0, 4, 0));
      label.setBackground(ui.shape(ui.text, 12));
      label.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      marks.addView(label, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
      FrameLayout.LayoutParams m = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
      m.setMargins(ui.dp(6), 0, 0, ui.dp(6));
      frame.addView(marks, m);
      addView(frame);
      text.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      addView(text);
    }

    void show(File f, boolean on, boolean bin) {
      frame.setBackground(on ? ui.shape(ui.accent, 16) : null);
      int in = on ? ui.dp(4) : 0;
      frame.setPadding(in, in, in, in);
      boolean old = !bin && handled.contains(f);
      badge.setVisibility(on || old ? VISIBLE : GONE);
      badge.setBackground(ui.shape(on ? ui.accent : ui.high, 12));
      badge.setImageTintList(ColorStateList.valueOf(on ? ui.onAccent : ui.text));
      pic.setAlpha(old && !on ? .5f : 1f);
      text.setText(bin ? Sorter.daysLeft(f, System.currentTimeMillis()) + " days left" : name(f) + extra(f));
      String prefix = bin ? null : prefix(folder);
      label.setVisibility(prefix != null && Sorter.hasPrefix(f, prefix) ? VISIBLE : GONE);
      Runnable rating = () -> showRating(bin ? 0 : ratings.getOrDefault(f, 0));
      rating.run();
      thumbnail(f, pic, bin ? null : rating);
    }

    /**
     * Favourite (5 stars) is a bright star; a lower rating is a plain one with its number.
     */
    private void showRating(int n) {
      boolean favourite = n == 5;
      rated.setVisibility(n > 0 ? VISIBLE : GONE);
      rated.setBackground(ui.shape(favourite ? ui.accent : ui.text, 12));
      rated.setPadding(favourite ? 0 : ui.dp(5), 0, favourite ? 0 : ui.dp(4), 0);
      star.setImageTintList(ColorStateList.valueOf(favourite ? ui.onAccent : ui.bg));
      count.setText(Integer.toString(n));
      count.setVisibility(favourite ? GONE : VISIBLE);
      rated.setContentDescription(favourite ? "Favourite" : n + (n == 1 ? " star" : " stars"));
    }
  }
}
