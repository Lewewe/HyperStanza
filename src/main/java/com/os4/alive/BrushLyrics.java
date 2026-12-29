// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 GeMugi
package com.os4.alive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.os4.musiccover.aliveapi.AliveHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;
import com.os4.musiccover.aliveapi.AliveMetaphorRenderer;

import java.util.List;
import java.util.Locale;

/**
 * Brush: each line painted in capitals with a graffiti brush, the letters boiling like a
 * hand-drawn lyric video. A line lands with a soft glow and a slight zoom, slowly pushes in
 * while it is sung, then drops and fades. A thin copy in the cover colour sits behind it.
 */
final class BrushLyrics implements AliveMetaphorRenderer {
    private static final float SIZE_DP = 38f, MARGIN_DP = 28f;
    private static final int BOIL_MS = 100, ROW_DELAY_MS = 70;

    private final Context context;
    private final float density;
    private final AliveHost host;
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private String cacheKey = "";
    private StaticLayout layout;
    private LinearGradient fill;

    BrushLyrics(Context context, float density, AliveHost host) {
        this.context = context;
        this.density = density;
        this.host = host;
    }

    private Typeface face() {
        return StanzaType.get(context, StanzaType.BRUSH,
                Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC));
    }

    @Override
    public void draw(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                     List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                     float alpha, boolean still, int linesVersion) {
        if (width <= 0 || bandBottom <= bandTop + 8f || alpha <= .003f) return;
        if (dotsFor >= 0 && dotsFor < lines.size()) return;
        if (focus < 0 || focus >= lines.size()) return;
        AliveLyricLine line = lines.get(focus);
        int start = line.aliveStart();
        int exit = StanzaWords.exit(lines, focus);
        if (!still && ms >= exit + StanzaWords.OUT_MS) return;
        int textWidth = Math.round(width - 2f * MARGIN_DP * density);
        if (textWidth <= 0) return;
        float bandH = bandBottom - bandTop;
        String key = host.trackKey() + '|' + linesVersion + '|' + focus + '|' + width + '|' + (int) bandH;
        if (!key.equals(cacheKey)) {
            cacheKey = key;
            layout = lay(line.aliveText().toUpperCase(Locale.getDefault()), textWidth, bandH);
            fill = new LinearGradient(0f, 0f, 0f, layout.getHeight(), 0xFFFFFFFF, 0xFFEDEDED,
                    Shader.TileMode.CLAMP);
        }
        StaticLayout lay = layout;
        float centreY = (bandTop + bandBottom) * .5f;
        float out = still || ms < exit ? 0f : Math.min(1f, (ms - exit) / (float) StanzaWords.OUT_MS);
        long step = still ? 0 : ms / BOIL_MS;
        float push = still ? 1f : 1f + .05f * StanzaWords.clamp01((ms - start)
                / (float) Math.max(1500, exit + StanzaWords.OUT_MS - start));
        int save = canvas.save();
        canvas.scale(push, push, width * .5f, centreY);
        canvas.translate((width - textWidth) * .5f + (StanzaWords.hash(step, 1) - .5f) * .8f * density,
                centreY - lay.getHeight() * .5f + out * out * 18f * density
                        + (StanzaWords.hash(step, 2) - .5f) * .6f * density);
        int tint = host.coverTint();
        if ((tint >>> 24) == 0) tint = 0xFF2E8BFF;
        for (int row = 0; row < lay.getLineCount(); row++) {
            float in = still ? 1f : StanzaWords.clamp01((ms - start - row * ROW_DELAY_MS)
                    / (float) StanzaWords.IN_MS);
            if (in <= 0f) continue;
            float eased = 1f - (1f - in) * (1f - in) * (1f - in);
            float rest = 1f - eased;
            int a = Math.round(eased * 255f * (1f - out) * Math.min(1f, alpha));
            if (a <= 0) continue;
            int rowSave = canvas.save();
            if (in < 1f) {
                float s = 1f + .06f * rest;
                float mid = (lay.getLineTop(row) + lay.getLineBottom(row)) * .5f;
                canvas.scale(s, s, textWidth * .5f, mid);
            }
            // The coloured copy, a little up and left, without the glow.
            paint.setShader(null);
            paint.clearShadowLayer();
            paint.setColor(tint);
            paint.setAlpha(Math.round(a * .4f));
            boil(canvas, lay, row, step, -1.3f * density, 1f * density);
            // The white brush: a glow while it lands, then a soft drop shadow.
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(a);
            paint.setShader(fill);
            if (rest > .15f) {
                paint.setShadowLayer((5f + 9f * rest) * density, 0f, 0f,
                        Math.round(140f * rest) << 24 | 0xFFFFFF);
            } else {
                paint.setShadowLayer(5f * density, 0f, 1.5f * density, 0x73000000);
            }
            boil(canvas, lay, row, step, 0f, 0f);
            paint.setShader(null);
            paint.clearShadowLayer();
            canvas.restoreToCount(rowSave);
        }
        canvas.restoreToCount(save);
    }

    /** Capitals at 38 dp, narrowed to fit; long lines wrap, and the block never outgrows the band. */
    private StaticLayout lay(String text, int textWidth, float bandH) {
        paint.setTypeface(face());
        float size = SIZE_DP * density;
        paint.setTextSize(size);
        float measured = paint.measureText(text);
        if (measured > textWidth) size = Math.max(size * .7f, size * textWidth / measured);
        StaticLayout lay = build(text, textWidth, size);
        if (lay.getHeight() > bandH * .9f) {
            lay = build(text, textWidth, Math.max(size * .5f, size * bandH * .9f / lay.getHeight()));
        }
        return lay;
    }

    private StaticLayout build(String text, int textWidth, float size) {
        paint.setTextSize(size);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, .92f)
                .setIncludePad(false)
                .build();
    }

    /** Letter by letter, each nudged and tilted a little differently every 100 ms. */
    private void boil(Canvas canvas, StaticLayout lay, int row, long step, float dx, float dy) {
        CharSequence text = lay.getText();
        int from = lay.getLineStart(row), to = lay.getLineEnd(row);
        float baseline = lay.getLineBaseline(row) + dy;
        float size = paint.getTextSize();
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            int n = Character.isHighSurrogate(c) && i + 1 < to ? 2 : 1;
            if (c != ' ' && c != '\n') {
                float x = lay.getPrimaryHorizontal(i) + dx;
                int key = row * 1000 + i;
                float jx = (StanzaWords.hash(step, key) - .5f) * .9f * density;
                float jy = (StanzaWords.hash(step, key + 500) - .5f) * .9f * density;
                float tilt = (StanzaWords.hash(step, key + 777) - .5f) * 3f;
                int save = canvas.save();
                canvas.rotate(tilt, x + size * .3f, baseline - size * .35f);
                canvas.drawText(text, i, i + n, x + jx, baseline + jy, paint);
                canvas.restoreToCount(save);
            }
            i += n - 1;
        }
    }

    @Override
    public void drawHdr(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                        List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                        float alpha, int linesVersion) {
        // No HDR pass: white paint on the normal one.
    }
}
