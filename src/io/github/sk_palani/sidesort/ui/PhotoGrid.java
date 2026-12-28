package io.github.sk_palani.sidesort.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.GridView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
      if (y < edge) scrollListBy(-step);
      else if (y > getHeight() - edge) scrollListBy(step);
      selectTo();
      postOnAnimation(this);
    }
  };
  List<File> items  = new ArrayList<>();
  boolean    swipes = true, tapSelects;
  private Set<File> before = new LinkedHashSet<>();
  private int       mode, anchor, downItem;
  private float downX, downY, x, y;
  private boolean adding;

  PhotoGrid(Context c, Listener l) {
    super(c);
    listener = l;
    slop     = (int) (16 * getResources().getDisplayMetrics().density);
    setOnItemClickListener((p, v, i, id) -> {
      if (selected.isEmpty() && !tapSelects) {
        listener.onOpen(i);
        return;
      }
      File f = items.get(i);
      if (!selected.remove(f)) selected.add(f);
      listener.onSelection();
    });
    setOnItemLongClickListener((p, v, i, id) -> {
      mode   = SELECTING;
      anchor = i;
      adding = !selected.contains(items.get(i));
      before = new LinkedHashSet<>(selected);
      selectTo();
      postOnAnimation(edgeScroll);
      return true;
    });
  }

  private void selectTo() {
    int to = pointToPosition((int) x, (int) y);
    if (to == INVALID_POSITION) return;
    Set<File> now = new LinkedHashSet<>(before);
    for (int i = Math.min(anchor, to); i <= Math.max(anchor, to) && i < items.size(); i++)
      if (adding) now.add(items.get(i));
      else now.remove(items.get(i));
    if (now.equals(selected)) return;
    selected.clear();
    selected.addAll(now);
    listener.onSelection();
  }

  private int direction() {
    return x < downX ? PhotoView.LEFT : PhotoView.RIGHT;
  }

  private float progress() {
    return Math.abs(x - downX) / (getWidth() / 5f);
  }

  private void cancelSuper(MotionEvent e) {
    MotionEvent c = MotionEvent.obtain(e);
    c.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(c);
    c.recycle();
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent e) {
    x = e.getX();
    y = e.getY();
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        mode = IDLE;
        downX = x;
        downY = y;
        downItem = pointToPosition((int) x, (int) y);
        break;
      case MotionEvent.ACTION_MOVE:
        if (mode == IDLE && swipes && isEnabled() && downItem >= 0 && downItem < items.size()
            && selected.contains(items.get(downItem))
            && Math.abs(x - downX) > slop && Math.abs(x - downX) > 2 * Math.abs(y - downY)) {
          mode = SWIPING;
          cancelSuper(e);
        }
        if (mode == SWIPING) listener.onDrag(direction(), progress());
        if (mode != IDLE) return true;
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        int was = mode;
        mode = IDLE;
        if (was == SELECTING) {
          cancelSuper(e);
          return true;
        }
        if (was == SWIPING) {
          listener.onDrag(PhotoView.NONE, 0);
          int d = direction();
          if (progress() >= 1 && e.getActionMasked() == MotionEvent.ACTION_UP) listener.onSwipe(d);
          return true;
        }
        break;
      default:
        if (mode != IDLE) return true;
    }
    return super.dispatchTouchEvent(e);
  }

  interface Listener {
    void onSelection();

    void onSwipe(int direction);

    void onDrag(int direction, float progress);

    void onOpen(int position);
  }
}
