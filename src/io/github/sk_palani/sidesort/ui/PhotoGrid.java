package io.github.sk_palani.sidesort.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.GridView;

/**
 * Thumbnails. Press and hold, then drag, to select; swipe a selected photo sideways to act on all selected.
 */
final class PhotoGrid extends GridView {
  private static final int IDLE = 0, SELECTING = 1, SWIPING = 2;
  final         Set<File> selected   = new LinkedHashSet<>();
  private final Listener  listener;
  private final int       slop;
  private final Runnable  edgeScroll = new Runnable() {
    @Override
    public void run() {
      if (mode != SELECTING) return;
      int edge = getHeight() / 8, step = Math.max(1, getHeight() / 100);
      if (touchY < edge) scrollListBy(-step);
      else if (touchY > getHeight() - edge) scrollListBy(step);
      selectTo();
      postOnAnimation(this);
    }
  };
  List<File> items  = new ArrayList<>();
  boolean    swipes = true, tapSelects;
  private Set<File> before = new LinkedHashSet<>();
  private int       mode, anchor, downItem;
  private float downX, downY, touchX, touchY;
  private boolean adding;

  PhotoGrid(Context context, Listener gridListener) {
    super(context);
    listener = gridListener;
    slop     = (int) (16 * getResources().getDisplayMetrics().density);
    setOnItemClickListener((parent, view, index, id) -> {
      if (selected.isEmpty() && !tapSelects) {
        listener.onOpen(index);
        return;
      }
      File file = items.get(index);
      if (!selected.remove(file)) selected.add(file);
      listener.onSelection();
    });
    setOnItemLongClickListener((parent, view, index, id) -> {
      mode   = SELECTING;
      anchor = index;
      adding = !selected.contains(items.get(index));
      before = new LinkedHashSet<>(selected);
      selectTo();
      postOnAnimation(edgeScroll);
      return true;
    });
  }

  private void selectTo() {
    int to = pointToPosition((int) touchX, (int) touchY);
    if (to == INVALID_POSITION) return;
    Set<File> now = new LinkedHashSet<>(before);
    for (int index = Math.min(anchor, to); index <= Math.max(anchor, to) && index < items.size(); index++)
      if (adding) now.add(items.get(index));
      else now.remove(items.get(index));
    if (now.equals(selected)) return;
    selected.clear();
    selected.addAll(now);
    listener.onSelection();
  }

  private int direction() {
    return touchX < downX ? PhotoView.LEFT : PhotoView.RIGHT;
  }

  private float progress() {
    return Math.abs(touchX - downX) / (getWidth() / 5f);
  }

  private void cancelSuper(MotionEvent event) {
    MotionEvent cancelled = MotionEvent.obtain(event);
    cancelled.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancelled);
    cancelled.recycle();
  }

  private boolean onSelected() {
    return swipes && isEnabled() && downItem >= 0 && downItem < items.size() && selected.contains(items.get(downItem));
  }

  private boolean movedSideways() {
    float across = Math.abs(touchX - downX);
    return across > slop && across > 2 * Math.abs(touchY - downY);
  }

  /**
   * Ends a selection or a swipe. False if the finger did neither, so the grid handles it.
   */
  private boolean released(MotionEvent event) {
    int was = mode;
    mode = IDLE;
    if (was == SELECTING) cancelSuper(event);
    if (was == SWIPING) {
      listener.onDrag(PhotoView.NONE, 0);
      if (progress() >= 1 && event.getActionMasked() == MotionEvent.ACTION_UP) listener.onSwipe(direction());
    }
    return was != IDLE;
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    touchX = event.getX();
    touchY = event.getY();
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        mode = IDLE;
        downX = touchX;
        downY = touchY;
        downItem = pointToPosition((int) touchX, (int) touchY);
        break;
      case MotionEvent.ACTION_MOVE:
        if (mode == IDLE && onSelected() && movedSideways()) {
          mode = SWIPING;
          cancelSuper(event);
        }
        if (mode == SWIPING) listener.onDrag(direction(), progress());
        if (mode != IDLE) return true;
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        if (released(event)) return true;
        break;
      default:
        if (mode != IDLE) return true;
    }
    return super.dispatchTouchEvent(event);
  }

  interface Listener {
    void onSelection();

    void onSwipe(int direction);

    void onDrag(int direction, float progress);

    void onOpen(int position);
  }
}
