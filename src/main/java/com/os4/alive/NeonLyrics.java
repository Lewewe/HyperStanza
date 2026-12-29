// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 GeMugi
package com.os4.alive;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

import com.os4.musiccover.aliveapi.AliveHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;
import com.os4.musiccover.aliveapi.AliveMetaphorRenderer;

import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Neon: each line becomes a sign of glass tubes in the cover's colour, one or two words a row and
 * every row in a different face (tube scripts and thin line faces). Words switch on as they are
 * sung, the sign glows, and it sits behind a slight fisheye lens while it drifts up, so it reads
 * like a neon sign filmed close. The line before fades out under the new one.
 */
final class NeonLyrics implements AliveMetaphorRenderer {
    private static final int WORD_IN_MS = 260, OUT_MS = 520;
    private static final int MESH_W = 18, MESH_H = 14, BLOOM_PAD = 9;
    /** Per face: 0 as written, 1 capitals, 2 lower case. */
    private static final int[] CASE = {0, 1, 2, 2, 1, 1, 1, 1};
    private static final float[] SCALE = {1f, .9f, 1.25f, 1.15f, .85f, 1f, .85f, .9f};
    private static final int[] DEFAULT_COLORS = {0xFFFF3D8B, 0xFFFF7AB4, 0xFFFFF0F6};

    private final Context context;
    private final float density;
    private final AliveHost host;
    private final Typeface[] faces = new Typeface[StanzaType.NEON.length];
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Sign current, previous;
    private String cacheKey = "";
    private int tintKey;
    private int[] colors = DEFAULT_COLORS;

    NeonLyrics(Context context, float density, AliveHost host) {
        this.context = context;
        this.density = density;
        this.host = host;
    }

    private Typeface face(int i) {
        if (faces[i] == null) {
            faces[i] = StanzaType.get(context, StanzaType.NEON[i], Typeface.create(
                    i < StanzaType.NEON_TUBES ? "serif" : "sans-serif-condensed", Typeface.BOLD));
        }
        return faces[i];
    }

    private int[] colors() {
        int tint = host.coverTint();
        if (tint == tintKey) return colors;
        tintKey = tint;
        colors = ink(tint);
        return colors;
    }

    /** Glow, tube and core: the cover's hue at three saturations; pink when the cover has none. */
    static int[] ink(int tint) {
        float[] hsv = new float[3];
        Color.colorToHSV(tint, hsv);
        return (tint >>> 24) == 0 || hsv[1] < .18f || hsv[2] < .22f ? DEFAULT_COLORS : new int[]{
                Color.HSVToColor(new float[]{hsv[0], .85f, 1f}),
                Color.HSVToColor(new float[]{hsv[0], .55f, 1f}),
                Color.HSVToColor(new float[]{hsv[0], .12f, 1f})};
    }

    @Override
    public void draw(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                     List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                     float alpha, boolean still, int linesVersion) {
        if (width <= 0 || bandBottom <= bandTop + 8f || alpha <= .003f) return;
        boolean interlude = dotsFor >= 0 && dotsFor < lines.size();
        int index = interlude ? -1 : focus;
        if (index >= lines.size()) return;
        float bandH = bandBottom - bandTop;
        float textWidth = width - 56f * density;
        if (textWidth <= 0f) return;
        String key = host.trackKey() + '|' + linesVersion + '|' + width + '|' + (int) bandH;
        if (!key.equals(cacheKey)) {
            cacheKey = key;
            recycle(current);
            recycle(previous);
            current = previous = null;
        }
        if (index >= 0 && (current == null || current.index != index)) {
            if (current != null && current.index == index - 1) {
                recycle(previous);
                previous = current;
            } else {
                recycle(previous);
                recycle(current);
                previous = index > 0 ? sign(lines, index - 1, textWidth, bandH) : null;
            }
            current = sign(lines, index, textWidth, bandH);
        }
        int[] ink = colors();
        float cx = width * .5f, cy = (bandTop + bandBottom) * .5f;
        float a = Math.min(1f, alpha);
        // In an interlude the last sign simply runs out its own fade.
        if (previous != null && !still) previous.frame(canvas, ms, cx, cy, a, false, ink);
        if (current != null) current.frame(canvas, ms, cx, cy, a, still, ink);
    }

