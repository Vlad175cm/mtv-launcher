package tv.min.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private LauncherView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        view = new LauncherView(this);
        setContentView(view);
        view.loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (view != null) view.onShown();
    }

    @Override
    public void onBackPressed() {
        // The launcher must never close on Back.
    }

    // ---------------------------------------------------------------- model

    static final class AppEntry {
        String label;
        String shortLabel;
        ComponentName component;
        Bitmap icon;
    }

    // ---------------------------------------------------------------- view

    static final class LauncherView extends View implements Runnable {

        private static final int MAX_COLS = 5;
        private static final int ICON_PX = 256;

        private final List<AppEntry> apps = new ArrayList<>();
        private final Map<String, Bitmap> iconCache = new HashMap<>();
        private final Handler ui = new Handler(Looper.getMainLooper());
        private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        private final SimpleDateFormat dateFmt = new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());

        private final Paint pClock = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Paint pDate = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Paint pLabel = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGear = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pFrame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pGlyph = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final android.graphics.Path pTri = new android.graphics.Path();
        private final Paint pBitmap = new Paint(Paint.FILTER_BITMAP_FLAG);

        private int w, h;
        private int cols = 1;
        private float gap, cellW, cellH, tileH, iconW, iconH, labelSize, sidePad;
        private float gridTop, bottomPad;
        private float clockBaseline, dateBaseline;
        private final Rect srcRect = new Rect();
        private final Rect dstRect = new Rect();
        private float gearX, gearY, gearR;

        private float scroll, scrollFrom, scrollTo;
        private float[] amt = new float[0];
        private float[] amtFrom = new float[0];
        private ValueAnimator focusAnim;
        private ValueAnimator scrollAnim;
        private ValueAnimator entranceAnim;
        private float entranceP = 0f;
        private float entranceDur = 240f;
        private float entranceStagger = 20f;

        private int focus = 0;
        private int gearCol = 0;

        private String clockText = "";
        private String dateText = "";

        LauncherView(Context c) {
            super(c);
            setBackgroundColor(Color.BLACK);
            setFocusable(true);
            setFocusableInTouchMode(true);

            pClock.setColor(Color.WHITE);
            pClock.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            pClock.setLetterSpacing(0.0f);

            pDate.setColor(0xE6FFFFFF);
            pDate.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pDate.setLetterSpacing(0.16f);

            pLabel.setColor(Color.WHITE);
            pLabel.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

            pLine.setColor(Color.WHITE);
            pLine.setStyle(Paint.Style.FILL);

            pFrame.setColor(Color.WHITE);
            pFrame.setStyle(Paint.Style.STROKE);

            pGlyph.setColor(Color.WHITE);
            pGlyph.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

            pGear.setColor(Color.WHITE);
            pGear.setStyle(Paint.Style.STROKE);
            pGear.setStrokeCap(Paint.Cap.BUTT);

            updateClock();
            ui.postDelayed(this, 60000 - (System.currentTimeMillis() % 60000) + 20);
        }

        @Override
        public void run() {
            updateClock();
            ui.postDelayed(this, 60000 - (System.currentTimeMillis() % 60000) + 20);
        }

        // ------------------------------------------------------------ layout

        @Override
        protected void onSizeChanged(int nw, int nh, int ow, int oh) {
            super.onSizeChanged(nw, nh, ow, oh);
            w = nw;
            h = nh;
            layoutMetrics();
            rebuildShortLabels();
            clampScroll();
            invalidate();
        }

        private void layoutMetrics() {
            sidePad = w * 0.043f;
            cols = Math.max(1, Math.min(MAX_COLS, Math.max(apps.size(), 1)));
            gap = Math.max(8f, h * 0.011f);
            cellW = (w - 2f * sidePad - gap * (cols - 1)) / cols;

            iconW = cellW;                            // band runs edge to edge
            iconH = cellW / 3.6f;                     // slim elongated rectangle
            labelSize = h * 0.0245f;
            tileH = iconH + h * 0.016f;
            cellH = tileH + gap * 2.6f;
            gridTop = h * 0.415f;
            bottomPad = h * 0.055f;

            pClock.setTextSize(h * 0.190f);
            Paint.FontMetrics cm = pClock.getFontMetrics();
            clockBaseline = h * 0.050f - cm.ascent;

            pDate.setTextSize(h * 0.0285f);
            Paint.FontMetrics dm = pDate.getFontMetrics();
            dateBaseline = clockBaseline + h * 0.078f - dm.ascent;

            gearR = h * 0.0145f;
            gearX = w - sidePad - gearR * 1.25f;
            gearY = sidePad * 0.85f + gearR * 1.2f;
        }

        private void rebuildShortLabels() {
            pLabel.setTextSize(labelSize);
            float maxW = Math.min(cellW, h * 0.34f);
            for (AppEntry a : apps) {
                a.shortLabel = a.label == null ? "" : ellipsize(a.label, pLabel, maxW);
            }
        }

        private String ellipsize(String s, Paint p, float maxW) {
            if (p.measureText(s) <= maxW) return s;
            int lo = 0, hi = s.length();
            while (lo < hi) {
                int mid = (lo + hi + 1) / 2;
                String t = s.substring(0, mid) + "\u2026";
                if (p.measureText(t) <= maxW) lo = mid; else hi = mid - 1;
            }
            return s.substring(0, lo) + "\u2026";
        }

        // ------------------------------------------------------------ data

        void loadApps() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final List<AppEntry> result = queryApps();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            applyApps(result);
                        }
                    });
                }
            }, "apps").start();
        }

        private List<AppEntry> queryApps() {
            PackageManager pm = getContext().getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            List<ResolveInfo> ri = pm.queryIntentActivities(i, 0);
            if (ri.isEmpty()) {
                i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                ri = pm.queryIntentActivities(i, 0);
            }
            String self = getContext().getPackageName();

            Hashtable<String, String> homes = new Hashtable<>();
            Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo hr : pm.queryIntentActivities(homeIntent, 0)) {
                if (hr.activityInfo != null) homes.put(hr.activityInfo.packageName, "");
            }

            List<AppEntry> out = new ArrayList<>(ri.size());
            for (ResolveInfo r : ri) {
                if (r.activityInfo == null || self.equals(r.activityInfo.packageName)) continue;
                if (homes.containsKey(r.activityInfo.packageName)) continue;
                ComponentName cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
                AppEntry e = new AppEntry();
                e.component = cn;
                CharSequence l = r.loadLabel(pm);
                e.label = l == null ? r.activityInfo.packageName : l.toString().trim();
                String key = cn.flattenToString();
                Bitmap cached = iconCache.get(key);
                if (cached == null) {
                    try {
                        Drawable d = r.loadIcon(pm);
                        cached = rasterize(d);
                        if (cached != null) iconCache.put(key, cached);
                    } catch (Throwable ignored) {
                    }
                }
                e.icon = cached;
                out.add(e);
            }
            final Collator coll = Collator.getInstance(new Locale("ru", "RU"));
            Collections.sort(out, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return coll.compare(a.label.toLowerCase(), b.label.toLowerCase());
                }
            });
            return out;
        }

        private Bitmap rasterize(Drawable d) {
            if (d == null) return null;
            Bitmap b = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            d.setBounds(0, 0, ICON_PX, ICON_PX);
            d.draw(c);
            return b;
        }

        private void applyApps(List<AppEntry> list) {
            boolean same = apps.size() == list.size();
            if (same) {
                for (int k = 0; k < apps.size(); k++) {
                    if (!apps.get(k).component.equals(list.get(k).component)) { same = false; break; }
                }
            }
            if (same) {
                for (int k = 0; k < apps.size(); k++) {
                    apps.get(k).icon = list.get(k).icon;
                    apps.get(k).label = list.get(k).label;
                }
                layoutMetrics();
                rebuildShortLabels();
                invalidate();
                return;
            }

            apps.clear();
            apps.addAll(list);
            int n = apps.size();
            amt = new float[n + 1];
            amtFrom = new float[n + 1];
            if (focus > n) focus = n;
            if (focus < 0) focus = 0;
            if (n > 0) amt[focus] = 1f;

            layoutMetrics();
            rebuildShortLabels();
            clampScroll();
            runEntrance();
        }

        void onShown() {
            updateClock();
            setFocus(focus, false);
            loadApps();
        }

        // ------------------------------------------------------------ clock

        private void updateClock() {
            Date now = new Date();
            String t = timeFmt.format(now);
            String d = dateFmt.format(now);
            if (!t.equals(clockText) || !d.equals(dateText)) {
                clockText = t;
                dateText = d;
                invalidate();
            }
        }

        // ------------------------------------------------------------ geometry

        private int rowOf(int idx) { return idx / cols; }
        private int colOf(int idx) { return idx % cols; }
        private int lastRow() { return apps.isEmpty() ? 0 : (apps.size() - 1) / cols; }

        private float visHeight() { return h - bottomPad - gridTop; }

        private float contentHeight() {
            return (lastRow() + 1) * cellH - gap;
        }

        private float contentTop() {
            float extra = Math.max(0f, visHeight() - contentHeight());
            return gridTop + extra * 0.30f;
        }

        private float maxScroll() {
            return Math.max(0f, contentHeight() - visHeight());
        }

        private void clampScroll() {
            float m = maxScroll();
            if (scroll > m) scroll = m;
            if (scrollTo > m) scrollTo = m;
            if (scrollTo < 0) scrollTo = 0;
        }

        // ------------------------------------------------------------ focus

        private void setFocus(int idx, boolean animate) {
            int max = apps.size();
            if (idx < 0) idx = 0;
            if (idx > max) idx = max;
            if (idx == focus && animate) return;
            focus = idx;

            int n = apps.size();
            if (amt.length != n + 1) {
                amt = new float[n + 1];
                amtFrom = new float[n + 1];
            }
            for (int k = 0; k <= n; k++) amtFrom[k] = amt[k];

            final float[] target = new float[n + 1];
            target[focus] = 1f;

            if (focusAnim != null) focusAnim.cancel();
            focusAnim = ValueAnimator.ofFloat(0f, 1f);
            focusAnim.setDuration(animate ? 200 : 1);
            focusAnim.setInterpolator(new DecelerateInterpolator(1.7f));
            focusAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float p = (Float) a.getAnimatedValue();
                    for (int k = 0; k < amt.length; k++) {
                        amt[k] = amtFrom[k] + (target[k] - amtFrom[k]) * p;
                    }
                    invalidate();
                }
            });
            focusAnim.start();

            ensureVisible();
        }

        private void ensureVisible() {
            if (apps.isEmpty() || focus >= apps.size()) {
                scrollTo(0f);
                return;
            }
            int row = rowOf(focus);
            float cellTop = row * cellH;
            float cellBottom = cellTop + cellH - gap;
            float target = scrollTo;
            if (cellTop < target) target = cellTop;
            if (cellBottom > target + visHeight()) target = cellBottom - visHeight();
            scrollTo(Math.max(0f, Math.min(target, maxScroll())));
        }

        private void scrollTo(float target) {
            if (Math.abs(target - scroll) < 0.5f) {
                scroll = target;
                scrollTo = target;
                return;
            }
            if (scrollAnim != null) scrollAnim.cancel();
            scrollFrom = scroll;
            scrollTo = target;
            scrollAnim = ValueAnimator.ofFloat(0f, 1f);
            scrollAnim.setDuration(200);
            scrollAnim.setInterpolator(new DecelerateInterpolator(1.5f));
            scrollAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float p = (Float) a.getAnimatedValue();
                    scroll = scrollFrom + (scrollTo - scrollFrom) * p;
                    invalidate();
                }
            });
            scrollAnim.start();
        }

        private void runEntrance() {
            if (entranceAnim != null) entranceAnim.cancel();
            entranceP = 0f;
            int n = apps.size();
            entranceDur = 300f;
            entranceStagger = n > 0 ? Math.min(26f, 260f / n) : 0f;
            entranceAnim = ValueAnimator.ofFloat(0f, 1f);
            entranceAnim.setDuration((long) (entranceDur + entranceStagger * n));
            entranceAnim.setInterpolator(new DecelerateInterpolator(1.4f));
            entranceAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    entranceP = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            entranceAnim.start();
        }

        private float entranceOf(int k, int n) {
            float total = entranceDur + entranceStagger * n;
            float t = (entranceP * total - k * entranceStagger) / entranceDur;
            if (t < 0f) t = 0f;
            if (t > 1f) t = 1f;
            return t;
        }

        // ------------------------------------------------------------ draw

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.BLACK);

            if (!clockText.isEmpty()) {
                canvas.drawText(clockText, (w - pClock.measureText(clockText)) / 2f, clockBaseline, pClock);
            }
            if (!dateText.isEmpty()) {
                canvas.drawText(dateText, (w - pDate.measureText(dateText)) / 2f, dateBaseline, pDate);
            }

            drawGear(canvas);

            if (apps.isEmpty()) return;

            int n = apps.size();
            float gTop = contentTop();

            for (int k = 0; k < n; k++) {
                int row = rowOf(k);
                int col = colOf(k);
                float left = sidePad + col * (cellW + gap) + (cellW - iconW) / 2f;
                float top = gTop + row * cellH - scroll;

                if (top + cellH < gTop - 2f || top > gTop + visHeight() + 2f) continue;

                float in = entranceOf(k, n);
                float a = amt[k];
                float rise = (1f - in) * h * 0.02f;
                float t0 = top + rise;

                AppEntry e = apps.get(k);
                float cx = left + iconW / 2f;
                float scale = 1f + 0.025f * a;
                float halfW = iconW * scale / 2f;
                float halfH = iconH * scale / 2f;
                float iy = t0 + iconH / 2f;
                int alpha = (int) (255 * in);

                // black-and-white rectangular tile drawn as a vector frame + glyph
                pFrame.setStrokeWidth(Math.max(2f, h * 0.0022f) * (1f + 0.25f * a));
                pFrame.setAlpha((int) (in * (95 + 130 * a)));
                canvas.drawRect(cx - halfW, iy - halfH, cx + halfW, iy + halfH, pFrame);

                drawGlyph(canvas, e, cx, iy, halfW * 2f, halfH * 2f, alpha);

                // focus: white bar continuing the icon downwards
                float barY = t0 + iconH + h * 0.013f;
                float barH = Math.max(5f, h * 0.005f);
                if (a > 0.01f) {
                    float barW = iconW * scale * (0.3f + 0.7f * a) * in;
                    pLine.setAlpha((int) (255 * a * in));
                    canvas.drawRect(cx - barW / 2f, barY, cx + barW / 2f, barY + barH, pLine);
                    pLine.setAlpha(255);
                }
            }
        }

        private void drawGlyph(Canvas c, AppEntry e, float cx, float cy, float tw, float th, int alpha) {
            pGlyph.setAlpha(alpha);
            String pkg = e.component.getPackageName();

            if (pkg.contains("youtube")) {
                float s = th * 0.30f;
                pTri.reset();
                pTri.moveTo(cx - s * 0.62f, cy - s);
                pTri.lineTo(cx + s * 0.85f, cy);
                pTri.lineTo(cx - s * 0.62f, cy + s);
                pTri.close();
                pLine.setAlpha(alpha);
                c.drawPath(pTri, pLine);
                pLine.setAlpha(255);
                return;
            }

            String text;
            if (pkg.equals("com.vk.tv")) {
                text = "VK";
            } else if (pkg.startsWith("ru.kinopoisk")) {
                text = "К";
            } else if (pkg.startsWith("su.happ")) {
                text = "H";
            } else {
                String l = e.label == null ? "?" : e.label.trim();
                text = l.isEmpty() ? "?" : l.substring(0, 1).toUpperCase();
            }

            pGlyph.setTextSize(th * (text.length() > 1 ? 0.52f : 0.62f));
            pGlyph.setLetterSpacing(text.length() > 1 ? 0.08f : 0f);
            float tw2 = pGlyph.measureText(text);
            Paint.FontMetrics fm = pGlyph.getFontMetrics();
            float baseY = cy - (fm.ascent + fm.descent) / 2f;
            c.drawText(text, cx - tw2 / 2f, baseY, pGlyph);

            pGlyph.setAlpha(255);
        }

        private void coverCrop(Bitmap b) {
            float destAspect = iconW / iconH;
            int bw = b.getWidth();
            int bh = b.getHeight();
            float srcAspect = (float) bw / (float) bh;
            if (srcAspect > destAspect) {
                int nw = (int) (bh * destAspect);
                int x = (bw - nw) / 2;
                srcRect.set(x, 0, x + nw, bh);
            } else {
                int nh = (int) (bw / destAspect);
                int y = (bh - nh) / 2;
                srcRect.set(0, y, bw, y + nh);
            }
        }

        private void drawGear(Canvas canvas) {
            int n = apps.size();
            float a = (amt.length > n) ? amt[n] : 0f;

            pGear.setAlpha((int) (110 + 145 * a));
            float r = gearR * (1f + 0.12f * a);
            float sw = Math.max(4f, h * 0.0032f) * (1f + 0.15f * a);
            pGear.setStrokeWidth(sw);

            canvas.drawCircle(gearX, gearY, r * 0.72f, pGear);
            canvas.drawCircle(gearX, gearY, r * 0.24f, pGear);
            for (int i = 0; i < 8; i++) {
                double ang = Math.PI * 2 * i / 8 + Math.PI / 8;
                float x1 = gearX + (float) Math.cos(ang) * r * 0.74f;
                float y1 = gearY + (float) Math.sin(ang) * r * 0.74f;
                float x2 = gearX + (float) Math.cos(ang) * r * 1.16f;
                float y2 = gearY + (float) Math.sin(ang) * r * 1.16f;
                canvas.drawLine(x1, y1, x2, y2, pGear);
            }
            pGear.setAlpha(255);
        }

        // ------------------------------------------------------------ input

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            int n = apps.size();
            if (n == 0) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    launch(0);
                    return true;
                }
                return super.onKeyDown(keyCode, event);
            }

            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT: {
                    if (focus == n) return true;
                    if (colOf(focus) > 0) setFocus(focus - 1, true);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_RIGHT: {
                    if (focus == n) return true;
                    if (colOf(focus) < cols - 1 && focus + 1 < n) setFocus(focus + 1, true);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_UP: {
                    if (focus == n) return true;
                    if (rowOf(focus) == 0) {
                        gearCol = colOf(focus);
                        setFocus(n, true);
                    } else {
                        int target = focus - cols;
                        if (target >= n) target = lastRow() * cols + colOf(focus);
                        if (target >= 0) setFocus(target, true);
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_DOWN: {
                    if (focus == n) {
                        setFocus(Math.min(gearCol, n - 1), true);
                        return true;
                    }
                    int next = focus + cols;
                    if (next < n) setFocus(next, true);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER: {
                    if (event.getRepeatCount() == 0) launch(focus);
                    return true;
                }
                case KeyEvent.KEYCODE_MENU:
                case KeyEvent.KEYCODE_SETTINGS: {
                    openSystemSettings();
                    return true;
                }
                default:
                    return super.onKeyDown(keyCode, event);
            }
        }

        private void launch(int idx) {
            int n = apps.size();
            if (idx < 0 || idx > n) return;
            if (idx == n) {
                openSystemSettings();
                return;
            }
            Activity act = (Activity) getContext();
            AppEntry e = apps.get(idx);

            Intent i = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                    .setComponent(e.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                act.startActivity(i);
                act.overridePendingTransition(0, 0);
                return;
            } catch (Throwable ignored) {
            }

            i = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(e.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                act.startActivity(i);
                act.overridePendingTransition(0, 0);
            } catch (Throwable ignored) {
            }
        }

        private void openSystemSettings() {
            try {
                Activity act = (Activity) getContext();
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(i);
                act.overridePendingTransition(0, 0);
            } catch (Throwable ignored) {
            }
        }
    }
}
