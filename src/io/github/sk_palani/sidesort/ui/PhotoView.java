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

  PhotoView(Context context, Listener swipeListener) {
    super(context);
    listener = swipeListener;
    setScaleType(ScaleType.MATRIX);
    taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
      @Override
      public boolean onDown(MotionEvent event) {
        return true;
      }

      @Override
      public boolean onDoubleTap(MotionEvent event) {
        swiping = false;
        listener.onDoubleTap();
        return true;
      }
    });
    taps.setIsLongpressEnabled(false);
    pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override
      public boolean onScale(ScaleGestureDetector detector) {
        zoomAt(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
        return true;
      }
    });
    pinch.setQuickScaleEnabled(false); // double-tap belongs to the prefix
  }

  /**
   * The main direction of a drag, or NONE while it is too diagonal to be sure.
   */
  static int direction(float deltaX, float deltaY) {
    float distanceX = Math.abs(deltaX), distanceY = Math.abs(deltaY);
    return distanceX > 1.5f * distanceY ? deltaX < 0 ? LEFT : RIGHT : distanceY > 1.5f * distanceX ? deltaY < 0 ? UP : DOWN : NONE;
  }

  void show(Drawable image) {
    tracking = false;
    setImageDrawable(image);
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
  void fly(int direction) {
    animate().cancel();
    animate().translationX(direction == LEFT ? -getWidth() : direction == RIGHT ? getWidth() : 0)
        .translationY(direction == UP ? -getHeight() : direction == DOWN ? getHeight() : 0).alpha(0).setDuration(FLY);
  }

  private void zoomAt(float newZoom, float focusX, float focusY) {
    newZoom = Math.max(1, Math.min(8, newZoom));
    float fromCentreX = focusX - getWidth() / 2f, fromCentreY = focusY - getHeight() / 2f, factor = newZoom / zoom;
    panX = fromCentreX - (fromCentreX - panX) * factor;
    panY = fromCentreY - (fromCentreY - panY) * factor;
    zoom = newZoom;
    apply();
  }

  private void apply() {
    Drawable image     = getDrawable();
    float    viewWidth = getWidth(), viewHeight = getHeight();
    if (image == null || viewWidth == 0 || viewHeight == 0 || image.getIntrinsicWidth() <= 0) return;
    float imageWidth = image.getIntrinsicWidth(), imageHeight = image.getIntrinsicHeight();
    float scale      = Math.min(viewWidth / imageWidth, viewHeight / imageHeight) * zoom;
    float maxPanX    = Math.max(0, (imageWidth * scale - viewWidth) / 2), maxPanY = Math.max(0, (imageHeight * scale - viewHeight) / 2);
    panX = Math.max(-maxPanX, Math.min(maxPanX, panX));
    panY = Math.max(-maxPanY, Math.min(maxPanY, panY));
    Matrix matrix = new Matrix();
    matrix.setScale(scale, scale);
    matrix.postTranslate((viewWidth - imageWidth * scale) / 2 + panX, (viewHeight - imageHeight * scale) / 2 + panY);
    setImageMatrix(matrix);
  }

  @Override
  protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
    super.onSizeChanged(width, height, oldWidth, oldHeight);
    apply();
  }

  private float progress(float deltaX, float deltaY) {
    return Math.max(Math.abs(deltaX), Math.abs(deltaY)) / (Math.min(getWidth(), getHeight()) / 5f);
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    int action = event.getActionMasked();
    // The view itself slides while dragging, so measure the drag on the screen.
    float touchX = event.getRawX(), touchY = event.getRawY();
    if (action == MotionEvent.ACTION_DOWN) {
      tracking = isEnabled();
      swiping  = zoom <= 1.01f;
      startX   = lastX = touchX;
      startY   = lastY = touchY;
    }
    if (!tracking) return true;
    taps.onTouchEvent(event);
    if (tracking) pinch.onTouchEvent(event);
    switch (action) {
      case MotionEvent.ACTION_POINTER_DOWN:
        swiping = false;
        home(false);
        listener.onDrag(NONE, 0);
        break;
      case MotionEvent.ACTION_POINTER_UP:
        lastX = Float.NaN;
        break;
      case MotionEvent.ACTION_MOVE:
        if (event.getPointerCount() > 1) break;
        if (Float.isNaN(lastX)) {
          lastX = touchX;
          lastY = touchY;
        }
        if (swiping) {
          setTranslationX(touchX - startX);
          setTranslationY(touchY - startY);
          setRotation((touchX - startX) / Math.max(1, getWidth()) * 5);
          listener.onDrag(direction(touchX - startX, touchY - startY), progress(touchX - startX, touchY - startY));
        } else if (zoom > 1) {
          panX += touchX - lastX;
          panY += touchY - lastY;
          apply();
        }
        lastX = touchX;
        lastY = touchY;
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        tracking = false;
        listener.onDrag(NONE, 0);
        int direction = swiping && action == MotionEvent.ACTION_UP && progress(touchX - startX, touchY - startY) >= 1
            ? direction(touchX - startX, touchY - startY)
            : NONE;
        if (direction == NONE) home(true);
        else listener.onSwipe(direction);
        break;
      default:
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