    private Sign sign(List<? extends AliveLyricLine> lines, int index, float textWidth, float bandH) {
        AliveLyricLine line = lines.get(index);
        if (line.aliveText().trim().isEmpty()) return null;
        AliveLyricLine next = index + 1 < lines.size() ? lines.get(index + 1) : null;
        return new Sign(line, index, next == null ? Long.MAX_VALUE : next.aliveStart(), textWidth, bandH);
    }

    private static void recycle(Sign sign) {
        if (sign == null) return;
        if (sign.bmp != null) sign.bmp.recycle();
        if (sign.glow != null) sign.glow.recycle();
        sign.bmp = sign.glow = null;
    }

    /** One line laid out as a neon sign. */
    private final class Sign {
        final int index, start, exit;
        final StanzaWords words;
        final String[] shown;
        final int[] row, rowFace;
        final float[] rowSize, rowY, wordX;
        final float pad;
        final float[] mesh = new float[(MESH_W + 1) * (MESH_H + 1) * 2];
        final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        float boxW, boxH, firstW;
        Bitmap bmp, glow;
        int drawnKey = -1, colorKey;

        Sign(AliveLyricLine line, int index, long next, float textWidth, float bandH) {
            this.index = index;
            this.start = line.aliveStart();
            int end = Math.max(line.aliveEnd(), start + 1500);
            this.exit = (int) Math.max(start + WORD_IN_MS, Math.min(end + 900L, next - 160));
            this.words = StanzaWords.of(line);
            int n = words.words.length;
            shown = new String[n];
            row = new int[n];
            // At most two words and about eleven letters a row.
            int rows = 0, letters = 0, inRow = 0;
            for (int i = 0; i < n; i++) {
                int len = words.words[i].length();
                if (inRow > 0 && (letters + 1 + len > 11 || inRow >= 2)) {
                    rows++;
                    letters = 0;
                    inRow = 0;
                }
                row[i] = rows;
                letters += (inRow > 0 ? 1 : 0) + len;
                inRow++;
            }
            rows++;
            // Tube faces on even rows, line faces on odd ones, never the same twice in a row.
            Random random = new Random(line.aliveText().hashCode() * 131L + start);
            rowFace = new int[rows];
            int last = -1;
            for (int r = 0; r < rows; r++) {
                int f;
                do {
                    f = r % 2 == 0 ? random.nextInt(StanzaType.NEON_TUBES)
                            : StanzaType.NEON_TUBES + random.nextInt(StanzaType.NEON.length - StanzaType.NEON_TUBES);
                } while (rows > 1 && f == last);
                rowFace[r] = last = f;
            }
            rowSize = new float[rows];
            rowY = new float[rows];
            wordX = new float[n];
            pad = 30f * density;
            layout(textWidth * .9f, rows);
            if (boxH * 1.25f > bandH) layout(textWidth * .9f * Math.max(.55f, bandH / (boxH * 1.25f)), rows);
        }

        void layout(float width, int rows) {
            boxW = width;
            float y = pad;
            int n = words.words.length;
            for (int r = 0; r < rows; r++) {
                int f = rowFace[r];
                paint.setTypeface(face(f));
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    if (row[i] != r) continue;
                    String w = words.words[i];
                    shown[i] = CASE[f] == 1 ? w.toUpperCase(Locale.getDefault())
                            : CASE[f] == 2 ? w.toLowerCase(Locale.getDefault()) : w;
                    text.append(text.length() > 0 ? " " : "").append(shown[i]);
                }
                paint.setTextSize(100f);
                float fitted = boxW * 100f / Math.max(1f, paint.measureText(text.toString()));
                float size = Math.max(16f * density, Math.min(66f * density * SCALE[f] * width
                        / (firstW > 0f ? firstW : width), fitted));
                rowSize[r] = size;
                paint.setTextSize(size);
                float x = (boxW - paint.measureText(text.toString())) * .5f + pad;
                for (int i = 0; i < n; i++) {
                    if (row[i] != r) continue;
                    wordX[i] = x;
                    x += paint.measureText(shown[i] + " ");
                }
                Paint.FontMetrics fm = paint.getFontMetrics();
                rowY[r] = y - fm.ascent * .9f;
                y += (fm.descent - fm.ascent) * .84f;
            }
            boxH = pad + y;
            if (firstW <= 0f) firstW = width;
        }

