package com.akansh.plugins.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.appcompat.widget.AppCompatImageView;

/** Keep the image inside the viewport and hand horizontal edge drags back to the pager. */
final class ScreenshotImage extends AppCompatImageView {
    private final Matrix transform = new Matrix();
    private final RectF bounds = new RectF();
    private final ScaleGestureDetector pinch;
    private final GestureDetector taps;
    private float zoom = 1f;
    private float lastX;
    private float lastY;

    ScreenshotImage(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                scale(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTap(MotionEvent event) {
                scale(zoom > 1f ? 1f : 2.5f, event.getX(), event.getY());
                return true;
            }
        });
    }

    void display(Bitmap bitmap) {
        setImageBitmap(bitmap);
        resetZoom();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        resetZoom();
    }

    void resetZoom() {
        zoom = 1f;
        if (getDrawable() == null || getWidth() == 0 || getHeight() == 0) return;
        bounds.set(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
        transform.setRectToRect(bounds, new RectF(0, 0, getWidth(), getHeight()), Matrix.ScaleToFit.CENTER);
        constrain();
    }

    private void scale(float requested, float x, float y) {
        float next = Math.max(1f, Math.min(6f, requested));
        transform.postScale(next / zoom, next / zoom, x, y);
        zoom = next;
        constrain();
    }

    private void constrain() {
        bounds.set(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
        transform.mapRect(bounds);
        float dx = bounds.width() <= getWidth() ? getWidth() / 2f - bounds.centerX()
                : Math.min(0, -bounds.left) + Math.max(0, getWidth() - bounds.right);
        float dy = bounds.height() <= getHeight() ? getHeight() / 2f - bounds.centerY()
                : Math.min(0, -bounds.top) + Math.max(0, getHeight() - bounds.bottom);
        transform.postTranslate(dx, dy);
        bounds.offset(dx, dy);
        setImageMatrix(transform);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (getDrawable() == null) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(zoom > 1f || event.getPointerCount() > 1);
        }
        pinch.onTouchEvent(event);
        taps.onTouchEvent(event);
        int index = action == MotionEvent.ACTION_POINTER_UP && event.getActionIndex() == 0 ? 1 : 0;
        float x = event.getX(index);
        float y = event.getY(index);
        if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1 && zoom > 1f) {
            float dx = x - lastX;
            float dy = y - lastY;
            boolean outward = (dx > 0 && bounds.left >= -0.5f)
                    || (dx < 0 && bounds.right <= getWidth() + 0.5f);
            if (outward && Math.abs(dx) > Math.abs(dy)) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            transform.postTranslate(dx, dy);
            constrain();
        }
        lastX = x;
        lastY = y;
        return true;
    }
}
