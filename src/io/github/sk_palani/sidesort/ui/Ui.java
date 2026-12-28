package io.github.sk_palani.sidesort.ui;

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

import java.util.function.Consumer;

/**
 * Colours and building blocks: light or dark with the system, wallpaper colours where Android has them (12 and up).
 */
final class Ui {
  final int bg, card, high, text, dim, accent, onAccent;
  final         int[]    action; // left, right, keep, trash
  final         boolean  dark;
  private final Context  c;
  private final Typeface normal, bold;

  Ui(Context c) {
    this.c   = c;
    dark     = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    bg       = color(dark ? "neutral1_900" : "neutral1_10", dark ? 0xFF1A1714 : 0xFFFBF4EA);
    card     = color(dark ? "neutral1_800" : "neutral1_50", dark ? 0xFF28231E : 0xFFF2E8DA);
    high     = color(dark ? "neutral2_700" : "neutral2_100", dark ? 0xFF3A332C : 0xFFE6D9C7);
    text     = color(dark ? "neutral1_50" : "neutral1_900", dark ? 0xFFEDE3D6 : 0xFF211B14);
    dim      = color(dark ? "neutral2_300" : "neutral2_600", dark ? 0xFFB8AB9B : 0xFF6B5F51);
    accent   = color(dark ? "accent1_200" : "accent1_600", dark ? 0xFFF0BD80 : 0xFF8A5A1F);
    onAccent = color(dark ? "accent1_800" : "accent1_0", dark ? 0xFF432B0B : 0xFFFFFFFF);
    action   = dark ? new int[]{0xFF8FC2E8, 0xFF93D3A2, 0xFFE8C77E, 0xFFF2A79B} : new int[]{0xFF1F6391,
                                                                                            0xFF2A6E3F,
                                                                                            0xFF7A5900,
                                                                                            0xFFA83B2C};
    // The system's own font, so a font chosen for the whole device is used here too.
    int f = Resources.getSystem().getIdentifier("config_bodyFontFamily", "string", "android");
    normal = Typeface.create(f == 0 ? "sans-serif" : c.getString(f), Typeface.NORMAL);
    bold   = Typeface.create(normal, 600, false);
  }

  static int alpha(int color, float a) {
    return Color.argb(Math.round(a * 255), Color.red(color), Color.green(color), Color.blue(color));
  }

  static LinearLayout.LayoutParams share(int height) {
    return new LinearLayout.LayoutParams(0, height, 1);
  }

  private int color(String system, int fallback) {
    if (Build.VERSION.SDK_INT < 31) return fallback;
    int id = c.getResources().getIdentifier("system_" + system, "color", "android");
    return id == 0 ? fallback : c.getColor(id);
  }

  int dp(float v) {
    return Math.round(v * c.getResources().getDisplayMetrics().density);
  }

