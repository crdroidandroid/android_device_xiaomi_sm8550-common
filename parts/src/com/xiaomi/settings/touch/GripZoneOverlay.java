/*
 * Copyright (C) 2025 TheMysticle
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.touch;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.Surface;
import android.view.View;
import android.view.animation.PathInterpolator;

import org.lineageos.settings.Constants;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Briefly highlights the grip rejection zones on the real screen edges.
 * It draws the zones the touch driver reports as applied, so what is shown is
 * what the driver filters, and it lives in the activity's own window overlay:
 * no extra window or permission, and it goes away with the activity.
 */
public class GripZoneOverlay {

    private static final String TAG = "GripZoneOverlay";

    private static final long FADE_IN_MS = 150;
    private static final long HOLD_MS = 1800;
    private static final long FADE_OUT_MS = 350;
    private static final int TYPE_CORNER = 0;
    private static final int TYPE_EDGE = 1;

    private final Activity mActivity;
    private final ZoneDrawable mDrawable = new ZoneDrawable();
    private ValueAnimator mAnimator;
    private boolean mAttached;

    public GripZoneOverlay(Activity activity) {
        mActivity = activity;
    }

    /** Re-reads the zones and shows them for a moment. */
    public void show() {
        View decor = mActivity.getWindow().getDecorView();
        if (!decor.isAttachedToWindow() || !mDrawable.load(mActivity, decor)) {
            return;
        }
        if (!mAttached) {
            decor.getOverlay().add(mDrawable);
            mAttached = true;
        }
        mDrawable.setBounds(0, 0, decor.getWidth(), decor.getHeight());

        if (mAnimator != null) mAnimator.cancel();
        float start = mDrawable.getAlpha() / 255f;
        long total = FADE_IN_MS + HOLD_MS + FADE_OUT_MS;
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(total);
        mAnimator.setInterpolator(null);
        PathInterpolator ease = new PathInterpolator(0.2f, 0f, 0f, 1f);
        mAnimator.addUpdateListener(a -> {
            float t = a.getAnimatedFraction() * total;
            float alpha;
            if (t < FADE_IN_MS) {
                alpha = start + (1f - start) * ease.getInterpolation(t / FADE_IN_MS);
            } else if (t < FADE_IN_MS + HOLD_MS) {
                alpha = 1f;
            } else {
                alpha = 1f - ease.getInterpolation((t - FADE_IN_MS - HOLD_MS) / FADE_OUT_MS);
            }
            mDrawable.setAlpha(Math.round(alpha * 255));
        });
        mAnimator.start();
    }

    /** Removes the overlay immediately, e.g. when the page goes away. */
    public void hide() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
        if (mAttached) {
            mActivity.getWindow().getDecorView().getOverlay().remove(mDrawable);
            mAttached = false;
        }
        mDrawable.setAlpha(0);
    }

    private static class ZoneDrawable extends Drawable {
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<RectF> mEdges = new ArrayList<>();
        private final List<RectF> mCorners = new ArrayList<>();
        private int mAlpha;
        private int mColor;
        private float mRadius;

        /** Reads the driver's zones and maps them into decor view pixels. */
        boolean load(Activity activity, View decor) {
            List<String> lines;
            try {
                lines = Files.readAllLines(Paths.get(Constants.NODE_GRIP_ZONES));
            } catch (IOException | SecurityException e) {
                Log.w(TAG, "Cannot read grip zones", e);
                return false;
            }
            if (lines.isEmpty()) return false;

            String[] size = lines.get(0).trim().split("\\s+");
            if (size.length != 2) return false;
            int panelW = Integer.parseInt(size[0]);
            int panelH = Integer.parseInt(size[1]);

            int rotation = activity.getDisplay().getRotation();
            Rect screen = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            boolean sideways = rotation == Surface.ROTATION_90
                    || rotation == Surface.ROTATION_270;
            float sx = screen.width() / (float) (sideways ? panelH : panelW);
            float sy = screen.height() / (float) (sideways ? panelW : panelH);
            int[] origin = new int[2];
            decor.getLocationOnScreen(origin);

            mEdges.clear();
            mCorners.clear();
            for (int i = 1; i < lines.size(); i++) {
                String[] f = lines.get(i).trim().split("\\s+");
                if (f.length != 5) continue;
                int type = Integer.parseInt(f[0]);
                if (type != TYPE_EDGE && type != TYPE_CORNER) continue; // dead zones are 1 px
                RectF r = rotate(rotation, panelW, panelH,
                        Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                        Integer.parseInt(f[3]) + 1, Integer.parseInt(f[4]) + 1);
                r.set(r.left * sx - origin[0], r.top * sy - origin[1],
                        r.right * sx - origin[0], r.bottom * sy - origin[1]);
                if (r.width() < 1 || r.height() < 1) continue;
                (type == TYPE_EDGE ? mEdges : mCorners).add(r);
            }

            TypedArray a = activity.obtainStyledAttributes(
                    new int[] { android.R.attr.colorAccent });
            mColor = a.getColor(0, 0xff3d7bf7);
            a.recycle();
            float density = activity.getResources().getDisplayMetrics().density;
            mRadius = 12 * density;
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeWidth(2 * density);
            invalidateSelf();
            return true;
        }

        /*
         * Panel coordinates are in the natural (portrait) orientation; map a
         * rectangle into the coordinates of the current display rotation.
         */
        private static RectF rotate(int rotation, int w, int h,
                float l, float t, float r, float b) {
            switch (rotation) {
                case Surface.ROTATION_90: // natural top is on the left
                    return new RectF(t, w - r, b, w - l);
                case Surface.ROTATION_180:
                    return new RectF(w - r, h - b, w - l, h - t);
                case Surface.ROTATION_270: // natural top is on the right
                    return new RectF(h - b, l, h - t, r);
                default:
                    return new RectF(l, t, r, b);
            }
        }

        @Override
        public void draw(Canvas canvas) {
            if (mAlpha == 0) return;
            drawZones(canvas, mEdges, 0.30f);
            drawZones(canvas, mCorners, 0.45f);
        }

        private void drawZones(Canvas canvas, List<RectF> zones, float fillAlpha) {
            mFill.setColor(mColor);
            mFill.setAlpha(Math.round(mAlpha * fillAlpha));
            mStroke.setColor(mColor);
            mStroke.setAlpha(Math.round(mAlpha * 0.8f));
            for (RectF r : zones) {
                canvas.drawRoundRect(r, mRadius, mRadius, mFill);
                canvas.drawRoundRect(r, mRadius, mRadius, mStroke);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            if (mAlpha != alpha) {
                mAlpha = alpha;
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return mAlpha;
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
