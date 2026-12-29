package io.github.sk_palani.sidesort.ui;

import java.util.function.Consumer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import io.github.sk_palani.sidesort.R;

/**
 * Colours and building blocks: light or dark with the system, wallpaper colours where Android has them (12 and up).
 */
final class Ui {
  final int bg, card, high, text, dim, accent, onAccent;
  final         int[]    action; // left, right, keep, trash
  final         boolean  dark;
  private final Context  context;
  private final Typeface normal, bold;

  Ui(Context context) {
    this.context = context;
    dark         = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    bg       = color("neutral1_10", 0xFFFBF4EA, "neutral1_900", 0xFF1A1714);
    card     = color("neutral1_50", 0xFFF2E8DA, "neutral1_800", 0xFF28231E);
    high     = color("neutral2_100", 0xFFE6D9C7, "neutral2_700", 0xFF3A332C);
    text     = color("neutral1_900", 0xFF211B14, "neutral1_50", 0xFFEDE3D6);
    dim      = color("neutral2_600", 0xFF6B5F51, "neutral2_300", 0xFFB8AB9B);
    accent   = color("accent1_600", 0xFF8A5A1F, "accent1_200", 0xFFF0BD80);
    onAccent = color("accent1_0", 0xFFFFFFFF, "accent1_800", 0xFF432B0B);
    action       = dark ? new int[]{0xFF8FC2E8, 0xFF93D3A2, 0xFFE8C77E, 0xFFF2A79B} : new int[]{0xFF1F6391,
                                                                                                0xFF2A6E3F,
                                                                                                0xFF7A5900,
                                                                                                0xFFA83B2C};
    // The system's own font, so a font chosen for the whole device is used here too.
    int fontName = Resources.getSystem().getIdentifier("config_bodyFontFamily", "string", "android");
    normal = Typeface.create(fontName == 0 ? "sans-serif" : context.getString(fontName), Typeface.NORMAL);
    bold   = Typeface.create(normal, 600, false);
  }

  static int alpha(int color, float opacity) {
    return Color.argb(Math.round(opacity * 255), Color.red(color), Color.green(color), Color.blue(color));
  }

  static LinearLayout.LayoutParams share(int height) {
    return new LinearLayout.LayoutParams(0, height, 1);
  }

  /**
   * A wallpaper colour for the light or the dark style, or our own colour where Android has none.
   */
  private int color(String light, int lightFallback, String night, int nightFallback) {
    String system   = dark ? night : light;
    int    fallback = dark ? nightFallback : lightFallback;
    if (Build.VERSION.SDK_INT < 31) return fallback;
    int id = context.getResources().getIdentifier("system_" + system, "color", "android");
    return id == 0 ? fallback : context.getColor(id);
  }

  int dp(float value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }

  GradientDrawable shape(int color, float radius) {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(color);
    drawable.setCornerRadius(dp(radius));
    return drawable;
  }

  Drawable touch(int color, float radius) {
    return new RippleDrawable(ColorStateList.valueOf(alpha(text, .16f)), shape(color, radius), shape(-1, radius));
  }

  void round(View view, float radius) {
    view.setClipToOutline(true);
    view.setOutlineProvider(new ViewOutlineProvider() {
      @Override
      public void getOutline(View target, Outline outline) {
        outline.setRoundRect(0, 0, target.getWidth(), target.getHeight(), dp(radius));
      }
    });
  }

  LinearLayout column() {
    return line(LinearLayout.VERTICAL);
  }

