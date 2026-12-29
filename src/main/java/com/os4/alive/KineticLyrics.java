// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 GeMugi
package com.os4.alive;

import android.content.Context;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.Typeface;

import com.os4.musiccover.aliveapi.AliveHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;
import com.os4.musiccover.aliveapi.AliveMetaphorRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Kinetic: each line is a tight block of heavy capitals, one word in the cover colour and
 * sometimes one word turned on its side. The blocks are the faces of a turning cube: when the
 * next line comes the cube swings to it, with a little motion blur, and the words of the new
 * face punch in as they are sung.
 */
final class KineticLyrics implements AliveMetaphorRenderer {
    private static final int LEAD_MS = 90, TURN_MS = 620, WORD_IN_MS = 220;
    private static final float REST_DEG = 30f;
    private static final float BLOCK_DP = 280f;

    private static final class Word {
        String text;
        int at;
        float x, base, size, len;
        boolean accent, turned;
    }

    private static final class Block {
        Word[] words;
        float w, h;
        int start, exit, next, dir;
    }

    private final Context context;
    private final float density;
    private final AliveHost host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();
    private final RenderNode node = new RenderNode("hyperstanza-kinetic");
    private final Paint mask = new Paint();
    private int maskHeight = -1;
    private List<Block> blocks = new ArrayList<>();
    private String cacheKey = "";

    KineticLyrics(Context context, float density, AliveHost host) {
        this.context = context;
        this.density = density;
        this.host = host;
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    private Typeface face() {
        return StanzaType.get(context, StanzaType.KINETIC, Typeface.create(Typeface.DEFAULT, 900, false));
    }

    private static float capHeight(float size) {
        return .73f * size;
    }

    private void build(List<? extends AliveLyricLine> lines) {
        List<Block> out = new ArrayList<>();
        paint.setTypeface(face());
        paint.setLetterSpacing(-.02f);
        for (int i = 0; i < lines.size(); i++) {
            AliveLyricLine line = lines.get(i);
            Random random = new Random(line.aliveStart() + line.aliveText().hashCode() * 31L + 11);
            Block block = layout(line, BLOCK_DP * density, random);
            if (block == null) continue;
            block.start = line.aliveStart();
            block.exit = StanzaWords.exit(lines, i);
            block.next = i + 1 < lines.size() ? lines.get(i + 1).aliveStart() : Integer.MAX_VALUE;
            block.dir = (out.size() & 1) == 0 ? 1 : -1;
            out.add(block);
        }
        blocks = out;
    }

    private float measure(String text, float size) {
        paint.setTextSize(size);
        return paint.measureText(text);
    }

    /**
     * Rows of one word, or two short ones, each set to the full width; the turned word, when
     * there is one, stands along the right edge at the block's height.
     */
    private Block layout(AliveLyricLine line, float width, Random random) {
        StanzaWords timed = StanzaWords.of(line);
        int n = timed.words.length;
        if (n == 0) return null;
        Word[] words = new Word[n];
        for (int i = 0; i < n; i++) {
            Word w = new Word();
            w.text = timed.words[i].toUpperCase(Locale.getDefault());
            w.at = timed.at[i];
            words[i] = w;
        }
        words[n == 1 ? 0 : random.nextFloat() < .5f ? n - 1 : random.nextInt(n)].accent = true;
        int turned = -1;
        if (n >= 3 && random.nextFloat() < .55f) {
            int pick = 1 + random.nextInt(n - 1);
            int len = words[pick].text.length();
            if (len >= 2 && len <= 8) turned = pick;
        }
        float column = turned >= 0 ? .2f * width : 0f;
        float avail = width - (turned >= 0 ? .6f * .06f * width + column : 0f);
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i < n; ) {
            if (i == turned) {
                i++;
                continue;
            }
            int j = i + 1;
            if (j == turned) j++;
            boolean pair = j < n && words[i].text.length() + words[j].text.length() <= 8
                    && words[i].text.length() <= 5 && words[j].text.length() <= 5;
            rows.add(pair ? new int[]{i, j} : new int[]{i});
            i = pair ? j + 1 : i + 1;
        }
        float y = 0f, lastGap = 0f, cap = .62f * width;
        for (int[] row : rows) {
            StringBuilder text = new StringBuilder();
            for (int k = 0; k < row.length; k++) text.append(k == 0 ? "" : " ").append(words[row[k]].text);
            float size = Math.min(cap, 100f * avail / Math.max(1f, measure(text.toString(), 100f)));
            float x = (avail - measure(text.toString(), size)) * .5f;
            float base = y + capHeight(size);
            for (int index : row) {
                Word w = words[index];
                w.size = size;
                w.x = x;
                w.base = base;
                x += measure(w.text, size) + measure(" ", size);
            }
            y = base + .1f * size;
            lastGap = .1f * size;
        }
        float height = Math.max(y - lastGap, capHeight(40f * density));
        if (turned >= 0) {
            Word w = words[turned];
            w.turned = true;
            w.size = Math.min(100f * height / Math.max(1f, measure(w.text, 100f)), column / .73f);
            w.len = measure(w.text, w.size);
            w.x = width;
            w.base = height - (height - w.len) * .5f;
        }
        Block block = new Block();
        block.words = words;
        block.w = width;
        block.h = height;
        return block;
    }