        /** The sign with the words lit by ms, then its bloom. */
        void render(int ms, boolean still, int[] ink) {
            int w = Math.max(1, Math.round(boxW + pad * 2f)), h = Math.max(1, Math.round(boxH));
            if (bmp == null || bmp.getWidth() != w || bmp.getHeight() != h) {
                if (bmp != null) bmp.recycle();
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            bmp.eraseColor(0);
            Canvas c = new Canvas(bmp);
            for (int i = 0; i < words.words.length; i++) {
                if (!still && ms < words.at[i]) continue;
                float in = still ? 1f : Math.min(1f, (ms - words.at[i]) / (float) WORD_IN_MS);
                float e = 1f - (1f - in) * (1f - in);
                int r = row[i], f = rowFace[r];
                paint.setTypeface(face(f));
                paint.setTextSize(rowSize[r]);
                String s = shown[i];
                float sw = paint.measureText(s);
                int save = c.save();
                float grow = 1f + .1f * (1f - e);
                c.scale(grow, grow, wordX[i] + sw * .5f, rowY[r] - rowSize[r] * .35f);
                int a = Math.round(e * 255f);
                if (f < StanzaType.NEON_TUBES) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(ink[1]);
                    paint.setAlpha(a);
                    paint.setShadowLayer(26f * density, 0f, 0f, ink[0] & 0xFFFFFF | 0xF0000000);
                    c.drawText(s, wordX[i], rowY[r], paint);
                    paint.setShadowLayer(7f * density, 0f, 0f, ink[1]);
                    c.drawText(s, wordX[i], rowY[r], paint);
                    paint.clearShadowLayer();
                    paint.setColor(ink[2]);
                    paint.setAlpha(a);
                    c.drawText(s, wordX[i], rowY[r], paint);
                } else {
                    // The hairline face is already a tube; the others are traced as one.
                    paint.setStyle(f == 6 ? Paint.Style.FILL : Paint.Style.STROKE);
                    paint.setStrokeWidth(1.6f * density);
                    paint.setColor(0xFFF4F4F4);
                    paint.setAlpha(a);
                    paint.setShadowLayer(6f * density, 0f, 0f, 0x99FFFFFF);
                    c.drawText(s, wordX[i], rowY[r], paint);
                    paint.clearShadowLayer();
                }
                c.restoreToCount(save);
            }
            paint.setStyle(Paint.Style.FILL);
            bloom();
        }