  LinearLayout row() {
    LinearLayout row = line(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    return row;
  }

  private LinearLayout line(int orientation) {
    LinearLayout layout = new LinearLayout(context);
    layout.setOrientation(orientation);
    return layout;
  }

  TextView text(String content, float size, int color, boolean strong) {
    TextView label = new TextView(context);
    label.setText(content);
    label.setTextSize(size);
    label.setTextColor(color);
    label.setTypeface(strong ? bold : normal);
    return label;
  }

  TextView one(TextView label) {
    label.setSingleLine();
    label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    return label;
  }

  ImageView icon(int id, int color, String says) {
    ImageView image = new ImageView(context);
    image.setImageResource(id);
    image.setImageTintList(ColorStateList.valueOf(color));
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setContentDescription(says);
    return image;
  }

  /**
   * A round 48 dp icon button.
   */
  ImageView iconButton(int id, String says, View.OnClickListener click) {
    ImageView button = icon(id, text, says);
    button.setPadding(dp(12), dp(12), dp(12), dp(12));
    button.setBackground(touch(0, 24));
    button.setOnClickListener(click);
    button.setTooltipText(says);
    button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
    return button;
  }

  /**
   * A pill-shaped button with an optional icon.
   */
  LinearLayout pill(String title, int icon, int fill, int ink, View.OnClickListener click) {
    LinearLayout button = row();
    button.setGravity(Gravity.CENTER);
    button.setPadding(dp(icon == 0 ? 20 : 16), 0, dp(20), 0);
    button.setMinimumHeight(dp(48));
    if (icon != 0) button.addView(icon(icon, ink, null), new LinearLayout.LayoutParams(dp(30), dp(22)));
    button.addView(one(text(title, 16, ink, true)));
    button.setBackground(touch(fill, 24));
    button.setOnClickListener(click);
    return button;
  }

  /**
   * One line in a sheet: icon and text.
   */
  LinearLayout item(int icon, String title, String under, View.OnClickListener click) {
    return item(icon, accent, title, under, dim, click);
  }

  private LinearLayout item(int icon, int iconInk, String title, String under, int underInk, View.OnClickListener click) {
    LinearLayout row = row();
    row.setMinimumHeight(dp(56));
    row.setPadding(dp(12), dp(6), dp(12), dp(6));
    row.addView(icon(icon, iconInk, null), new LinearLayout.LayoutParams(dp(24), dp(24)));
    LinearLayout lines = column();
    lines.setPadding(dp(16), 0, 0, 0);
    lines.addView(one(text(title, 17, text, false)));
    if (under != null) lines.addView(one(text(under, 14, underInk, false)));
    row.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));
    row.setBackground(touch(0, 16));
    row.setOnClickListener(click);
    return row;
  }

  /**
   * A small label: filled when on, only an outline when off.
   */
  LinearLayout chip(int icon, String title, boolean on) {
    LinearLayout chip = row();
    chip.setPadding(dp(8), dp(3), dp(10), dp(3));
    int ink = on ? accent : dim;
    chip.addView(icon(icon, ink, null), new LinearLayout.LayoutParams(dp(16), dp(16)));
    TextView label = one(text(title, 13, ink, false));
    label.setEllipsize(TextUtils.TruncateAt.END);
    label.setPadding(dp(6), 0, 0, 0);
    chip.addView(label);
    GradientDrawable background = shape(on ? alpha(accent, .18f) : 0, 14);
    if (!on) background.setStroke(dp(1), alpha(dim, .6f));
    chip.setBackground(background);
    return chip;
  }

  CheckBox check(String title, boolean on) {
    CheckBox box = new CheckBox(context);
    box.setText(title);
    box.setTextSize(15);
    box.setTextColor(text);
    box.setTypeface(normal);
    box.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{accent, dim}));
    box.setChecked(on);
    box.setMinHeight(dp(48));
    return box;
  }

  LinearLayout.LayoutParams gap(int width, int height, int left, int top, int right, int bottom) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
    params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
    return params;
  }

  /**
   * A panel that slides up from the bottom, in place of old-style dialog boxes.
   */
  final class Sheet {
    final         LinearLayout body = column();
    private final LinearLayout box  = column(), buttons = row();
    private final Dialog dialog;

    Sheet(Activity activity, String title, String note) {
      dialog = new Dialog(activity, R.style.Sheet);
      box.setBackground(shape(card, 28));
      box.setPadding(dp(20), dp(20), dp(20), dp(16));
      box.addView(text(title, 22, text, true));
      if (note != null) {
        TextView noteText = text(note, 15, dim, false);
        noteText.setPadding(0, dp(6), 0, 0);
        box.addView(noteText);
      }
      ScrollView scroll = new ScrollView(activity);
      scroll.addView(body);
      body.setPadding(0, dp(12), 0, dp(12));
      box.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
      buttons.setGravity(Gravity.END);
      box.addView(buttons);
    }

    Sheet button(String title, boolean main, Runnable action) {
      LinearLayout button = pill(title, 0, main ? accent : 0, main ? onAccent : accent, view -> {
        dialog.dismiss();
        if (action != null) action.run();
      });
      buttons.addView(button, gap(-2, dp(48), 4, 0, 0, 0));
      return this;
    }

    Sheet item(int icon, String title, String under, Runnable action) {
      body.addView(Ui.this.item(icon, title, under, view -> {
        dialog.dismiss();
        action.run();
      }));
      return this;
    }

    /**
     * A setting: its value stands out once it is set, and is grey when not (null).
     */
    Sheet setting(int icon, String title, String value, Runnable action) {
      int ink = value == null ? dim : accent;
      body.addView(Ui.this.item(icon, ink, title, value == null ? "Not set" : value, ink, view -> {
        dialog.dismiss();
        action.run();
      }));
      return this;
    }

    /**
     * An on/off setting with a switch. The sheet stays open.
     */
    Sheet toggle(int icon, String title, String onText, String offText, boolean on, Consumer<Boolean> changed) {
      Switch       toggle = new Switch(context);
      LinearLayout row    = Ui.this.item(icon, dim, title, " ", dim, view -> toggle.toggle());
      ImageView    image  = (ImageView) row.getChildAt(0);
      TextView     under  = (TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(1);
      Consumer<Boolean> look = checked -> {
        image.setImageTintList(ColorStateList.valueOf(checked ? accent : dim));
        under.setText(checked ? onText : offText);
        under.setTextColor(checked ? accent : dim);
      };
      int[][] states = {{android.R.attr.state_checked}, {}};
      toggle.setThumbTintList(new ColorStateList(states, new int[]{accent, dim}));
      toggle.setTrackTintList(new ColorStateList(states, new int[]{alpha(accent, .5f), alpha(dim, .5f)}));
      toggle.setChecked(on);
      toggle.setClickable(false); // the whole line is the button
      toggle.setFocusable(false);
      look.accept(on);
      toggle.setOnCheckedChangeListener((button, checked) -> {
        look.accept(checked);
        changed.accept(checked);
      });
      row.addView(toggle);
      body.addView(row);
      return this;
    }

    /**
     * Something to do rather than a setting.
     */
    Sheet action(int icon, String title, String under, Runnable action) {
      body.addView(Ui.this.item(icon, text, title, under, dim, view -> {
        dialog.dismiss();
        action.run();
      }));
      return this;
    }

    Sheet divider() {
      View line = new View(context);
      line.setBackgroundColor(alpha(dim, .3f));
      body.addView(line, gap(-1, dp(1), 12, 8, 12, 8));
      return this;
    }

    void show() {
      dialog.setContentView(box);
      Window window = dialog.getWindow();
      int    width  = context.getResources().getDisplayMetrics().widthPixels;
      window.setLayout(Math.min(width - dp(16), dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT);
      WindowManager.LayoutParams params = window.getAttributes();
      params.gravity   = Gravity.BOTTOM;
      params.y         = dp(8);
      params.dimAmount = .5f;
      window.setAttributes(params);
      for (int index = 0; index < body.getChildCount(); index++)
        if (body.getChildAt(index) instanceof EditText) {
          body.getChildAt(index).requestFocus();
          window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
              | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
      dialog.show();
    }
  }
}
