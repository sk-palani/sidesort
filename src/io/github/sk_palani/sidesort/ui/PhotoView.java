package io.github.sk_palani.sidesort.ui;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/**
 * Shows a photo. Drag it left, right, up or down to act, double-tap for the prefix, pinch to zoom.
 */
final class PhotoView extends ImageView {
  static final int NONE = -1, LEFT = 0, RIGHT = 1, UP = 2, DOWN = 3;
  static final  int                  FLY  = 150;
  private final Listener             listener;
  private final GestureDetector      taps;
  private final ScaleGestureDetector pinch;
  private       float                zoom = 1, panX, panY, lastX, lastY, startX, startY;
  private boolean tracking, swiping; // tracking: this touch began on the photo now showing

  PhotoView(Context c, Listener l) {
    super(c);
    listener = l;
    setScaleType(ScaleType.MATRIX);
    taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
      @Override
      public boolean onDown(MotionEvent e) {
        return true;
      }

      @Override
      public boolean onDoubleTap(MotionEvent e) {
        swiping = false;
        listener.onDoubleTap();
        return true;
      }
    });
    taps.setIsLongpressEnabled(false);
    pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override
      public boolean onScale(ScaleGestureDetector d) {
        zoomAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
        return true;
      }
    });
    pinch.setQuickScaleEnabled(false); // double-tap belongs to the prefix
  }

  /**
   * The main direction of a drag, or NONE while it is too diagonal to be sure.
   */
  static int direction(float dx, float dy) {
    float ax = Math.abs(dx), ay = Math.abs(dy);
    return ax > 1.5f * ay ? dx < 0 ? LEFT : RIGHT : ay > 1.5f * ax ? dy < 0 ? UP : DOWN : NONE;
  }

  void show(Drawable d) {
    tracking = false;
    setImageDrawable(d);
    home(false);
    zoom = 1;
    panX = panY = 0;
    apply();
  }

  /**
   * Puts the photo back in the middle.
   */
  void home(boolean smooth) {
    animate().cancel();
    if (smooth) animate().translationX(0).translationY(0).rotation(0).alpha(1).setDuration(160);
    else {
      setTranslationX(0);
      setTranslationY(0);
      setRotation(0);
      setAlpha(1f);
    }
  }

  /**
   * Sends the photo off the screen in the direction it was swiped.
   */
  void fly(int d) {
    animate().cancel();
    animate().translationX(d == LEFT ? -getWidth() : d == RIGHT ? getWidth() : 0)
        .translationY(d == UP ? -getHeight() : d == DOWN ? getHeight() : 0).alpha(0).setDuration(FLY);
  }

  private void zoomAt(float z, float x, float y) {
    z = Math.max(1, Math.min(8, z));
    float cx = x - getWidth() / 2f, cy = y - getHeight() / 2f, k = z / zoom;
    panX = cx - (cx - panX) * k;
    panY = cy - (cy - panY) * k;
    zoom = z;
    apply();
  }

  private void apply() {
    Drawable d  = getDrawable();
    float    vw = getWidth(), vh = getHeight();
    if (d == null || vw == 0 || vh == 0 || d.getIntrinsicWidth() <= 0) return;
    float w  = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
    float s  = Math.min(vw / w, vh / h) * zoom;
    float mx = Math.max(0, (w * s - vw) / 2), my = Math.max(0, (h * s - vh) / 2);
    panX = Math.max(-mx, Math.min(mx, panX));
    panY = Math.max(-my, Math.min(my, panY));
    Matrix m = new Matrix();
    m.setScale(s, s);
    m.postTranslate((vw - w * s) / 2 + panX, (vh - h * s) / 2 + panY);
    setImageMatrix(m);
  }

  @Override
  protected void onSizeChanged(int w, int h, int ow, int oh) {
    super.onSizeChanged(w, h, ow, oh);
    apply();
  }

  private float progress(float dx, float dy) {
    return Math.max(Math.abs(dx), Math.abs(dy)) / (Math.min(getWidth(), getHeight()) / 5f);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    int a = e.getActionMasked();
    // The view itself slides while dragging, so measure the drag on the screen.
    float x = e.getRawX(), y = e.getRawY();
    if (a == MotionEvent.ACTION_DOWN) {
      tracking = isEnabled();
      swiping  = zoom <= 1.01f;
      startX   = lastX = x;
      startY   = lastY = y;
    }
    if (!tracking) return true;
    taps.onTouchEvent(e);
    if (tracking) pinch.onTouchEvent(e);
    switch (a) {
      case MotionEvent.ACTION_POINTER_DOWN:
        swiping = false;
        home(false);
        listener.onDrag(NONE, 0);
        break;
      case MotionEvent.ACTION_POINTER_UP:
        lastX = Float.NaN;
        break;
      case MotionEvent.ACTION_MOVE:
        if (e.getPointerCount() > 1) break;
        if (Float.isNaN(lastX)) {
          lastX = x;
          lastY = y;
        }
        if (swiping) {
          setTranslationX(x - startX);
          setTranslationY(y - startY);
          setRotation((x - startX) / Math.max(1, getWidth()) * 5);
          listener.onDrag(direction(x - startX, y - startY), progress(x - startX, y - startY));
        } else if (zoom > 1) {
          panX += x - lastX;
          panY += y - lastY;
          apply();
        }
        lastX = x;
        lastY = y;
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        tracking = false;
        listener.onDrag(NONE, 0);
        int d = swiping && a == MotionEvent.ACTION_UP && progress(x - startX, y - startY) >= 1 ? direction(x - startX, y - startY) : NONE;
        if (d == NONE) home(true);
        else listener.onSwipe(d);
        break;
    }
    return true;
  }

  interface Listener {
    void onSwipe(int direction);

    void onDrag(int direction, float progress); // from 1 up, letting go does it

    void onDoubleTap();
  }
}