        /** A 1/12 copy, box-blurred twice: the light the tubes throw around them. */
        void bloom() {
            int w = Math.max(1, bmp.getWidth() / 12) + 2 * BLOOM_PAD;
            int h = Math.max(1, bmp.getHeight() / 12) + 2 * BLOOM_PAD;
            if (glow == null || glow.getWidth() != w || glow.getHeight() != h) {
                if (glow != null) glow.recycle();
                glow = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            glow.eraseColor(0);
            new Canvas(glow).drawBitmap(bmp, null,
                    new RectF(BLOOM_PAD, BLOOM_PAD, w - BLOOM_PAD, h - BLOOM_PAD),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            boxBlur(glow, 3);
            boxBlur(glow, 3);
        }

        void frame(Canvas canvas, int ms, float cx, float cy, float alpha, boolean still, int[] ink) {
            int lit = 0;
            boolean entering = false;
            for (int t : words.at) {
                if (still || ms >= t) {
                    lit++;
                    if (!still && ms - t < WORD_IN_MS) entering = true;
                }
            }
            if (lit == 0) return;
            float out = still || ms < exit ? 0f : Math.min(1f, (ms - exit) / (float) OUT_MS);
            if (out >= 1f) return;
            float a = alpha * (1f - out) * (1f - out);
            int key = entering ? -2 : lit;
            if (bmp == null || key != drawnKey || entering || ink[0] != colorKey) {
                render(ms, still, ink);
                drawnKey = key;
                colorKey = ink[0];
            }
            // It drifts up slowly through the lens while it is shown, then sinks a little as it goes.
            int dur = Math.max(1500, exit + OUT_MS - start);
            float roll = still ? 0f : Math.min(50f * density, 9f * density * dur / 1000f)
                    * (StanzaWords.clamp01((ms - start) / (float) dur) - .5f) + out * out * 14f * density;
            float hw = bmp.getWidth() * .5f, hh = bmp.getHeight() * .5f;
            float radius = Math.max(hw, hh) * 1.05f;
            int k = 0;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int r = 0; r <= MESH_H; r++) {
                float y = (r / (float) MESH_H * 2f - 1f) * hh + roll;
                for (int col = 0; col <= MESH_W; col++) {
                    float x = (col / (float) MESH_W * 2f - 1f) * hw;
                    float lens = 1.22f / ((x * x + y * y) / (radius * radius) * .62f + 1f);
                    float px = x * lens + cx, py = y * lens + cy;
                    mesh[k++] = px;
                    mesh[k++] = py;
                    minX = Math.min(minX, px);
                    maxX = Math.max(maxX, px);
                    minY = Math.min(minY, py);
                    maxY = Math.max(maxY, py);
                }
            }
            if (glow != null) {
                float mx = (minX + maxX) * .5f, my = (minY + maxY) * .5f;
                float ex = (maxX - minX) * .5f + (maxX - minX) / (glow.getWidth() - 2f * BLOOM_PAD) * BLOOM_PAD;
                float ey = (maxY - minY) * .5f + (maxY - minY) / (glow.getHeight() - 2f * BLOOM_PAD) * BLOOM_PAD;
                glowPaint.setColorFilter(new PorterDuffColorFilter(ink[0], PorterDuff.Mode.SRC_IN));
                glowPaint.setAlpha(Math.round(185f * a));
                canvas.drawBitmap(glow, null, new RectF(mx - 1.5f * ex, my - 1.65f * ey,
                        mx + 1.5f * ex, my + 1.65f * ey), glowPaint);
                glowPaint.setAlpha(Math.round(235f * a));
                canvas.drawBitmap(glow, null, new RectF(mx - ex, my - ey, mx + ex, my + ey), glowPaint);
            }
            bitmapPaint.setAlpha(Math.round(255f * a));
            canvas.drawBitmapMesh(bmp, MESH_W, MESH_H, mesh, 0, null, 0, bitmapPaint);
        }
    }

    /** Separable box blur of the given radius, in place. */
    static void boxBlur(Bitmap bitmap, int radius) {
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] src = new int[w * h], dst = new int[w * h];
        bitmap.getPixels(src, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            boolean across = pass == 0;
            int len = across ? w : h, lanes = across ? h : w;
            for (int lane = 0; lane < lanes; lane++) {
                for (int i = 0; i < len; i++) {
                    int sa = 0, sr = 0, sg = 0, sb = 0, count = 0;
                    for (int d = -radius; d <= radius; d++) {
                        int j = Math.max(0, Math.min(len - 1, i + d));
                        int p = across ? src[lane * w + j] : src[j * w + lane];
                        sa += p >>> 24;
                        sr += p >> 16 & 0xFF;
                        sg += p >> 8 & 0xFF;
                        sb += p & 0xFF;
                        count++;
                    }
                    int out = sa / count << 24 | sr / count << 16 | sg / count << 8 | sb / count;
                    if (across) dst[lane * w + i] = out;
                    else dst[i * w + lane] = out;
                }
            }
            int[] swap = src;
            src = dst;
            dst = swap;
        }
        bitmap.setPixels(src, 0, w, 0, 0, w, h);
    }

    @Override
    public void drawHdr(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                        List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                        float alpha, int linesVersion) {
        // No HDR pass: the glow is part of the normal one.
    }
}
