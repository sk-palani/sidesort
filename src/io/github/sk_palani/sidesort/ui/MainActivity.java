package io.github.sk_palani.sidesort.ui;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;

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
  private final        File                     pictures        =
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
  // DECISION: the trash folder keeps its first name, so photos trashed with an older version can still be restored.
  private final        File                     trashDir        = new File(pictures, ".PhotoSorterTrash");
  private final        File                     android         = new File(root, "Android");
  private final        ExecutorService          work            = Executors.newSingleThreadExecutor(); // every file change, in order
  private final        ExecutorService          look            = Executors.newSingleThreadExecutor(); // loads photos; never delays a move
  private final        ExecutorService          thumbs          = Executors.newFixedThreadPool(3);
  private final        LruCache<String, Bitmap> cache           = new LruCache<String, Bitmap>(24 << 20) {
    @Override
    protected int sizeOf(String key, Bitmap bitmap) {
      return bitmap.getByteCount();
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

  private static Drawable decode(File photo, int max) {
    try {
      return ImageDecoder.decodeDrawable(ImageDecoder.createSource(photo), (decoder, info, src) -> {
        Size  size  = info.getSize();
        float scale = (float) max / Math.max(size.getWidth(), size.getHeight());
        if (scale < 1)
          decoder.setTargetSize(Math.max(1, Math.round(size.getWidth() * scale)), Math.max(1, Math.round(size.getHeight() * scale)));
      });
    } catch (IOException | RuntimeException | OutOfMemoryError exception) {
      return null;
    }
  }

  private static String problem(int failed, String error) {
    return failed == 0 ? null : failed == 1 ? error : failed + " photos were not changed: " + error;
  }

  /**
   * Recognises a kept photo by name and date, so a new photo that reuses a name is still shown.
   */
  private static String mark(File photo) {
    return photo.getName() + "/" + photo.lastModified();
  }

  private static void enable(View view, boolean on) {
    view.setEnabled(on);
    view.setAlpha(on ? 1 : .4f);
  }

  // ---- Home ----

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    ui = new Ui(this);
    getWindow().getDecorView().setBackgroundColor(ui.bg);
    getWindow().setStatusBarColor(ui.bg);
    getWindow().setNavigationBarColor(ui.bg);
    if (!ui.dark) getWindow().getDecorView().setSystemUiVisibility(
        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    prefs = getSharedPreferences("prefs", MODE_PRIVATE);
    kept  = getSharedPreferences("kept", MODE_PRIVATE);
    loadUndo();
    if (state != null && state.getString("folder") != null) {
      folder = new File(state.getString("folder"));
      screen = state.getInt("screen");
      pos    = state.getInt("pos");
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    if (folder != null) {
      state.putString("folder", folder.getPath());
      state.putInt("screen", screen);
      state.putInt("pos", pos);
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
    LinearLayout layout = ui.column();
    layout.setGravity(Gravity.CENTER);
    layout.addView(center(ui.text("SideSort needs permission to move your photos.", 18, ui.text, false)));
    layout.addView(ui.pill("Open settings", 0, ui.accent, ui.onAccent, view -> startActivity(new Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)))), ui.gap(-2, -2, 0, 20, 0, 0));
    setContentView(layout);
  }

  private void showHome() {
    leave(HOME);
    folder = null;
    final int        thisRequest = request;
    final List<File> mine        = folders();
    LinearLayout     layout      = ui.column();
    LinearLayout     top         = ui.row();
    top.setPadding(ui.dp(20), ui.dp(12), ui.dp(8), ui.dp(8));
    top.addView(ui.one(ui.text("SideSort", 28, ui.text, true)), Ui.share(-2));
    top.addView(ui.iconButton(R.drawable.ic_trash, "Trash", view -> showTrash()));
    layout.addView(top);
    View add = ui.pill("Add folder", R.drawable.ic_add, ui.accent, ui.onAccent, view -> addFolder());
    add.setMinimumHeight(ui.dp(56));
    if (mine.isEmpty()) {
      LinearLayout empty = ui.column();
      empty.setGravity(Gravity.CENTER);
      empty.setPadding(ui.dp(32), 0, ui.dp(32), ui.dp(64));
      empty.addView(ui.icon(R.drawable.ic_image, Ui.alpha(ui.accent, .7f), null), new LinearLayout.LayoutParams(ui.dp(88), ui.dp(88)));
      empty.addView(center(ui.text("Nothing to sort yet", 22, ui.text, true)));
      empty.addView(center(ui.text("Add a folder of photos to begin.", 16, ui.dim, false)));
      empty.addView(add, ui.gap(-2, -2, 0, 24, 0, 0));
      layout.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
      setContentView(layout);
    } else {
      LinearLayout list = ui.column();
      list.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(16));
      for (File cardFolder : mine) list.addView(card(cardFolder, thisRequest), ui.gap(-1, -2, 0, 0, 0, 12));
      ScrollView scroll = new ScrollView(this);
      scroll.addView(list);
      layout.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
      LinearLayout.LayoutParams params = ui.gap(-2, -2, 0, 8, 0, 16);
      params.gravity = Gravity.CENTER;
      layout.addView(add, params);
      setContentView(layout);
    }
    work.execute(() -> Sorter.purge(trashDir, System.currentTimeMillis()));
  }

  private View card(File cardFolder, int thisRequest) {
    LinearLayout cardView = ui.row();
    cardView.setPadding(ui.dp(12), ui.dp(12), ui.dp(4), ui.dp(12));
    cardView.setBackground(ui.touch(ui.card, 24));
    cardView.setOnClickListener(view -> openFolder(cardFolder));
    ImageView pic = ui.icon(R.drawable.ic_folder, ui.dim, null);
    pic.setBackgroundColor(ui.high);
    pic.setPadding(ui.dp(22), ui.dp(22), ui.dp(22), ui.dp(22));
    ui.round(pic, 16);
    cardView.addView(pic, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
    LinearLayout lines = ui.column();
    lines.setPadding(ui.dp(16), 0, ui.dp(4), 0);
    lines.addView(ui.one(ui.text(cardFolder.getName(), 19, ui.text, true)));
    TextView     count = ui.text(" ", 15, ui.accent, false);
    LinearLayout state = ui.row();
    state.addView(ui.one(count));
    boolean deep = subfolders(cardFolder);
    state.addView(ui.chip(deep ? R.drawable.ic_tree : R.drawable.ic_folder, deep ? "Subfolders" : "No subfolders", deep),
        ui.gap(-2, -2, 12, 2, 0, 2));
    lines.addView(state);
    File left = target(LEFT, cardFolder), right = target(RIGHT, cardFolder);
    lines.addView(ui.one(ui.text(left == null && right == null ? label(cardFolder)
        : "←  " + (left == null ? "not set" : left.getName())
        + "     " + (right == null ? "not set" : right.getName()) + "  →", 14, ui.dim, false)));
    cardView.addView(lines, Ui.share(-2));
    cardView.addView(ui.iconButton(R.drawable.ic_more, "Options for " + cardFolder.getName(), view -> folderOptions(cardFolder)));
    work.execute(() -> {
      if (thisRequest != request) return;
      List<File> all   = cardFolder.isDirectory() ? Sorter.photosIn(cardFolder, skipped(cardFolder), subfolders(cardFolder)) : null;
      int        fresh = 0;
      File       first = null;
      if (all != null) for (File photo : all)
        if (!marks(photo.getParentFile()).contains(mark(photo))) {
          fresh++;
          if (first == null) first = photo;
        }
      final String status = all == null ? "Folder not found" : fresh == 0 ? all.isEmpty() ? "No photos" : "All done" : fresh + " new";
      final File   show   = first != null ? first : all == null || all.isEmpty() ? null : all.get(0);
      runOnUiThread(() -> {
        if (thisRequest != request) return;
        count.setText(status);
        if (show != null) thumbnail(show, pic, () -> {
          pic.setPadding(0, 0, 0, 0);
          pic.setImageTintList(null);
          pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        });
      });
    });
    return cardView;
  }

  private void addFolder() {
    browse("Add a folder to sort", root, dir -> !dir.equals(root), dir -> {
      List<File> list = folders();
      if (!list.contains(dir)) list.add(0, dir);
      saveFolders(list);
      showHome();
    });
  }

  private void folderOptions(File cardFolder) {
    File    left   = target(LEFT, cardFolder), right = target(RIGHT, cardFolder);
    String  prefix = prefix(cardFolder);
    boolean tap    = prefixTap(cardFolder);
    ui.new Sheet(this, cardFolder.getName(), label(cardFolder))
        .setting(R.drawable.ic_left, "Swipe left goes to", left == null ? null : label(left),
            () -> pickFolder(LEFT, cardFolder, this::showHome))
        .setting(R.drawable.ic_right, "Swipe right goes to", right == null ? null : label(right),
            () -> pickFolder(RIGHT, cardFolder, this::showHome))
        .toggle(R.drawable.ic_tree, "Subfolders", "Included", "Not included", subfolders(cardFolder), on -> {
          prefs.edit().putBoolean("subfolders:" + cardFolder.getPath(), on).apply();
          showHome();
        })
        .setting(R.drawable.ic_label, "Prefix for this folder", prefix, () -> askPrefix(cardFolder, () -> folderOptions(cardFolder)))
        .setting(tap ? R.drawable.ic_label : R.drawable.ic_star, "Double-tap in this folder",
            tap ? "Adds or removes the prefix. Tap to change to favourite"
                : "Favourite (5 stars). Tap to change to prefix", () -> {
              prefs.edit().putBoolean("prefixTap:" + cardFolder.getPath(), !tap).apply();
              folderOptions(cardFolder);
            })
        .divider()
        .action(R.drawable.ic_copy, "Find duplicates", "Exact copies only", () -> {
          folder = cardFolder;
          showCopies();
        })
        .action(R.drawable.ic_close, "Remove from this list", "The photos stay where they are", () -> {
          List<File> list = folders();
          list.remove(cardFolder);
          saveFolders(list);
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
    int order = prefs.getInt("order:" + of.getPath(), Sorter.NEWEST);
    return order >= 0 && order < ORDERS.length ? order : Sorter.NEWEST;
  }

  private void chooseOrder() {
    if (busy) return;
    final File cardFolder = folder;
    Ui.Sheet   sheet      = ui.new Sheet(this, "Sort photos", "For " + cardFolder.getName() + ", also when sorting one by one");
    for (int index = 0; index < ORDERS.length; index++) {
      final int order = index;
      Runnable pick = () -> {
        if (busy || order == order(cardFolder)) return;
        prefs.edit().putInt("order:" + cardFolder.getPath(), order).apply();
        pos  = 0;
        grid = null; // so the new order starts at the top
        reload(null);
      };
      String under = order == Sorter.FOLDER ? "Oldest first in each" : null;
      if (order == order(cardFolder)) sheet.item(R.drawable.ic_check, ORDERS[order], under, pick);
      else sheet.action(0, ORDERS[order], under, pick);
    }
    sheet.show();
  }

  /**
   * Places never shown while sorting a folder. Its own left and right folders may be inside it (DCIM/Accepted).
   */
  private List<File> skipped(File dir) {
    List<File> out = new ArrayList<>(Arrays.asList(trashDir, android));
    for (int side : new int[]{LEFT, RIGHT}) {
      File target = target(side, dir);
      if (target != null && Sorter.inside(target, dir)) out.add(target);
    }
    return out;
  }

  private void openFolder(File chosen) {
    folder = chosen;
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
    final int     thisRequest = ++request;
    final File    cardFolder  = folder;
    final boolean all         = showAll();
    final int     order       = order(cardFolder);
    work.execute(() -> {
      forgetNames();
      List<File>             show  = new ArrayList<>();
      Set<File>              old   = new HashSet<>();
      Map<File, String>      with  = new HashMap<>();
      Map<File, Set<String>> live  = new HashMap<>(); // handled marks are stored with the folder each photo is in
      List<File>             found = Sorter.photosIn(cardFolder, skipped(cardFolder), subfolders(cardFolder));
      Sorter.sort(found, order);
      for (File file : found) {
        File dir = file.getParentFile();
        with.put(file, names(dir).extras(file));
        Set<String> marks   = marks(dir), seen = live.computeIfAbsent(dir, key -> new HashSet<>());
        boolean     wasKept = !marks.isEmpty() && marks.contains(mark(file));
        if (wasKept) {
          seen.add(mark(file));
          old.add(file);
        }
        if (all || !wasKept) show.add(file);
      }
      for (Map.Entry<File, Set<String>> entry : live.entrySet()) // forget handled photos that are gone
        if (entry.getValue().size() < marks(entry.getKey()).size())
          kept.edit().putStringSet(entry.getKey().getPath(), entry.getValue()).apply();
      runOnUiThread(() -> {
        if (thisRequest != request || !cardFolder.equals(folder)) return;
        photos  = show;
        extras  = with;
        handled = old;
        ratings.clear();
        int index = focus == null ? -1 : photos.indexOf(focus);
        pos = index >= 0 ? index : Math.min(pos, Math.max(0, photos.size() - 1));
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
  private Sorter.Dir names(File dir) {
    synchronized (names) {
      return names.computeIfAbsent(dir, Sorter.Dir::new);
    }
  }

  private void forgetNames() {
    synchronized (names) {
      names.clear();
    }
  }

  private LinearLayout chrome(FrameLayout stage, int otherIcon, String otherName, Runnable other) {
    LinearLayout layout = ui.column();
    LinearLayout top    = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", view -> onBackPressed()));
    LinearLayout titles = ui.column();
    titles.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    titles.addView(title = ui.one(ui.text("", 17, ui.text, true)));
    titles.addView(subtitle = ui.one(ui.text("", 14, ui.dim, false)));
    top.addView(titles, Ui.share(-2));
    CheckBox all = ui.check("Show all", showAll());
    all.setOnCheckedChangeListener((view, on) -> {
      prefs.edit().putBoolean("showKept", on).apply();
      if (!busy) reload(pos < photos.size() ? photos.get(pos) : null);
    });
    top.addView(all);
    top.addView(ui.iconButton(otherIcon, otherName, view -> {
      if (!busy) other.run();
    }));
    layout.addView(top);

    hint = new FrameLayout(this);
    hint.setVisibility(View.GONE);
    LinearLayout hintBox = ui.column();
    hintBox.setGravity(Gravity.CENTER);
    hintBox.addView(hintIcon = ui.icon(R.drawable.ic_check, 0xFFFFFFFF, null), new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
    hintText = ui.text("", 24, 0xFFFFFFFF, true);
    hintText.setGravity(Gravity.CENTER);
    hintText.setShadowLayer(ui.dp(6), 0, 0, 0x99000000);
    hintText.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
    hintBox.addView(hintText);
    hint.addView(hintBox, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
    stage.addView(hint, new FrameLayout.LayoutParams(-1, -1));
    hintFor = PhotoView.NONE;
    ui.round(stage, 20);
    layout.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout tools = ui.row();
    tools.setGravity(Gravity.CENTER);
    tools.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), 0);
    tools.addView(undoButton = ui.iconButton(R.drawable.ic_undo, "Undo", view -> undoLast()));
    tools.addView(new View(this), Ui.share(1));
    for (int index = 0; index < 5; index++) {
      final int rating = index + 1;
      tools.addView(stars[index] = ui.iconButton(R.drawable.ic_star_off, rating + (rating == 1 ? " star" : " stars"), view -> {
        List<File> chosen = current();
        rate(chosen, common(chosen) == rating ? 0 : rating); // the same star again clears the rating
      }));
      stars[index].setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
    }
    tools.addView(new View(this), Ui.share(1));
    tools.addView(prefixButton = ui.iconButton(R.drawable.ic_label, "Prefix", view -> act(PREFIX, current())));
    prefixButton.setOnLongClickListener(view -> {
      if (!busy) askPrefix(folder, () -> {
      });
      return true;
    });
    layout.addView(tools);

    LinearLayout big = ui.row();
    big.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(12));
    for (int action : new int[]{LEFT, KEEP, TRASH, RIGHT}) {
      LinearLayout button = ui.column();
      button.setGravity(Gravity.CENTER);
      button.setPadding(ui.dp(4), 0, ui.dp(4), 0);
      button.setBackground(ui.touch(Ui.alpha(ui.action[action], .16f), 20));
      button.addView(ui.icon(ICONS[action], ui.action[action], null), new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)));
      button.addView(actionText[action] = ui.one(ui.text("", 14, ui.text, false)));
      actionText[action].setGravity(Gravity.CENTER);
      button.setOnClickListener(view -> {
        if (busy) return;
        if ((action == LEFT || action == RIGHT) && target(action) == null && current().isEmpty())
          pickFolder(action, folder, () -> reload(null));
        else act(action, current());
      });
      if (action == LEFT || action == RIGHT) button.setOnLongClickListener(view -> {
        if (!busy) pickFolder(action, folder, () -> reload(pos < photos.size() ? photos.get(pos) : null));
        return true;
      });
      actions[action] = button;
      LinearLayout.LayoutParams params = Ui.share(ui.dp(68));
      params.setMargins(ui.dp(4), 0, ui.dp(4), 0);
      big.addView(button, params);
    }
    layout.addView(big);
    return layout;
  }

  private void showSingle() {
    leave(SINGLE);
    FrameLayout stage = new FrameLayout(this);
    photo = new PhotoView(this, new PhotoView.Listener() {
      @Override
      public void onSwipe(int direction) {
        if (!act(direction, current())) photo.home(true);
      }

      @Override
      public void onDrag(int direction, float progress) {
        drag(direction, progress);
      }

      @Override
      public void onDoubleTap() {
        if (prefixTap(folder)) act(PREFIX, current());
        else favourite();
      }
    });
    stage.addView(photo);
    LinearLayout empty = ui.column();
    empty.setGravity(Gravity.CENTER);
    empty.setPadding(ui.dp(32), 0, ui.dp(32), 0);
    done = empty;
    stage.addView(empty, new FrameLayout.LayoutParams(-1, -1));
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
      LinearLayout empty = ui.column();
      empty.setGravity(Gravity.CENTER);
      message(empty);
      stage.addView(empty, new FrameLayout.LayoutParams(-1, -1));
    }
    LinearLayout layout = chrome(stage, R.drawable.ic_image, "One by one", this::showSingle), bar = ui.row();
    bar.addView(ui.pill(ORDERS[order(folder)], R.drawable.ic_sort, ui.card, ui.text, view -> chooseOrder()),
        new LinearLayout.LayoutParams(-2, ui.dp(40)));
    bar.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(8));
    layout.addView(bar, 1);
    setContentView(layout);
    grid.setSelection(first);
    selectionChanged();
  }

  // ---- One photo ----

  /**
   * Fills the middle of the screen when there is nothing left to sort.
   */
  private void message(LinearLayout box) {
    box.removeAllViews();
    box.addView(ui.icon(R.drawable.ic_check, ui.accent, null), new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
    box.addView(center(ui.text("All done", 24, ui.text, true)));
    box.addView(center(ui.text(handled.isEmpty() ? "Nothing left to sort here." : "Tick Show all to see the "
        + handled.size() + (handled.size() == 1 ? " photo" : " photos") + " you kept here.", 16, ui.dim, false)));
  }

  private String actionName(int action) {
    if (action == KEEP) return "Keep";
    if (action == TRASH) return "Trash";
    File target = target(action);
    return target == null ? "Choose" : target.getName();
  }

  /**
   * While dragging: the photo is tinted from the side it is heading to, with an icon that grows until letting go would act.
   */
  private void drag(int direction, float progress) {
    if (hint == null) return;
    if (direction == PhotoView.NONE || progress < .15f) {
      hint.setVisibility(View.GONE);
      hintFor = PhotoView.NONE;
      armed   = false;
      return;
    }
    if (hintFor != direction) {
      hintFor = direction;
      armed   = false;
      GradientDrawable.Orientation[] orientations = {GradientDrawable.Orientation.LEFT_RIGHT,
                                                     GradientDrawable.Orientation.RIGHT_LEFT,
                                                     GradientDrawable.Orientation.TOP_BOTTOM,
                                                     GradientDrawable.Orientation.BOTTOM_TOP};
      hint.setBackground(new GradientDrawable(orientations[direction], new int[]{Ui.alpha(GLOW[direction], .8f),
                                                                                 0x80101010,
                                                                                 0x26000000}));
      hintIcon.setImageResource(ICONS[direction]);
      hintText.setText(actionName(direction));
    }
    hint.animate().cancel();
    hint.setVisibility(View.VISIBLE);
    hint.setAlpha(Math.min(1, progress * .9f));
    boolean now = progress >= 1;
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
  private void flash(int icon, String text) {
    if (hint == null) return;
    hintFor = PhotoView.NONE;
    hint.setBackgroundColor(0x59000000);
    hintIcon.setImageResource(icon);
    hintText.setText(text);
    hint.setVisibility(View.VISIBLE);
    hint.setAlpha(1);
    hintIcon.setScaleX(.6f);
    hintIcon.setScaleY(.6f);
    hintIcon.animate().scaleX(1.1f).scaleY(1.1f).setDuration(180);
    final View shownHint = hint;
    shownHint.animate().alpha(0).setStartDelay(450).setDuration(250).withEndAction(() -> {
      if (hintFor == PhotoView.NONE) shownHint.setVisibility(View.GONE);
      shownHint.animate().setStartDelay(0);
    });
  }

  private void showPhoto() {
    final int thisRequest = ++request;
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
    final File file = photos.get(pos), after = pos + 1 < photos.size() ? photos.get(pos + 1) : null;
    final int  max  = 2 * Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
    look.execute(() -> {
      if (thisRequest != request) return;
      Drawable image = file.equals(nextFile) ? nextImage : decode(file, max);
      nextFile  = null;
      nextImage = null;
      ratings.computeIfAbsent(file, unrated -> Rating.read(names(unrated.getParentFile()), unrated));
      runOnUiThread(() -> {
        if (thisRequest != request) return;
        photo.show(image);
        photo.setAlpha(0f); // 0f, not 0: an ImageView takes a whole number as something else
        photo.animate().alpha(1).setDuration(100);
        if (image == null) {
          LinearLayout box = (LinearLayout) done;
          box.removeAllViews();
          box.addView(center(ui.text("This picture can't be shown, but you can still sort it.", 18, ui.dim, false)));
          box.setVisibility(View.VISIBLE);
        }
        photo.setEnabled(true); // only now, so an unseen photo can't be sorted by accident
        refreshButtons();
      });
      if (after != null && thisRequest == request) {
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
    File file = photos.get(pos);
    title.setText(name(file) + extra(file));
    subtitle.setText(showAll() ? (pos + 1) + " of " + photos.size() + (handled.contains(file) ? "  ·  kept" : "  ·  new")
        : photos.size() + " left in " + folder.getName());
  }

  /**
   * The name, with its subfolder if it is in one: Trip/Day1/IMG_1.jpg.
   */
  private String name(File file) {
    return folder != null && Sorter.inside(file, folder) ? file.getPath().substring(folder.getPath().length() + 1) : file.getName();
  }

  private String extra(File file) {
    return extras.getOrDefault(file, "");
  }

  private PhotoGrid makeGrid(List<File> items, boolean bin) {
    PhotoGrid newGrid = new PhotoGrid(this, new PhotoGrid.Listener() {
      @Override
      public void onSelection() {
        selectionChanged();
      }

      @Override
      public void onSwipe(int direction) {
        act(direction, current());
      }

      @Override
      public void onDrag(int direction, float progress) {
        drag(direction, progress);
      }

      @Override
      public void onOpen(int index) {
        if (!busy) {
          pos = index;
          showSingle();
        }
      }
    });
    newGrid.items      = items;
    newGrid.swipes     = !bin;
    newGrid.tapSelects = bin;
    newGrid.setNumColumns(GridView.AUTO_FIT);
    newGrid.setColumnWidth(ui.dp(112));
    newGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    newGrid.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    newGrid.setSelector(new GradientDrawable());
    newGrid.setVerticalScrollBarEnabled(false);
    newGrid.setAdapter(new BaseAdapter() {
      @Override
      public int getCount() {
        return newGrid.items.size();
      }

      @Override
      public Object getItem(int index) {
        return newGrid.items.get(index);
      }

      @Override
      public long getItemId(int index) {
        return index;
      }

      @Override
      public View getView(int index, View old, ViewGroup parent) {
        Tile tile = old != null ? (Tile) old : new Tile();
        File file = newGrid.items.get(index);
        tile.show(file, newGrid.selected.contains(file), bin);
        return tile;
      }
    });
    return newGrid;
  }

  // ---- Trash ----

  /**
   * Fills in a thumbnail, and the rating for the grid. "then" runs once both are known.
   */
  private void thumbnail(File file, ImageView view, Runnable then) {
    String  key    = file.getPath();
    Bitmap  cached = cache.get(key);
    boolean same   = key.equals(view.getTag()) && view.getDrawable() != null, rated = ratings.containsKey(file);
    view.setTag(key);
    if (!same) view.setImageBitmap(cached);
    if (cached != null && (rated || screen != GRID)) {
      if (then != null) then.run();
      return;
    }
    if (thumbs.isShutdown()) return;
    final boolean wantRating = screen == GRID;
    thumbs.execute(() -> {
      if (!key.equals(view.getTag())) return; // scrolled past already
      Bitmap bitmap = cached;
      try {
        if (bitmap == null) bitmap = ThumbnailUtils.createImageThumbnail(file, new Size(320, 320), null);
      } catch (IOException | RuntimeException | OutOfMemoryError exception) {
        bitmap = null;
      }
      if (bitmap != null) cache.put(key, bitmap);
      if (wantRating) ratings.computeIfAbsent(file, unrated -> Rating.read(names(unrated.getParentFile()), unrated));
      final Bitmap got = bitmap;
      runOnUiThread(() -> {
        if (!key.equals(view.getTag())) return;
        if (got != null) view.setImageBitmap(got);
        if (then != null && (got != null || wantRating)) then.run();
        if (wantRating && screen == GRID) refreshStars();
      });
    });
  }

  private void selectionChanged() {
    ((BaseAdapter) grid.getAdapter()).notifyDataSetChanged();
    int count = grid.selected.size();
    if (screen == BIN) {
      title.setText(count > 0 ? count + " selected" : "Trash");
      subtitle.setText(grid.items.isEmpty() ? "Empty" : "Deleted for good after 30 days. Tap photos to select.");
      enable(restoreButton, count > 0);
      return;
    }
    title.setText(count > 0 ? count + " selected" : folder.getName());
    subtitle.setText(count > 0 ? "Swipe a selected photo, or use the buttons" : photos.isEmpty() ? label(folder)
        : photos.size() + (showAll() ? " photos" : " left") + ". Hold one to select");
    refreshButtons();
  }

  private void showTrash() {
    leave(BIN);
    folder = null;
    final int    thisRequest = request;
    LinearLayout layout      = ui.column();
    LinearLayout top         = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", view -> onBackPressed()));
    LinearLayout titles = ui.column();
    titles.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    titles.addView(title = ui.one(ui.text("", 20, ui.text, true)));
    titles.addView(subtitle = ui.one(ui.text("", 14, ui.dim, false)));
    top.addView(titles, Ui.share(-2));
    layout.addView(top);
    grid = makeGrid(new ArrayList<>(), true);
    layout.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout row = ui.row();
    row.setGravity(Gravity.CENTER);
    row.setPadding(0, ui.dp(8), 0, ui.dp(16));
    row.addView(ui.pill("Empty trash", R.drawable.ic_trash, Ui.alpha(ui.action[TRASH], .16f), ui.action[TRASH], view -> confirmEmpty()));
    row.addView(restoreButton = ui.pill("Restore", R.drawable.ic_undo, ui.accent, ui.onAccent, view -> restoreSelected()),
        ui.gap(-2, -2, 12, 0, 0, 0));
    layout.addView(row);
    setContentView(layout);
    selectionChanged();
    work.execute(() -> {
      List<File> list = Sorter.trashed(trashDir);
      runOnUiThread(() -> {
        if (thisRequest != request) return;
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
      List<File[]> changed  = new ArrayList<>();
      String       error    = null;
      int          restored = 0;
      for (File file : files)
        try {
          changed.addAll(Sorter.restore(file));
          restored++;
        } catch (IOException | RuntimeException exception) {
          error = exception.getMessage();
        }
      tellGallery(changed);
      finishTrash(error != null ? error : restored + " put back where they came from");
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
            int deleted = 0;
            for (File file : files) if (Sorter.deleteForever(file, trashDir)) deleted++;
            finishTrash(deleted + " deleted");
          });
        }).show();
  }

  private void finishTrash(String text) {
    runOnUiThread(() -> {
      busy = false;
      toast(text);
      if (screen == BIN) showTrash();
    });
  }

  private void showCopies() {
    leave(COPIES);
    final int    thisRequest = request;
    final File   cardFolder  = folder;
    LinearLayout layout      = ui.column();
    LinearLayout top         = ui.row();
    top.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
    top.addView(ui.iconButton(R.drawable.ic_left, "Back", view -> onBackPressed()));
    LinearLayout titles = ui.column();
    titles.setPadding(ui.dp(4), 0, ui.dp(4), 0);
    titles.addView(title = ui.one(ui.text("Duplicates in " + cardFolder.getName(), 20, ui.text, true)));
    titles.addView(subtitle = ui.one(ui.text("Looking for exact copies…", 14, ui.dim, false)));
    top.addView(titles, Ui.share(-2));
    top.addView(undoButton = ui.iconButton(R.drawable.ic_undo, "Undo", view -> undoLast()));
    enable(undoButton, !undo.isEmpty());
    layout.addView(top);
    FrameLayout stage = new FrameLayout(this);
    layout.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(layout);
    look.execute(() -> {
      List<File> sorted = new ArrayList<>();
      for (int side : new int[]{LEFT, RIGHT})
        if (target(side, cardFolder) != null) sorted.add(target(side, cardFolder));
      int[] shown = {-1};
      List<List<Duplicates.Copy>> found = Duplicates.find(
          Sorter.photosIn(cardFolder, Arrays.asList(trashDir, android), subfolders(cardFolder)),
          sorted, () -> thisRequest != request, percent -> {
            if (percent == shown[0]) return;
            shown[0] = percent;
            runOnUiThread(() -> {
              if (thisRequest == request && copies == null) subtitle.setText("Comparing photos… " + percent + "%");
            });
          });
      if (found != null) runOnUiThread(() -> {
        if (thisRequest == request) showFound(layout, stage, found);
      });
    });
  }

  private void showFound(LinearLayout layout, FrameLayout stage, List<List<Duplicates.Copy>> found) {
    copies = found;
    if (found.isEmpty()) {
      subtitle.setText(label(folder));
      LinearLayout empty = ui.column();
      empty.setGravity(Gravity.CENTER);
      empty.addView(ui.icon(R.drawable.ic_check, ui.accent, null), new LinearLayout.LayoutParams(ui.dp(80), ui.dp(80)));
      empty.addView(center(ui.text("No exact copies", 24, ui.text, true)));
      stage.addView(empty, new FrameLayout.LayoutParams(-1, -1));
      return;
    }
    LinearLayout go = ui.pill("", R.drawable.ic_trash, ui.accent, ui.onAccent, view -> trashCopies());
    go.setMinimumHeight(ui.dp(56));
    TextView goText = (TextView) go.getChildAt(1);
    Runnable count = () -> {
      int  copyCount = 0;
      long size      = 0;
      for (List<Duplicates.Copy> set : found)
        for (Duplicates.Copy copy : set)
          if (!copy.keep) {
            copyCount++;
            size += copy.file.length();
          }
      subtitle.setText(found.size() + (found.size() == 1 ? " set. " : " sets. ") + "Tap a photo to keep or trash it");
      goText.setText("Move " + copyCount + (copyCount == 1 ? " copy" : " copies")
          + " to trash  ·  " + Formatter.formatShortFileSize(this, size));
      enable(go, copyCount > 0);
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
      public Object getItem(int index) {
        return found.get(index);
      }

      @Override
      public long getItemId(int index) {
        return index;
      }

      @Override
      public View getView(int index, View old, ViewGroup parent) {
        List<Duplicates.Copy> set = found.get(index);
        LinearLayout          row = ui.row();
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        for (Duplicates.Copy copy : set)
          row.addView(copyTile(copy, () -> {
            int keeping = 0;
            for (Duplicates.Copy other : set) if (other.keep) keeping++;
            if (copy.keep && keeping == 1) {
              toast("One copy always stays. Tap another one first to keep that instead.");
              return;
            }
            copy.keep = !copy.keep;
            count.run();
            notifyDataSetChanged();
          }));
        HorizontalScrollView scroll = new HorizontalScrollView(MainActivity.this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackground(ui.shape(ui.card, 24));
        ui.round(scroll, 24);
        scroll.addView(row);
        FrameLayout outer = new FrameLayout(MainActivity.this);
        outer.setPadding(0, 0, 0, ui.dp(12));
        outer.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        return outer;
      }
    });
    stage.addView(list);
    LinearLayout.LayoutParams params = ui.gap(-2, -2, 0, 8, 0, 16);
    params.gravity = Gravity.CENTER;
    layout.addView(go, params);
    count.run();
  }

  // ---- Actions ----

  private View copyTile(Duplicates.Copy copy, Runnable tap) {
    int          color = ui.action[copy.keep ? KEEP : TRASH];
    LinearLayout tile  = ui.column();
    tile.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    tile.setBackground(ui.touch(copy.keep ? Ui.alpha(color, .16f) : 0, 18));
    ImageView pic = ui.icon(0, 0, null);
    pic.setImageTintList(null);
    pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
    pic.setBackgroundColor(ui.high);
    pic.setAlpha(copy.keep ? 1f : .5f);
    ui.round(pic, 14);
    tile.addView(pic, new LinearLayout.LayoutParams(ui.dp(148), ui.dp(120)));
    LinearLayout state = ui.row();
    state.setPadding(ui.dp(2), ui.dp(8), 0, 0);
    state.addView(ui.icon(ICONS[copy.keep ? KEEP : TRASH], color, null), new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
    TextView status = ui.text("  " + (copy.keep ? "Keep" : "Trash")
        + (copy.rating > 0 ? "   ★" + copy.rating : "") + (copy.notes ? "   xmp" : ""), 14, color, true);
    state.addView(ui.one(status));
    tile.addView(state);
    tile.addView(ui.one(ui.text(copy.file.getName(), 14, ui.text, false)), new LinearLayout.LayoutParams(ui.dp(148), -2));
    tile.addView(ui.one(ui.text(copy.file.getParentFile().equals(folder) ? folder.getName() : name(copy.file.getParentFile()),
            13, ui.dim, false)),
        new LinearLayout.LayoutParams(ui.dp(148), -2));
    tile.addView(ui.text(DateFormat.getMediumDateFormat(this).format(new java.util.Date(copy.date)), 13, ui.dim, false));
    tile.setContentDescription((copy.keep ? "Keep " : "Trash ") + name(copy.file));
    tile.setOnClickListener(view -> {
      if (!busy) tap.run();
    });
    thumbnail(copy.file, pic, null);
    return tile;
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
      for (List<Duplicates.Copy> set : sets)
        for (Duplicates.Copy copy : set) {
          if (copy.keep) continue;
          List<Duplicates.Copy> one = new ArrayList<>(); // this copy and the kept ones
          for (Duplicates.Copy other : set) if (other.keep || other == copy) one.add(other);
          try {
            for (List<File[]> moved : Duplicates.trash(one, trashDir, System.currentTimeMillis())) {
              Collections.addAll(ops, "trash", moved.get(0)[0].getPath(), moved.get(0)[1].getPath());
              changed.addAll(moved);
            }
          } catch (IOException | RuntimeException exception) {
            failed++;
            error = exception.getMessage();
          }
        }
      forgetNames();
      tellGallery(changed);
      final String problem = problem(failed, error);
      runOnUiThread(() -> {
        busy = false;
        remember(ops);
        int count = ops.size() / 3;
        toast(problem != null ? problem : count + (count == 1 ? " copy" : " copies") + " moved to trash. Undo puts them back.");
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
    for (int action = 0; action < 4; action++) {
      actionText[action].setText(actionName(action));
      actions[action].setContentDescription(actionName(action));
      actions[action].setAlpha(any ? 1 : .45f); // still pressable, so a missing folder can always be chosen
    }
    enable(prefixButton, any);
    String  prefix = prefix(folder);
    boolean on     = any && prefix != null;
    if (on) for (File file : current()) on &= Sorter.hasPrefix(file, prefix);
    ((ImageView) prefixButton).setImageTintList(ColorStateList.valueOf(on ? ui.accent : ui.text)); // lit like the stars
    enable(undoButton, !busy && !undo.isEmpty());
    refreshStars();
  }

  private void refreshStars() {
    if (stars[0] == null) return;
    List<File> chosen = current();
    int        rating = common(chosen);
    for (int index = 0; index < 5; index++) {
      stars[index].setImageResource(index < rating ? R.drawable.ic_star : R.drawable.ic_star_off);
      stars[index].setImageTintList(ColorStateList.valueOf(index < rating ? ui.accent : ui.dim));
      enable(stars[index], !busy && !chosen.isEmpty());
    }
  }

  /**
   * The rating all these photos share, or 0.
   */
  private int common(List<File> files) {
    int shared = -1;
    for (File file : files) {
      int rating = ratings.getOrDefault(file, 0);
      if (shared >= 0 && rating != shared) return 0;
      shared = rating;
    }
    return Math.max(0, shared);
  }

  private void favourite() {
    List<File> chosen = current();
    if (busy || chosen.isEmpty()) return;
    File file = chosen.get(0);
    int  now  = ratings.getOrDefault(file, 0);
    if (now == 5) {
      int back = beforeFavourite.getOrDefault(file, 0);
      flash(R.drawable.ic_star_off, back == 0 ? "Not favourite" : back + (back == 1 ? " star" : " stars"));
      rate(chosen, back);
    } else {
      beforeFavourite.put(file, now);
      flash(R.drawable.ic_star, "Favourite");
      rate(chosen, 5);
    }
  }

  private void rate(List<File> files, int rating) {
    if (busy || files.isEmpty()) return;
    busy = true;
    work.execute(() -> {
      Map<File, Sorter.Dir> dirs    = new HashMap<>();
      List<String>          ops     = new ArrayList<>();
      List<File[]>          changed = new ArrayList<>();
      Map<File, String>     with    = new HashMap<>();
      Set<File>             done    = new HashSet<>();
      String                error   = null;
      int                   failed  = 0;
      for (File file : files)
        try {
          Sorter.Dir dir  = dirs.computeIfAbsent(file.getParentFile(), Sorter.Dir::new);
          String     note = Rating.write(dir, file, rating);
          done.add(file);
          if (note == null) continue;
          Collections.addAll(ops, "rate", file.getPath(), note);
          changed.add(new File[]{file, file});
          with.put(file, dir.extras(file));
        } catch (IOException | RuntimeException exception) {
          failed++;
          error = exception.getMessage();
        }
      forgetNames();
      tellGallery(changed);
      final String problem = problem(failed, error);
      runOnUiThread(() -> {
        busy = false;
        remember(ops);
        for (File file : done) ratings.put(file, rating);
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
  private boolean act(int action, List<File> chosen) {
    if (busy || chosen.isEmpty()) return false;
    final File   to     = action == LEFT || action == RIGHT ? target(action) : null;
    final String prefix = prefix(folder);
    if ((action == LEFT || action == RIGHT) && to == null) {
      pickFolder(action, folder, () -> {
        File dir = target(action);
        if (Sorter.inside(dir, folder)) { // photos already in the chosen folder no longer need sorting
          File now = pos < photos.size() ? photos.get(pos) : null;
          photos.removeIf(file -> Sorter.inside(file, dir));
          if (grid != null) grid.selected.removeIf(file -> Sorter.inside(file, dir));
          pos = Math.max(0, photos.indexOf(now));
        }
        if (!act(action, chosen)) reload(null);
      });
      return false;
    }
    if (action == PREFIX && prefix == null) {
      askPrefix(folder, () -> act(action, chosen));
      return false;
    }
    final List<File> files = new ArrayList<>(chosen);
    // The chosen folder may itself hold some of these photos; they are already in place.
    if (to != null && Sorter.inside(to, folder)) files.removeIf(file -> Sorter.inside(file, to));
    if (files.isEmpty()) return false;
    busy = true;
    refreshButtons();
    final boolean flying = screen == SINGLE && action != PREFIX;
    if (flying) photo.fly(action);
    final long start = System.currentTimeMillis();
    final File here  = folder;
    work.execute(() -> {
      List<String> ops     = new ArrayList<>();       // one entry per photo, for undo
      List<File[]> changed = new ArrayList<>();   // every file moved, companions included
      Set<File>    did     = new HashSet<>();
      String       error   = null;
      int          failed  = 0;
      boolean      add     = false;
      if (action == PREFIX) for (File file : files) add |= !Sorter.hasPrefix(file, prefix); // mixed: add to the rest
      Map<File, Set<String>> kepts = new HashMap<>();
      Map<File, Sorter.Dir>  dirs  = new HashMap<>();
      for (File file : files)
        try {
          if (did.contains(file)) continue; // already went along with a photo of the same name
          List<File[]> moved;
          File         dir   = file.getParentFile();
          Set<String>  marks = kepts.computeIfAbsent(dir, key -> new HashSet<>(marks(key)));
          Sorter.Dir   from  = action == KEEP ? null : dirs.computeIfAbsent(dir, Sorter.Dir::new);
          if (action == KEEP) {
            marks.add(mark(file));
            moved = Collections.singletonList(new File[]{file, file});
          } else if (action == TRASH) moved = Sorter.trash(from, file, trashDir, System.currentTimeMillis());
          else if (action == PREFIX) moved = Sorter.setPrefix(from, file, prefix, add);
          else
            moved = Sorter.move(from, file,
                dirs.computeIfAbsent(Sorter.sameTree(file, here, to), Sorter.Dir::new), Sorter.stem(file.getName()));
          if (moved.isEmpty()) continue;
          for (File[] pair : moved) {
            did.add(pair[0]);
            changed.add(pair);
            if (action == PREFIX && marks.remove(pair[0].getName() + "/" + pair[1].lastModified()))
              marks.add(mark(pair[1]));
          }
          Collections.addAll(ops, action == KEEP ? "keep" : action == TRASH ? "trash" : "move", file.getPath(), moved.get(0)[1].getPath());
        } catch (IOException | RuntimeException exception) {
          failed++;
          error = exception.getMessage();
        }
      if (action == KEEP || action == PREFIX) for (Map.Entry<File, Set<String>> entry : kepts.entrySet())
        kept.edit().putStringSet(entry.getKey().getPath(), entry.getValue()).apply();
      forgetNames();
      if (action != KEEP) tellGallery(changed);
      final String problem = problem(failed, error);
      final long   wait    = flying ? Math.max(0, start + PhotoView.FLY - System.currentTimeMillis()) : 0;
      getWindow().getDecorView().postDelayed(() -> acted(action, ops, changed, problem), wait);
    });
    return true;
  }

  private void acted(int action, List<String> ops, List<File[]> changed, String problem) {
    busy = false;
    remember(ops);
    if (problem != null) toast(problem);
    if (screen != SINGLE && screen != GRID) return;
    if (action == PREFIX) {
      for (File[] pair : changed) {
        File was = pair[0], now = pair[1];
        if (extras.containsKey(was)) extras.put(now, extras.remove(was));
        if (ratings.containsKey(was)) ratings.put(now, ratings.remove(was));
        if (handled.remove(was)) handled.add(now);
        int index = photos.indexOf(was);
        if (index >= 0) photos.set(index, now);
        if (grid != null && grid.selected.remove(was)) grid.selected.add(now);
      }
    } else {
      Set<File> gone = new HashSet<>();
      for (File[] pair : changed) gone.add(pair[0]);
      if (action == KEEP) handled.addAll(gone);
      else handled.removeAll(gone);
      if (action == KEEP && showAll()) pos++; // stays in the list, so go on to the next
      else photos.removeAll(gone);
      if (grid != null) grid.selected.removeAll(gone);
    }
    if (screen == GRID) {
      if (photos.isEmpty()) showGrid();
      else selectionChanged();
    } else if (action == PREFIX || ops.isEmpty()) {
      photo.home(true);
      showTitle();
      refreshButtons();
    } else showPhoto();
  }

  // ---- Choosing folders and the prefix ----

  private void undoLast() {
    if (busy || undo.isEmpty()) return;
    final String[] steps = undo.remove(undo.size() - 1);
    busy = true;
    refreshButtons();
    work.execute(() -> {
      List<File[]>          changed = new ArrayList<>();
      Map<File, Sorter.Dir> dirs    = new HashMap<>();
      String                error   = null;
      File                  back    = null;
      for (int index = steps.length - 3; index >= 0; index -= 3)
        try {
          File        was   = new File(steps[index + 1]), now = new File(steps[index + 2]);
          String      key   = was.getParent();
          Set<String> marks = new HashSet<>(kept.getStringSet(key, Collections.emptySet()));
          if (steps[index].equals("keep")) {
            marks.remove(mark(was));
            back = was;
          } else if (steps[index].equals("rate")) {
            Rating.undo(dirs.computeIfAbsent(was.getParentFile(), Sorter.Dir::new), was, steps[index + 2]);
            changed.add(new File[]{was, was});
            back = was;
          } else {
            List<File[]> moved = steps[index].equals("trash") ? Sorter.restore(now)
                : Sorter.putBack(dirs.computeIfAbsent(now.getParentFile(), Sorter.Dir::new), now,
                dirs.computeIfAbsent(was.getParentFile(), Sorter.Dir::new), Sorter.stem(was.getName()));
            for (File[] pair : moved)
              if (marks.remove(pair[0].getName() + "/" + pair[1].lastModified())) marks.add(mark(pair[1]));
            changed.addAll(moved);
            back = moved.get(0)[1];
          }
          kept.edit().putStringSet(key, marks).apply();
        } catch (IOException | RuntimeException exception) {
          error = exception.getMessage();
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
      JSONArray array = new JSONArray(prefs.getString("folders", "[]"));
      for (int index = 0; index < array.length(); index++) out.add(new File(array.getString(index)));
    } catch (JSONException exception) {
      out.clear();
    }
    return out;
  }

  private void saveFolders(List<File> list) {
    JSONArray array = new JSONArray();
    for (File file : list) array.put(file.getPath());
    prefs.edit().putString("folders", array.toString()).apply();
  }

  private File target(int side) {
    return target(side, folder);
  }

  private File target(int side, File dir) {
    String path = prefs.getString((side == LEFT ? "left:" : "right:") + dir.getPath(), null);
    return path == null ? null : new File(path);
  }

  private void pickFolder(int side, File of, Runnable then) {
    File now = target(side, of);
    browse(side == LEFT ? "Swipe left goes to" : "Swipe right goes to",
        now != null && now.isDirectory() ? now : pictures.isDirectory() ? pictures : root,
        dir -> !dir.equals(of) && !dir.equals(root), dir -> {
          prefs.edit().putString((side == LEFT ? "left:" : "right:") + of.getPath(), dir.getPath()).apply();
          then.run();
        });
  }

  private void browse(String what, File dir, Predicate<File> allowed, Consumer<File> use) {
    List<File> subs = new ArrayList<>();
    File[]     all  = dir.listFiles();
    if (all != null) for (File file : all)
      if (file.isDirectory() && !file.getName().startsWith(".") && !file.equals(android)) subs.add(file);
    Collections.sort(subs, (first, second) -> first.getName().compareToIgnoreCase(second.getName()));
    Ui.Sheet sheet = ui.new Sheet(this, what, label(dir));
    if (!dir.equals(root))
      sheet.item(R.drawable.ic_up, "Up to " + label(dir.getParentFile()), null, () -> browse(what, dir.getParentFile(), allowed, use));
    for (File sub : subs) sheet.item(R.drawable.ic_folder, sub.getName(), null, () -> browse(what, sub, allowed, use));
    sheet.button("New folder", false, () -> newFolder(what, dir, allowed, use));
    if (allowed.test(dir)) sheet.button("Use this folder", true, () -> use.accept(dir));
    sheet.show();
  }

  private void newFolder(String what, File dir, Predicate<File> allowed, Consumer<File> use) {
    EditText field = input("");
    Ui.Sheet sheet = ui.new Sheet(this, "New folder", "In " + label(dir));
    sheet.body.addView(field);
    sheet.button("Cancel", false, () -> browse(what, dir, allowed, use)).button("Create", true, () -> {
      String name    = field.getText().toString().trim();
      File   created = new File(dir, name);
      if (Sorter.validPrefix(name) && (created.isDirectory() || created.mkdir())) browse(what, created, allowed, use);
      else {
        toast("That name can't be used");
        browse(what, dir, allowed, use);
      }
    }).show();
  }

  // ---- Small helpers ----

  private void askPrefix(File of, Runnable then) {
    String   now   = prefix(of), key = "prefix:" + of.getPath();
    EditText field = input(now != null ? now : prefs.getString("prefix", "")); // suggests the one older versions shared
    Ui.Sheet sheet = ui.new Sheet(this, "Prefix for " + of.getName(),
        "Added to the start of file names. FAV_ turns IMG_1.jpg into FAV_IMG_1.jpg");
    sheet.body.addView(field);
    sheet.button("Cancel", false, null);
    if (now != null) sheet.button("Clear", false, () -> prefs.edit().remove(key).apply());
    sheet.button("Save", true, () -> {
      String prefix = field.getText().toString();
      if (!Sorter.validPrefix(prefix)) {
        toast("Use 1 to 40 characters, without / \\ : * ? \" < > | or a dot at the start");
        return;
      }
      prefs.edit().putString(key, prefix).apply();
      then.run();
    }).show();
  }

  private Set<String> marks(File dir) {
    return kept.getStringSet(dir.getPath(), Collections.emptySet());
  }

  private String label(File file) {
    return file.equals(root) ? "Main storage" : file.getPath().startsWith(root.getPath() + "/")
        ? file.getPath().substring(root.getPath().length() + 1) : file.getPath();
  }

  /**
   * Lets gallery apps know, so they show each photo in its new place.
   */
  private void tellGallery(Collection<File[]> changed) {
    Set<String> paths = new HashSet<>();
    for (File[] pair : changed) for (File file : pair) if (!Sorter.inside(file, trashDir)) paths.add(file.getPath());
    if (!paths.isEmpty())
      MediaScannerConnection.scanFile(getApplicationContext(), paths.toArray(new String[0]), null, null);
  }

  private void saveUndo() {
    while (undo.size() > 100) undo.remove(0);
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

  private void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  private TextView center(TextView view) {
    view.setGravity(Gravity.CENTER);
    view.setPadding(0, ui.dp(8), 0, 0);
    return view;
  }

  private EditText input(String text) {
    EditText field = new EditText(this);
    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    field.setText(text);
    field.setSelection(text.length());
    field.setTextSize(18);
    field.setTextColor(ui.text);
    field.setBackground(ui.shape(ui.high, 16));
    field.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
    return field;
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
      FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.TOP | Gravity.END);
      badgeParams.setMargins(0, ui.dp(6), ui.dp(6), 0);
      frame.addView(badge, badgeParams);
      // What double-tap or the buttons did, on the picture itself: a star for the rating, a label for the prefix.
      rated.setGravity(Gravity.CENTER);
      rated.setMinimumWidth(ui.dp(24));
      rated.addView(star, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
      rated.addView(count, ui.gap(-2, -2, 3, 0, 2, 0));
      marks.addView(rated, ui.gap(-2, ui.dp(24), 0, 0, 4, 0));
      label.setBackground(ui.shape(ui.text, 12));
      label.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      marks.addView(label, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
      FrameLayout.LayoutParams marksParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
      marksParams.setMargins(ui.dp(6), 0, 0, ui.dp(6));
      frame.addView(marks, marksParams);
      addView(frame);
      text.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
      addView(text);
    }

    void show(File file, boolean on, boolean bin) {
      frame.setBackground(on ? ui.shape(ui.accent, 16) : null);
      int border = on ? ui.dp(4) : 0;
      frame.setPadding(border, border, border, border);
      boolean old = !bin && handled.contains(file);
      badge.setVisibility(on || old ? VISIBLE : GONE);
      badge.setBackground(ui.shape(on ? ui.accent : ui.high, 12));
      badge.setImageTintList(ColorStateList.valueOf(on ? ui.onAccent : ui.text));
      pic.setAlpha(old && !on ? .5f : 1f);
      text.setText(bin ? Sorter.daysLeft(file, System.currentTimeMillis()) + " days left" : name(file) + extra(file));
      String prefix = bin ? null : prefix(folder);
      label.setVisibility(prefix != null && Sorter.hasPrefix(file, prefix) ? VISIBLE : GONE);
      Runnable rating = () -> showRating(bin ? 0 : ratings.getOrDefault(file, 0));
      rating.run();
      thumbnail(file, pic, bin ? null : rating);
    }

    /**
     * Favourite (5 stars) is a bright star; a lower rating is a plain one with its number.
     */
    private void showRating(int rating) {
      boolean favourite = rating == 5;
      rated.setVisibility(rating > 0 ? VISIBLE : GONE);
      rated.setBackground(ui.shape(favourite ? ui.accent : ui.text, 12));
      rated.setPadding(favourite ? 0 : ui.dp(5), 0, favourite ? 0 : ui.dp(4), 0);
      star.setImageTintList(ColorStateList.valueOf(favourite ? ui.onAccent : ui.bg));
      count.setText(Integer.toString(rating));
      count.setVisibility(favourite ? GONE : VISIBLE);
      rated.setContentDescription(favourite ? "Favourite" : rating + (rating == 1 ? " star" : " stars"));
    }
  }
}