  GradientDrawable shape(int color, float radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  Drawable touch(int color, float radius) {
    return new RippleDrawable(ColorStateList.valueOf(alpha(text, .16f)), shape(color, radius), shape(-1, radius));
  }

  void round(View v, float radius) {
    v.setClipToOutline(true);
    v.setOutlineProvider(new ViewOutlineProvider() {
      @Override
      public void getOutline(View x, Outline o) {
        o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), dp(radius));
      }
    });
  }

  LinearLayout column() {
    return line(LinearLayout.VERTICAL);
  }

  LinearLayout row() {
    LinearLayout l = line(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  private LinearLayout line(int o) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(o);
    return l;
  }

  TextView text(String s, float size, int color, boolean strong) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setTypeface(strong ? bold : normal);
    return t;
  }

  TextView one(TextView t) {
    t.setSingleLine();
    t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    return t;
  }

  ImageView icon(int id, int color, String says) {
    ImageView v = new ImageView(c);
    v.setImageResource(id);
    v.setImageTintList(ColorStateList.valueOf(color));
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    v.setContentDescription(says);
    return v;
  }

  /**
   * A round 48 dp icon button.
   */
  ImageView iconButton(int id, String says, View.OnClickListener click) {
    ImageView v = icon(id, text, says);
    v.setPadding(dp(12), dp(12), dp(12), dp(12));
    v.setBackground(touch(0, 24));
    v.setOnClickListener(click);
    v.setTooltipText(says);
    v.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
    return v;
  }

  /**
   * A pill-shaped button with an optional icon.
   */
  LinearLayout pill(String s, int icon, int fill, int ink, View.OnClickListener click) {
    LinearLayout l = row();
    l.setGravity(Gravity.CENTER);
    l.setPadding(dp(icon == 0 ? 20 : 16), 0, dp(20), 0);
    l.setMinimumHeight(dp(48));
    if (icon != 0) l.addView(icon(icon, ink, null), new LinearLayout.LayoutParams(dp(30), dp(22)));
    l.addView(one(text(s, 16, ink, true)));
    l.setBackground(touch(fill, 24));
    l.setOnClickListener(click);
    return l;
  }

  /**
   * One line in a sheet: icon and text.
   */
  LinearLayout item(int icon, String s, String under, View.OnClickListener click) {
    return item(icon, accent, s, under, dim, click);
  }

  private LinearLayout item(int icon, int iconInk, String s, String under, int underInk, View.OnClickListener click) {
    LinearLayout l = row();
    l.setMinimumHeight(dp(56));
    l.setPadding(dp(12), dp(6), dp(12), dp(6));
    l.addView(icon(icon, iconInk, null), new LinearLayout.LayoutParams(dp(24), dp(24)));
    LinearLayout t = column();
    t.setPadding(dp(16), 0, 0, 0);
    t.addView(one(text(s, 17, text, false)));
    if (under != null) t.addView(one(text(under, 14, underInk, false)));
    l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    l.setBackground(touch(0, 16));
    l.setOnClickListener(click);
    return l;
  }

  /**
   * A small label: filled when on, only an outline when off.
   */
  LinearLayout chip(int icon, String s, boolean on) {
    LinearLayout l = row();
    l.setPadding(dp(8), dp(3), dp(10), dp(3));
    int ink = on ? accent : dim;
    l.addView(icon(icon, ink, null), new LinearLayout.LayoutParams(dp(16), dp(16)));
    TextView t = one(text(s, 13, ink, false));
    t.setPadding(dp(6), 0, 0, 0);
    l.addView(t);
    GradientDrawable d = shape(on ? alpha(accent, .18f) : 0, 14);
    if (!on) d.setStroke(dp(1), alpha(dim, .6f));
    l.setBackground(d);
    return l;
  }

  CheckBox check(String s, boolean on) {
    CheckBox b = new CheckBox(c);
    b.setText(s);
    b.setTextSize(15);
    b.setTextColor(text);
    b.setTypeface(normal);
    b.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{accent, dim}));
    b.setChecked(on);
    b.setMinHeight(dp(48));
    return b;
  }

  LinearLayout.LayoutParams gap(int w, int h, int left, int top, int right, int bottom) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
    p.setMargins(dp(left), dp(top), dp(right), dp(bottom));
    return p;
  }

  /**
   * A panel that slides up from the bottom, in place of old-style dialog boxes.
   */
  final class Sheet {
    final         LinearLayout body = column();
    private final LinearLayout box  = column(), buttons = row();
    private final Dialog d;

    Sheet(Activity a, String title, String note) {
      d = new Dialog(a, R.style.Sheet);
      box.setBackground(shape(card, 28));
      box.setPadding(dp(20), dp(20), dp(20), dp(16));
      box.addView(text(title, 22, text, true));
      if (note != null) {
        TextView n = text(note, 15, dim, false);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
      }
      ScrollView s = new ScrollView(a);
      s.addView(body);
      body.setPadding(0, dp(12), 0, dp(12));
      box.addView(s, new LinearLayout.LayoutParams(-1, -2, 1));
      buttons.setGravity(Gravity.END);
      box.addView(buttons);
    }

    Sheet button(String s, boolean main, Runnable r) {
      LinearLayout b = pill(s, 0, main ? accent : 0, main ? onAccent : accent, v -> {
        d.dismiss();
        if (r != null) r.run();
      });
      buttons.addView(b, gap(-2, dp(48), 4, 0, 0, 0));
      return this;
    }

    Sheet item(int icon, String s, String under, Runnable r) {
      body.addView(Ui.this.item(icon, s, under, v -> {
        d.dismiss();
        r.run();
      }));
      return this;
    }

    /**
     * A setting: its value stands out once it is set, and is grey when not (null).
     */
    Sheet setting(int icon, String s, String value, Runnable r) {
      int ink = value == null ? dim : accent;
      body.addView(Ui.this.item(icon, ink, s, value == null ? "Not set" : value, ink, v -> {
        d.dismiss();
        r.run();
      }));
      return this;
    }

    /**
     * An on/off setting with a switch. The sheet stays open.
     */
    Sheet toggle(int icon, String s, String onText, String offText, boolean on, Consumer<Boolean> changed) {
      Switch       w     = new Switch(c);
      LinearLayout l     = Ui.this.item(icon, dim, s, " ", dim, v -> w.toggle());
      ImageView    i     = (ImageView) l.getChildAt(0);
      TextView     under = (TextView) ((LinearLayout) l.getChildAt(1)).getChildAt(1);
      Consumer<Boolean> look = x -> {
        i.setImageTintList(ColorStateList.valueOf(x ? accent : dim));
        under.setText(x ? onText : offText);
        under.setTextColor(x ? accent : dim);
      };
      int[][] states = {{android.R.attr.state_checked}, {}};
      w.setThumbTintList(new ColorStateList(states, new int[]{accent, dim}));
      w.setTrackTintList(new ColorStateList(states, new int[]{alpha(accent, .5f), alpha(dim, .5f)}));
      w.setChecked(on);
      w.setClickable(false); // the whole line is the button
      w.setFocusable(false);
      look.accept(on);
      w.setOnCheckedChangeListener((v, x) -> {
        look.accept(x);
        changed.accept(x);
      });
      l.addView(w);
      body.addView(l);
      return this;
    }

    /**
     * Something to do rather than a setting.
     */
    Sheet action(int icon, String s, String under, Runnable r) {
      body.addView(Ui.this.item(icon, text, s, under, dim, v -> {
        d.dismiss();
        r.run();
      }));
      return this;
    }

    Sheet divider() {
      View v = new View(c);
      v.setBackgroundColor(alpha(dim, .3f));
      body.addView(v, gap(-1, dp(1), 12, 8, 12, 8));
      return this;
    }

    void show() {
      d.setContentView(box);
      Window w     = d.getWindow();
      int    width = c.getResources().getDisplayMetrics().widthPixels;
      w.setLayout(Math.min(width - dp(16), dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT);
      WindowManager.LayoutParams p = w.getAttributes();
      p.gravity   = Gravity.BOTTOM;
      p.y         = dp(8);
      p.dimAmount = .5f;
      w.setAttributes(p);
      for (int i = 0; i < body.getChildCount(); i++)
        if (body.getChildAt(i) instanceof EditText) {
          body.getChildAt(i).requestFocus();
          w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
      d.show();
    }
  }
}