    private static float ease(float t) {
        t = StanzaWords.clamp01(t);
        return t < .5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    /** The cube's turn: resting a little off square, swinging from the last face to this one. */
    private static float orbit(Block block, Block before, int ms) {
        float rest = -REST_DEG * block.dir;
        if (before == null) return rest;
        float from = -90f * block.dir - REST_DEG * before.dir;
        return from + (rest - from) * ease((ms - (block.start - LEAD_MS)) / (float) TURN_MS);
    }

    @Override
    public void draw(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                     List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                     float alpha, boolean still, int linesVersion) {
        if (width <= 0 || bandBottom <= bandTop + 8f || alpha <= .003f) return;
        String key = host.trackKey() + '|' + linesVersion + '|' + width;
        if (!key.equals(cacheKey)) {
            cacheKey = key;
            build(lines);
        }
        if (blocks.isEmpty()) return;
        int index = -1;
        for (int i = 0; i < blocks.size() && blocks.get(i).start - LEAD_MS <= ms; i++) index = i;
        if (index < 0) return;
        Block block = blocks.get(index);
        float fade = 1f;
        if (!still && block.next - ms > 1200 && ms > block.exit + 500) {
            fade = 1f - Math.min(1f, (ms - block.exit - 500) / 700f);
        }
        fade *= Math.min(1f, alpha);
        if (fade <= .01f) return;
        Block before = index == 0 ? null : blocks.get(index - 1);
        int t = still ? Integer.MAX_VALUE / 2 : ms;
        float turn = still ? -REST_DEG * block.dir : orbit(block, before, t);
        int accent = NeonLyrics.ink(host.coverTint())[0];
        float top = bandTop - 40f * density, bottom = bandBottom + 40f * density;
        float cx = width * .5f, cy = (bandTop + bandBottom) * .5f;
        if (!canvas.isHardwareAccelerated()) {
            int save = canvas.save();
            canvas.clipRect(0f, top, width, bottom);
            scene(canvas, index, turn, t, still, width, bandBottom - bandTop, cx, cy, accent, fade);
            canvas.restoreToCount(save);
            return;
        }
        int w = Math.max(1, width), h = Math.max(1, Math.round(bottom - top));
        node.setPosition(0, 0, w, h);
        RecordingCanvas rec = node.beginRecording(w, h);
        try {
            rec.translate(0f, -top);
            scene(rec, index, turn, t, still, width, bandBottom - bandTop, cx, cy, accent, fade);
        } finally {
            node.endRecording();
        }
        // A little sideways blur while the cube is turning fast.
        float blur = before == null || still ? 0f
                : Math.min(14f * density, Math.abs(turn - orbit(block, before, t - 30)) * .55f * density);
        node.setRenderEffect(blur > .8f ? RenderEffect.createBlurEffect(blur, .01f, Shader.TileMode.DECAL) : null);
        int save = canvas.saveLayer(0f, top, width, bottom, null);
        canvas.translate(0f, top);
        canvas.drawRenderNode(node);
        // Soft top and bottom edges, so a turning face never shows a hard cut.
        if (maskHeight != h) {
            maskHeight = h;
            float edge = 46f * density / h;
            mask.setShader(new LinearGradient(0f, 0f, 0f, h, new int[]{0, 0xFF000000, 0xFF000000, 0},
                    new float[]{0f, Math.min(.45f, edge), Math.max(.55f, 1f - edge), 1f}, Shader.TileMode.CLAMP));
        }
        canvas.drawRect(0f, 0f, w, h, mask);
        canvas.restoreToCount(save);
    }

    private void scene(Canvas canvas, int index, float turn, int ms, boolean still, float areaW,
                       float areaH, float cx, float cy, int accent, float fade) {
        Block block = blocks.get(index);
        Block before = index > 0 && !still ? blocks.get(index - 1) : null;
        float grow = 1f + .04f * StanzaWords.clamp01((ms - block.start)
                / (float) Math.max(1500, block.exit - block.start + 800));
        float scale = grow * Math.min(.74f * areaW / block.w, .66f * areaH / block.h);
        float swing = before == null ? 0f : (float) Math.sin(Math.PI
                * StanzaWords.clamp01((ms - (block.start - LEAD_MS)) / (float) TURN_MS));
        scale *= 1f - .16f * swing;
        float tilt = 9f + 3f * (float) Math.sin(ms / 1400.0) + 9f * swing;
        if (before != null) {
            face(canvas, before, -90f * block.dir - turn, block.w, tilt, scale, ms, accent, fade, false, cx, cy);
        }
        face(canvas, block, -turn, block.w, tilt, scale, ms, accent, fade, true, cx, cy);
    }

    private void face(Canvas canvas, Block block, float angle, float depth, float tilt, float scale,
                      int ms, int accent, float fade, boolean live, float cx, float cy) {
        if (Math.abs(angle) >= 88f) return;
        float light = .42f + .58f * (float) Math.cos(Math.toRadians(angle));
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);
        camera.save();
        camera.setLocation(0f, 0f, -11f);
        camera.rotateX(tilt);
        camera.translate(0f, 0f, depth * .5f);
        camera.rotateY(angle);
        camera.translate(0f, 0f, -depth * .5f);
        camera.getMatrix(matrix);
        camera.restore();
        canvas.concat(matrix);
        canvas.translate(-block.w * .5f, -block.h * .5f);
        paint.setTypeface(face());
        paint.setLetterSpacing(-.02f);
        for (Word w : block.words) {
            int since = ms - w.at;
            if (since < 0) continue;
            float in = live ? Math.min(1f, since / (float) WORD_IN_MS) : 1f;
            float punch = 1f + .5f * (1f - in) * (1f - in) * (1f - in);
            float a = fade * Math.min(1f, in * 2.5f);
            paint.setTextSize(w.size);
            int color = shade(w.accent ? accent : 0xFFF4F4EE, light);
            int wordSave = canvas.save();
            if (w.turned) {
                canvas.translate(w.x, w.base);
                canvas.rotate(-90f);
                canvas.scale(punch, punch, w.len * .5f, -capHeight(w.size) * .5f);
                text(canvas, w.text, 0f, 0f, color, a);
            } else {
                canvas.scale(punch, punch, w.x + paint.measureText(w.text) * .5f,
                        w.base - capHeight(w.size) * .5f);
                text(canvas, w.text, w.x, w.base, color, a);
            }
            canvas.restoreToCount(wordSave);
        }
        canvas.restoreToCount(save);
    }

    private void text(Canvas canvas, String s, float x, float y, int color, float a) {
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * a));
        paint.setShadowLayer(6f * density, 0f, 2f * density, Math.round(94f * a) << 24);
        canvas.drawText(s, x, y, paint);
        paint.clearShadowLayer();
    }

    /** The colour darkened by how far the face is turned from the light. */
    private static int shade(int color, float light) {
        return 0xFF000000 | Math.round((color >> 16 & 0xFF) * light) << 16
                | Math.round((color >> 8 & 0xFF) * light) << 8 | Math.round((color & 0xFF) * light);
    }

    @Override
    public void drawHdr(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                        List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms,
                        float alpha, int linesVersion) {
        // No HDR pass: solid type.
    }
}
