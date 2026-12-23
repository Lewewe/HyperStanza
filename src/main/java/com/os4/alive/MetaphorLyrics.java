// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
// Metaphor lyric style: an Android Canvas adaptation of Folia's "Metaphor" visualizer
// (https://github.com/chthollyphile/folia-major, AGPL-3.0-or-later).
package com.os4.alive;

import android.content.Context;

import com.os4.musiccover.aliveapi.AliveHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;
import com.os4.musiccover.aliveapi.AliveMetaphorRenderer;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * The Metaphor lyric style: lyrics laid out in world units and shot through hard-cut camera angles.
 *
 * <p>Each glyph fades from a soft unsung tone to solid ink on its onset, and the whole line is
 * drawn straight to the canvas through a camera that cuts on sung words. Held notes are drawn a
 * second time by {@link #drawHdr} in extended-range colour for the HDR overlay window.
 */
public final class MetaphorLyrics implements AliveMetaphorRenderer {
    // ---- glyph metrics
    private static final int GLYPH_EM = 64;
    private static final int ADVANCE_CACHE_LIMIT = 1200;
    // ---- rough ink glyph masks
    private static final int INK_EM = 64;
    private static final int INK_PAD = 20;
    private static final int INK_CELL = INK_EM + INK_PAD * 2;
    private static final int INK_CACHE_LIMIT = 180;

    // ---- camera / program
    private static final float FOV_TAN = 0.26794919f; // tan(15 degrees)
    private static final float WIDE_MARGIN = 1.1f;
    private static final float CLOSE_MARGIN = 1.3f;
    private static final float MACRO_MARGIN = 0.8f;
    private static final float MACRO_FOLLOW_ROLL = 0.12f;
    private static final float PUSHIN_BEAT = 0.16f;
    private static final int PULLBACK_STEPS = 3, PUSHIN_STEPS = 3;
    private static final float MIN_SHOT = 0.6f;
    private static final float LINE_HEIGHT = 1.14f;
    /** How far the sung word may drift from the horizontal centre of the screen. */
    private static final float MAX_FOCUS_DRIFT = 0.08f;
    /** Backing vocals: a smaller serif-italic note in its own lane above the media card. */
    private static final float NOTE_SCALE = 0.54f;
    private static final float BACKING_TEXT_DP = 14f;
    private static final int BACKING_FADE_MS = 450;

    private static final int KIND_WIDE = 0, KIND_CLOSE = 1, KIND_FOLLOW = 2, KIND_MACRO = 3,
            KIND_DUTCH = 4, KIND_VOID = 5, KIND_PULLBACK = 6, KIND_PUSHIN = 7;

    private static final int TRANS_CUT = 0, TRANS_FLOOD = 1, TRANS_SMASH = 2;

    private static final int[] FIRST_KINDS = {KIND_WIDE, KIND_CLOSE, KIND_FOLLOW, KIND_MACRO, KIND_DUTCH, KIND_VOID};
    private static final float[] FIRST_WEIGHTS = {2.2f, 2f, 2.4f, 1.4f, 1.2f, 0.6f};
    private static final int[] MIDDLE_KINDS = {KIND_CLOSE, KIND_FOLLOW, KIND_MACRO, KIND_DUTCH, KIND_WIDE, KIND_VOID};
    private static final float[] MIDDLE_WEIGHTS = {2.2f, 3.2f, 2.5f, 1.2f, 0.8f, 0.5f};
    private static final int[] LAST_KINDS = {KIND_CLOSE, KIND_FOLLOW, KIND_MACRO, KIND_DUTCH, KIND_WIDE, KIND_VOID, KIND_PULLBACK};
    private static final float[] LAST_WEIGHTS = {2f, 2.2f, 2f, 1.2f, 0.8f, 0.5f, 4f};
    private static final int[] INTERLUDE_KINDS = {KIND_VOID, KIND_MACRO, KIND_PULLBACK, KIND_WIDE, KIND_DUTCH};
    private static final float[] INTERLUDE_WEIGHTS = {3f, 2f, 1.5f, 1.5f, 1f};
    /** Line-timed lyrics have no word onsets to cut on: one centred shot per line. */
    private static final int[] LINE_KINDS = {KIND_WIDE, KIND_CLOSE, KIND_PULLBACK};
    private static final float[] LINE_WEIGHTS = {2.5f, 2f, 2.5f};
    private static final int LINE_ROW_STAGGER_MS = 150;

    private static final float[] SCREEN_ANGLES = {0.26f, 0.52f, 0.79f, 1.31f};

    private final float density;
    private final AliveHost host;
    private final Typeface face, denseFace, heavyFace, serifFace;

    private final HashMap<String, Float> advanceCache = new HashMap<>();
    private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint hdrPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint.FontMetrics fontMetrics = new Paint.FontMetrics();
    private final float[] hdrHsv = new float[3], hdrHsv2 = new float[3];

    // ---- ink masks
    private static final class InkMask {
        Bitmap tight, wide;
    }

    private final HashMap<String, InkMask> inkMasks = new HashMap<>();
    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF maskRect = new RectF();
    private ColorFilter inkFilter, accentFilter;
    private int inkFilterRgb = -1, accentFilterRgb = -1;

    // ---- GPU text layer
    private static final String TAG = "[MCMeta] ";
    private RenderNode textNode;
    private RuntimeShader textFx;
    private RenderEffect textEffect;
    private boolean shaderTried, shaderOk;
    private int nodeW, nodeH;

    // Same highlight tuning as the standard lyrics.
    private static final int METAPHOR_HDR_WORD_MIN_MS = 320;
    private static final int METAPHOR_GLOW_MIN_MS = 1000;
    private static final int METAPHOR_HDR_SHORT_TAIL_MS = 340;
    private static final int METAPHOR_GLOW_TAIL_MS = 380;
    private static final float METAPHOR_HDR_GAIN = 2.2f;
    private static final float METAPHOR_HDR_SHORT_GAIN = 1.8f;
    private static final android.graphics.ColorSpace EXTENDED =
            android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.EXTENDED_SRGB);

    // ---- cue cache
    private int cacheVersion = Integer.MIN_VALUE;
    private String cacheTrack = "";
    /** Frozen while paused: the session position jitters by a few ms between draws. */
    private int clockMs;
    private final HashMap<Integer, Cue> cues = new HashMap<>();
    private final HashMap<Integer, Backing> backings = new HashMap<>();

    // ---- palette
    private String paletteKey = "";
    private final float[] ink = {0.96f, 0.95f, 0.91f};
    private final float[] accent = {0.92f, 0.32f, 0.22f};
    private final float[] tone = {0.62f, 0.58f, 0.66f};
    private final float[] hsvTmp = new float[3];

    // ---- data
    private static final class Token {
        int start, end;
        float width;
        boolean space;
    }

    private static final class MGlyph {
        String ch;
        float x, y, size, rot, seed;
        int t0, t1, token, word;
        /** Backing vocal (serif italic, accent ink) rather than the main line. */
        boolean note;
    }

    private static final class MWord {
        float x0, y0, x1, y1;
        int t0, t1;
        boolean any;
    }

    private static final class Shot {
        float start, end;
        int kind;
        float roll, offsetX, offsetY, seed, screenAngle;
        boolean invert;
    }

    private static final class Cue {
        AliveLyricLine line;
        float start, singEnd, end, seed;
        float x0 = -4.5f, y0 = -2.6f, x1 = 4.5f, y1 = 2.6f;
        MGlyph[] glyphs = new MGlyph[0];
        MWord[] words = new MWord[0];
        Shot[] shots = new Shot[0];
        int transition = TRANS_CUT;
        boolean lineTimed;
        boolean interlude;
    }

    private static final class Pose {
        float pxPerEm, x, y, rollDeg, shiftX, shiftY;
    }

    /** A backing vocal laid out on its own, drawn as a lane above the media card. */
    private static final class Backing {
        MGlyph[] glyphs = new MGlyph[0];
        float x0, y0, x1, y1;
        int start, end;
    }

    private static final class Rng {
        private final Random r;
        Rng(long seed) { r = new Random(seed); }
        float next() { return r.nextFloat(); }
        float span(float a, float b) { return a + r.nextFloat() * (b - a); }
        int range(int n) { return r.nextInt(Math.max(1, n)); }
        boolean chance(float p) { return r.nextFloat() < p; }
        int pick(int[] kinds, float[] weights, int avoid) {
            float total = 0f;
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] != avoid) total += weights[i];
            }
            if (total <= 0f) return kinds[0];
            float roll = r.nextFloat() * total;
            int last = kinds[0];
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] == avoid) continue;
                last = kinds[i];
                roll -= weights[i];
                if (roll <= 0f) return kinds[i];
            }
            return last;
        }
    }

    private final class Builder {
        final String text;
        final int[] ct0, ct1;
        final float[] adv;
        final Token[] tokens;
        final List<MGlyph> glyphs = new ArrayList<>();
        final MWord[] wordByToken;
        final boolean[] wordAny;
        final Rng rng;
        final boolean noteFont;

        Builder(String text, int[] ct0, int[] ct1, float[] adv, Token[] tokens, Rng rng,
                boolean noteFont) {
            this.text = text;
            this.ct0 = ct0;
            this.ct1 = ct1;
            this.adv = adv;
            this.tokens = tokens;
            this.wordByToken = new MWord[tokens.length];
            this.wordAny = new boolean[tokens.length];
            this.rng = rng;
            this.noteFont = noteFont;
        }

        float placeToken(int ti, float xLeft, float yCenter, float size, float rot,
                         float jx, float jy) {
            return MetaphorLyrics.this.placeToken(this, ti, xLeft, yCenter, size, rot, jx, jy);
        }

        float placeTokenAt(int ti, float xLeft, float yCenter, float size, float rot) {
            return placeToken(ti, xLeft, yCenter, size, rot, 0f, 0f);
        }

        void placeCharAt(int ti, int c, float x, float y, float size, float rot, float seed) {
            placeCharAtSize(this, ti, c, x, y, size, rot, seed);
        }
    }

    public MetaphorLyrics(Context ctx, float density, AliveHost host) {
        this.density = density;
        this.host = host;
        Typeface f;
        try {
            f = new Typeface.Builder("/product/fonts/MiSansVF.ttf")
                    .setFontVariationSettings("'wght' 400").build();
            if (f == null) f = Typeface.create("sans-serif", Typeface.NORMAL);
        } catch (Throwable t) {
            f = Typeface.create("sans-serif", Typeface.NORMAL);
        }
        face = f;
        Typeface d;
        try {
            Typeface built = new Typeface.Builder("/product/fonts/MiSansVF.ttf")
                    .setFontVariationSettings("'wght' 450").build();
            d = built != null ? built : face;
        } catch (Throwable t) {
            d = face;
        }
        denseFace = d;
        serifFace = Typeface.create("serif", Typeface.ITALIC);
        Typeface h;
        try {
            Typeface built = new Typeface.Builder("/product/fonts/MiSansVF.ttf")
                    .setFontVariationSettings("'wght' 600").build();
            h = built != null ? built : face;
        } catch (Throwable t) {
            h = face;
        }
        heavyFace = h;

        measurePaint.setTypeface(face);
        measurePaint.setTextSize(GLYPH_EM);
        textPaint.setTextAlign(Paint.Align.CENTER);
        hdrPaint.setTextAlign(Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ public draw

    @Override
    public void draw(Canvas canvas, int width, int height, float bandTop, float bandBottom,
              List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms, float alpha,
              boolean still, int linesVersion) {
        if (width <= 0 || height <= 8 || bandBottom <= bandTop + 8f || alpha <= 0.003f) return;
        if (lines.isEmpty() || focus < 0 || focus >= lines.size()) return;
        updatePalette();
        if (linesVersion != cacheVersion || !host.trackKey().equals(cacheTrack)) {
            cues.clear();
            backings.clear();
            cacheVersion = linesVersion;
            cacheTrack = host.trackKey();
        }

        boolean interlude = dotsFor >= 0 && dotsFor < lines.size();
        Cue cue = interlude ? interludeCue(lines, dotsFor) : lineCue(lines, focus);
        if (host.isPlaying()) clockMs = ms;
        else if (clockMs == 0 || Math.abs(ms - clockMs) > 400) clockMs = ms;
        ms = clockMs;
        float t = ms / 1000f;
        float bandH = Math.max(1f, bandBottom - bandTop);
        Shot shot = shotAt(cue, t);
        Pose pose = resolvePose(cue, shot, t, width, height, bandTop, bandBottom);
        keepSungVisible(cue, pose, width, height, bandTop, bandBottom, clockMs);
        if (interlude) {
            drawInterludeDots(canvas, width, bandTop, bandBottom, cue, t, alpha);
            return;
        }

        int save = canvas.save();
        canvas.clipRect(0f, 0f, width, height);
        boolean outline = shot != null && shot.invert;
        if (!drawShaderGlyphs(canvas, cue, pose, width, height, bandTop, clockMs, alpha, outline)) {
            canvas.clipRect(0f, bandTop, width, bandBottom);
            drawGlyphs(canvas, cue, pose, width, 0f, height, clockMs, alpha, outline, false);
        }
        canvas.restoreToCount(save);
        drawBackings(canvas, width, bandTop, bandBottom, lines, focus, clockMs, alpha);
    }

    /** Three quiet dots across the lyric band while a long pause passes. */
    private void drawInterludeDots(Canvas canvas, int width, float bandTop, float bandBottom,
                                   Cue cue, float t, float alpha) {
        float bandH = Math.max(1f, bandBottom - bandTop);
        float span = Math.max(0.05f, cue.end - cue.start);
        float progress = clamp01((t - cue.start) / span);
        float r = Math.max(2f * density, Math.min(bandH * 0.075f, 5.5f * density));
        float gap = 2.6f * r;
        float cx = width * 0.5f;
        float cy = (bandTop + bandBottom) * 0.5f;
        float fade = 1f - clamp01((progress - 0.88f) / 0.12f);
        if (fade <= 0.003f) return;
        int rgb = Color.rgb(Math.round(clamp01(ink[0]) * 255f),
                Math.round(clamp01(ink[1]) * 255f), Math.round(clamp01(ink[2]) * 255f));
        dotPaint.setColor(rgb);
        int save = canvas.save();
        canvas.clipRect(0f, bandTop, width, bandBottom);
        for (int i = 0; i < 3; i++) {
            float appear = clamp01(progress * 4.5f - i);
            if (appear <= 0.003f) continue;
            float breath = 0.86f + 0.14f * (float) Math.sin(t * Math.PI * 2f / 1.6f + i * 0.7f);
            float size = r * (0.55f + 0.45f * appear) * breath;
            dotPaint.setAlpha((int) (255f * alpha * appear * fade * 0.86f));
            canvas.drawCircle(cx + (i - 1) * gap, cy, size, dotPaint);
        }
        canvas.restoreToCount(save);
    }

    private boolean drawShaderGlyphs(Canvas canvas, Cue cue, Pose pose, int width, int height,
                                     float clockTop, int ms, float alpha, boolean outline) {
        if (!ensureShader()) return false;
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        try {
            if (nodeW != w || nodeH != h) {
                nodeW = w;
                nodeH = h;
                textNode.setPosition(0, 0, w, h);
            }
            RecordingCanvas rc = textNode.beginRecording(w, h);
            drawGlyphs(rc, cue, pose, width, 0f, height, ms, alpha, outline, true);
            textNode.endRecording();
            float time = ms / 1000f;
            float melt = meltAmount(cue, time);
            Shot shot = shotAt(cue, time);
            textFx.setFloatUniform("uTime", time);
            textFx.setFloatUniform("uMelt", melt);
            textFx.setFloatUniform("uSeed", shot != null ? shot.seed : cue.seed);
            textFx.setFloatUniform("uAngle", shot != null ? shot.screenAngle : 0.52f);
            textFx.setFloatUniform("uDensity", density);
            textFx.setFloatUniform("uSize", (float) w, (float) h);
            textFx.setFloatUniform("uClockTop", clockTop);
            textFx.setFloatUniform("uClockFade", 26f * density);
            textFx.setFloatUniform("uLine", cue.lineTimed ? 1f : 0f);
            textFx.setFloatUniform("uInk", ink[0], ink[1], ink[2]);
            textFx.setFloatUniform("uTone", tone[0], tone[1], tone[2]);
            textEffect = RenderEffect.createRuntimeShaderEffect(textFx, "uText");
            textNode.setRenderEffect(textEffect);
            canvas.save();
            canvas.clipRect(0f, 0f, w, h);
            canvas.drawRenderNode(textNode);
            canvas.restore();
            return true;
        } catch (Throwable t) {
            shaderTried = true;
            shaderOk = false;
            host.warn(TAG + "text shader failed: " + t);
            return false;
        }
    }

    private boolean ensureShader() {
        if (shaderTried) return shaderOk;
        shaderTried = true;
        try {
            textNode = new RenderNode("hyperstanza-metaphor");
            textFx = new RuntimeShader(TEXT_FX_AGSL);
            textEffect = RenderEffect.createRuntimeShaderEffect(textFx, "uText");
            shaderOk = true;
            host.log(TAG + "text shader ready");
        } catch (Throwable t) {
            shaderOk = false;
            host.warn(TAG + "text shader unavailable: " + t);
        }
        return shaderOk;
    }

    private static int hdrTail(int dur) {
        return dur >= METAPHOR_GLOW_MIN_MS ? METAPHOR_GLOW_TAIL_MS : METAPHOR_HDR_SHORT_TAIL_MS;
    }

    /** Folia's line-end melt: sung ink scatters, scales up and thins to halftone. */
    private static float meltAmount(Cue cue, float t) {
        if (cue == null || cue.interlude || cue.end - cue.singEnd < 1.2f) return 0f;
        float from = Math.max(cue.singEnd + 0.3f, cue.end - 1.5f);
        return clamp01((t - from) / Math.max(0.05f, cue.end - from));
    }

    private static float frac01(float v) {
        return v - (float) Math.floor(v);
    }

    /**
     * The HDR pass: the same camera and hot glyphs as the normal pass, drawn into the
     * extended-range overlay window in a colour that is bright and saturated in HDR.
     */
    @Override
    public void drawHdr(Canvas canvas, int width, int height, float bandTop, float bandBottom,
                 List<? extends AliveLyricLine> lines, int focus, int dotsFor, int ms, float alpha,
                 int linesVersion) {
        // Metaphor's shader layer is SDR only; no separate HDR overlay pass.
    }

    private long hdrColor(float alpha, float gain, float mix) {
        int rgb = host.highlightColor();
        if (rgb == 0) return Color.pack(gain, gain, gain, clamp01(alpha), EXTENDED);
        Color.RGBToHSV((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff, hdrHsv);
        if (hdrHsv[1] < 0.06f) return Color.pack(gain, gain, gain, clamp01(alpha), EXTENDED);
        float hue = hdrHsv[0], rawSat = hdrHsv[1];
        int second = mix > 0.003f ? host.highlightSecondary(rgb) : 0;
        if (second != 0) {
            Color.RGBToHSV((second >> 16) & 0xff, (second >> 8) & 0xff,
                    second & 0xff, hdrHsv2);
            float dh = hdrHsv2[0] - hue;
            if (dh > 180f) dh -= 360f;
            if (dh < -180f) dh += 360f;
            hue = (hue + dh * mix + 360f) % 360f;
            rawSat += (hdrHsv2[1] - rawSat) * mix;
        }
        float sat = Math.min(0.55f, rawSat * 0.7f + 0.04f);
        float floor = 1f - 0.78f / Math.max(1f, gain);
        hdrHsv[0] = hue;
        hdrHsv[1] = Math.min(0.85f, Math.max(sat, floor));
        hdrHsv[2] = 1f;
        int vivid = Color.HSVToColor(hdrHsv);
        return Color.pack(((vivid >> 16) & 0xff) / 255f * gain,
                ((vivid >> 8) & 0xff) / 255f * gain,
                (vivid & 0xff) / 255f * gain, clamp01(alpha), EXTENDED);
    }

    // ------------------------------------------------------------------ palette / colour

    private void updatePalette() {
        String key = host.trackKey() + "|" + host.coverTint();
        if (!key.equals(paletteKey)) {
            paletteKey = key;
            int base = host.highlightColor();
            Color.colorToHSV(base, hsvTmp);
            float h = hsvTmp[0];
            float sat = hsvTmp[1];
            if (sat < 0.14f) {
                accent[0] = 0.92f; accent[1] = 0.32f; accent[2] = 0.22f;
            } else {
                int ac = Color.HSVToColor(new float[]{h, Math.min(0.9f, Math.max(0.6f, sat)), 0.96f});
                accent[0] = Color.red(ac) / 255f;
                accent[1] = Color.green(ac) / 255f;
                accent[2] = Color.blue(ac) / 255f;
            }
            // Over the cover backdrop the ink is a light tint of the cover.
            if (sat < 0.14f) {
                ink[0] = 0.97f; ink[1] = 0.96f; ink[2] = 0.94f;
            } else {
                int light = Color.HSVToColor(new float[]{h, 0.10f, 0.97f});
                ink[0] = Color.red(light) / 255f;
                ink[1] = Color.green(light) / 255f;
                ink[2] = Color.blue(light) / 255f;
            }
            for (int k = 0; k < 3; k++) tone[k] = clamp01(ink[k] * 0.62f + accent[k] * 0.38f);
        }
        int inkRgb = rgbInt(ink);
        if (inkRgb != inkFilterRgb) {
            inkFilterRgb = inkRgb;
            inkFilter = tintFilter(inkRgb);
        }
        int accentRgb = rgbInt(accent);
        if (accentRgb != accentFilterRgb) {
            accentFilterRgb = accentRgb;
            accentFilter = tintFilter(accentRgb);
        }
    }

    /** Colour filter that keeps a white glyph mask's alpha and replaces its RGB. */
    private static ColorFilter tintFilter(int rgb) {
        float r = Color.red(rgb), g = Color.green(rgb), b = Color.blue(rgb);
        return new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                0f, 0f, 0f, 0f, r,
                0f, 0f, 0f, 0f, g,
                0f, 0f, 0f, 0f, b,
                0f, 0f, 0f, 1f, 0f
        }));
    }

    // ------------------------------------------------------------------ cue cache

    private Cue lineCue(List<? extends AliveLyricLine> lines, int focus) {
        Cue c = cues.get(focus);
        if (c != null) return c;
        c = buildLineCue(lines, focus);
        cues.put(focus, c);
        return c;
    }

    private Cue interludeCue(List<? extends AliveLyricLine> lines, int dotsFor) {
        int key = -1000 - dotsFor;
        Cue c = cues.get(key);
        if (c != null) return c;
        c = buildInterludeCue(lines, dotsFor);
        cues.put(key, c);
        return c;
    }

    private Cue buildInterludeCue(List<? extends AliveLyricLine> lines, int dotsFor) {
        Cue cue = new Cue();
        cue.interlude = true;
        long seed = mixSeed(0x51EDL, dotsFor, dotsFor * 31L);
        Rng rng = new Rng(seed);
        float start = dotsFor == 0 ? 0f : lines.get(dotsFor - 1).aliveEnd() / 1000f;
        float end = lines.get(dotsFor).aliveStart() / 1000f;
        if (end <= start + 0.05f) end = start + 9f;
        cue.start = start;
        cue.singEnd = end;
        cue.end = end;
        cue.seed = rng.next();
        cue.x0 = -4.5f; cue.y0 = -2.6f; cue.x1 = 4.5f; cue.y1 = 2.6f;
        List<Shot> shots = new ArrayList<>();
        float at = start;
        int lastKind = -1;
        float lastAngle = -1f;
        int inverted = 0;
        while (end - at > 0.01f) {
            float len = rng.span(4.5f, 8f);
            float next = end - (at + len) < 2.5f ? end : at + len;
            int kind = rng.pick(INTERLUDE_KINDS, INTERLUDE_WEIGHTS, lastKind);
            Shot s = makeShot(rng, at, next, kind, 0.2f, inverted, lastAngle);
            inverted = s.invert ? inverted + 1 : 0;
            lastKind = s.kind;
            lastAngle = s.screenAngle;
            shots.add(s);
            at = next;
        }
        if (shots.isEmpty()) shots.add(makeShot(rng, start, start + 1f, KIND_VOID, 0.2f, 0, -1f));
        cue.shots = shots.toArray(new Shot[0]);
        return cue;
    }

    private Cue buildLineCue(List<? extends AliveLyricLine> lines, int index) {
        AliveLyricLine line = lines.get(index);
        Cue cue = new Cue();
        cue.line = line;
        cue.start = line.aliveStart() / 1000f;
        cue.singEnd = Math.max(line.aliveEnd(), line.aliveStart() + 200) / 1000f;
        cue.end = cue.singEnd + 2f;
        long seed = mixSeed(0x4D455441L, index, line.aliveStart() * 131L + line.aliveText().hashCode());
        Rng rng = new Rng(seed);
        cue.seed = rng.next();

        String text = line.aliveText() == null ? "" : line.aliveText();
        int n = text.length();
        int[] ct0 = new int[n], ct1 = new int[n];
        int lineStart = line.aliveStart();
        int lineEnd = Math.max(line.aliveEnd(), line.aliveStart() + 200);
        for (int i = 0; i < n; i++) { ct0[i] = lineStart; ct1[i] = lineEnd; }
        if (line.aliveSylStart() != null) {
            for (int k = 0; k < line.aliveSylStart().length; k++) {
                int from = k == 0 ? 0 : Math.min(n, line.aliveCharEnd()[k - 1]);
                int to = Math.max(from, Math.min(n, line.aliveCharEnd()[k]));
                if (to <= from) continue;
                int s = line.aliveSylStart()[k], e = Math.max(s, line.aliveSylEnd()[k]);
                for (int c = from; c < to; c++) {
                    ct0[c] = s + (int) ((long) (e - s) * (c - from) / (to - from));
                    ct1[c] = s + (int) ((long) (e - s) * (c - from + 1) / (to - from));
                }
            }
        }
        // Line-timed lyrics keep ct0 = lineStart for every glyph: the whole line condenses
        // together when it starts being sung instead of faking a per-character fill.

        // Tokenize: spaces separate; CJK characters are their own tokens; Latin/digits/punctuation clump.
        List<Token> tokens = new ArrayList<>();
        float[] advCache = new float[n];
        for (int i = 0; i < n; i++) advCache[i] = advanceEm(String.valueOf(text.charAt(i)));
        int i = 0;
        while (i < n) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch)) {
                int j = i;
                while (j < n && Character.isWhitespace(text.charAt(j))) j++;
                Token t = new Token();
                t.start = i; t.end = j; t.space = true; t.width = 0.42f * (j - i);
                tokens.add(t);
                i = j;
                continue;
            }
            int j;
            if (isCjk(ch)) {
                j = i + 1;
            } else {
                j = i + 1;
                while (j < n) {
                    char d = text.charAt(j);
                    if (Character.isWhitespace(d) || isCjk(d)) break;
                    j++;
                }
            }
            Token t = new Token();
            t.start = i; t.end = j;
            float w = 0f;
            for (int c = i; c < j; c++) w += advCache[c];
            t.width = Math.max(0.05f, w);
            tokens.add(t);
            i = j;
        }

        Token[] tokArr = tokens.toArray(new Token[0]);
        float[] widths = new float[tokArr.length];
        float totalW = 0f;
        int charCount = 0;
        int cjkCount = 0;
        for (int k = 0; k < tokArr.length; k++) {
            widths[k] = tokArr[k].width;
            if (!tokArr[k].space) {
                totalW += widths[k];
                charCount += tokArr[k].end - tokArr[k].start;
                for (int c = tokArr[k].start; c < tokArr[k].end; c++) {
                    if (isCjk(text.charAt(c))) cjkCount++;
                }
            }
        }
        float cjkRatio = charCount == 0 ? 0f : cjkCount / (float) charCount;
        int wordCount = 0;
        for (Token token : tokArr) if (!token.space) wordCount++;

        boolean lineTimed = !line.aliveHasWords();
        String comp = pickComposition(rng, charCount, wordCount, cjkRatio, lineTimed);
        Builder b = new Builder(text, ct0, ct1, advCache, tokArr, rng, false);
        switch (comp) {
            case "column": layoutColumn(b); break;
            case "hero": layoutHero(b, widths, totalW); break;
            case "stair": layoutStair(b, widths, totalW, false); break;
            case "scatter": layoutScatter(b, widths, totalW); break;
            case "justify": layoutJustify(b, widths, totalW); break;
            case "stack": layoutStack(b, widths, totalW); break;
            case "step": layoutStep(b, widths, totalW); break;
            case "arc": layoutArc(b, widths, totalW); break;
            case "wave": layoutWave(b, widths, totalW); break;
            default: layoutBlock(b, widths, totalW); break;
        }
        finishLayout(cue, b, rng);

        List<MWord> wordList = new ArrayList<>();
        int[] tokenWord = new int[tokArr.length];
        java.util.Arrays.fill(tokenWord, -1);
        for (int k = 0; k < tokArr.length; k++) {
            MWord w = b.wordByToken[k];
            if (b.wordAny[k] && w != null) {
                tokenWord[k] = wordList.size();
                if (w.t1 < w.t0) { w.t0 = lineStart; w.t1 = lineEnd; }
                wordList.add(w);
            }
        }
        for (MGlyph g : b.glyphs) g.word = tokenWord[g.token];
        cue.glyphs = b.glyphs.toArray(new MGlyph[0]);
        cue.words = wordList.toArray(new MWord[0]);

        cue.lineTimed = lineTimed;
        if (lineTimed) staggerLineRows(cue, lineStart);
        float pace = 1f;
        float duration = Math.max(0.2f, cue.singEnd - cue.start);
        int count = lineTimed ? 1 : Math.max(1, Math.min(7, Math.round(duration * pace / 2.6f)));
        Rng transRng = new Rng(mixSeed(0x5452414EL, index, line.aliveStart() * 53L));
        cue.transition = pickTransition(transRng, index > 0);
        float[] onsets = new float[cue.words.length];
        int on = 0;
        for (MWord w : cue.words) {
            float at = w.t0 / 1000f;
            if (at > cue.start + MIN_SHOT && at < cue.singEnd - MIN_SHOT) onsets[on++] = at;
        }
        float[] cuts = planCuts(cue.start, cue.singEnd, count, onsets, on);
        List<Shot> shots = new ArrayList<>();
        float[] edges = new float[cuts.length + 2];
        edges[0] = cue.start;
        System.arraycopy(cuts, 0, edges, 1, cuts.length);
        edges[edges.length - 1] = cue.singEnd;
        Rng shotRng = new Rng(mixSeed(0x53484F54L, index, line.aliveStart() * 17L + line.aliveText().hashCode()));
        float lastAngle = -1f;
        int inverted = 0;
        int lastKind = -1;
        for (int s = 0; s < edges.length - 1; s++) {
            float st = edges[s], en = edges[s + 1];
            boolean last = s == edges.length - 2;
            int kind;
            if (lineTimed) {
                // One centred angle per line; the next line cuts to a fresh angle.
                kind = shotRng.pick(LINE_KINDS, LINE_WEIGHTS, lastKind);
            } else if (s == 0 && cue.transition == TRANS_SMASH) {
                kind = KIND_PUSHIN;
            } else {
                int[] kinds = s == 0 ? FIRST_KINDS : (last && en - st >= 1.4f ? LAST_KINDS : MIDDLE_KINDS);
                float[] weights = s == 0 ? FIRST_WEIGHTS : (last && en - st >= 1.4f ? LAST_WEIGHTS : MIDDLE_WEIGHTS);
                kind = shotRng.pick(kinds, weights, lastKind);
            }
            Shot shot = makeShot(shotRng, st, en, kind, 0.2f, inverted, lastAngle);
            inverted = shot.invert ? inverted + 1 : 0;
            lastKind = shot.kind;
            lastAngle = shot.screenAngle;
            shots.add(shot);
        }
        if (shots.isEmpty()) shots.add(makeShot(shotRng, cue.start, cue.singEnd, KIND_WIDE, 0.2f, 0, -1f));
        cue.shots = shots.toArray(new Shot[0]);
        return cue;
    }

    private static long mixSeed(long base, long a, long b) {
        long h = base ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xBF58476D1CE4E5B9L);
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    private String pickComposition(Rng rng, int chars, int words, float cjkRatio, boolean lineTimed) {
        if (lineTimed) {
            // Line-synced lyrics arrive all at once: keep simple, readable layouts only.
            if (chars <= 4) return rng.chance(0.5f) ? "block" : "step";
            if (cjkRatio < 0.5f && words >= 3) return rng.chance(0.5f) ? "justify" : "stack";
            int pick = rng.range(3);
            return pick == 0 ? "stack" : pick == 1 ? "step" : "block";
        }
        int[] kinds = new int[8];
        float[] weights = new float[8];
        kinds[0] = 0; weights[0] = 2f; // block
        kinds[1] = 1; weights[1] = words >= 3 ? 3f : 0f; // justify
        kinds[2] = 2; weights[2] = chars >= 6 ? 2f : 0f; // stair
        kinds[3] = 3; weights[3] = words >= 2 ? 2.5f : 0f; // hero
        kinds[4] = 4; weights[4] = cjkRatio > 0.7f && chars >= 2 && chars <= 16 ? 2f : 0f; // column
        kinds[5] = 5; weights[5] = words >= 3 ? 1.5f : 0f; // scatter
        kinds[6] = 6; weights[6] = words >= 2 ? 2.2f : 0f; // arc
        kinds[7] = 7; weights[7] = chars >= 6 ? 2f : 0f; // wave
        float total = 0f;
        for (float w : weights) total += w;
        float roll = rng.next() * total;
        for (int i = 0; i < kinds.length; i++) {
            roll -= weights[i];
            if (roll <= 0f) {
                switch (kinds[i]) {
                    case 1: return "justify";
                    case 2: return "stair";
                    case 3: return "hero";
                    case 4: return "column";
                    case 5: return "scatter";
                    case 6: return "arc";
                    case 7: return "wave";
                    default: return "block";
                }
            }
        }
        return "block";
    }

    // ------------------------------------------------------------------ layout

    private void layoutBlock(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 2.2f), 3.5f, 11f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, 1f);
        float y = 0f;
        for (List<Integer> row : rows) {
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti) * sizes[ti];
                x = b.placeToken(ti, x, y + h * 0.5f, sizes[ti], 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
    }

    private void layoutJustify(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.5f), 3f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float maxRow = 0f;
        for (List<Integer> row : rows) maxRow = Math.max(maxRow, rowRawWidth(b.tokens, row, widths));
        float y = 0f;
        for (List<Integer> row : rows) {
            float raw = rowRawWidth(b.tokens, row, widths);
            float scale = raw > 0.01f ? clamp(maxRow / raw, 0.85f, 1.8f) : 1f;
            float[] sizes = new float[widths.length];
            java.util.Arrays.fill(sizes, 1f);
            for (int ti : row) sizes[ti] = scale;
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti) * scale;
                x = b.placeToken(ti, x, y + h * 0.5f, sizes[ti], 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
    }

    private void layoutStair(Builder b, float[] widths, float totalW, boolean unused) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.8f), 3f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        float y = 0f;
        for (int r = 0; r < rows.size(); r++) {
            List<Integer> row = rows.get(r);
            float s = 0.84f + 0.34f * (rows.size() <= 1 ? 0.5f : r / (float) (rows.size() - 1));
            java.util.Arrays.fill(sizes, 1f);
            for (int ti : row) sizes[ti] = s;
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float shift = (r - (rows.size() - 1) * 0.5f) * 0.35f;
            float x = -rowW * 0.5f + shift;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti) * sizes[ti];
                x = b.placeToken(ti, x, y + h * 0.5f, sizes[ti], 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
    }

    private void layoutHero(Builder b, float[] widths, float totalW) {
        int hero = -1;
        float best = -1f;
        for (int i = 0; i < b.tokens.length; i++) {
            Token t = b.tokens[i];
            if (t.space) continue;
            if (widths[i] > best) {
                best = widths[i];
                hero = i;
            }
        }
        if (hero < 0) {
            layoutBlock(b, widths, totalW);
            return;
        }
        // Prefer a substantial middle word when several are close in width.
        int mid = b.tokens.length / 2;
        if (hero >= 0 && !b.tokens[mid].space && widths[mid] >= best * 0.75f) hero = mid;
        float heroSize = clamp(1.85f + b.rng.next() * 0.7f, 1.8f, 3.2f);
        heroSize = Math.min(heroSize, 6.6f / Math.max(0.25f, widths[hero]));
        float heroW = widths[hero] * heroSize;

        List<Integer> before = new ArrayList<>();
        List<Integer> after = new ArrayList<>();
        for (int i = 0; i < hero; i++) if (!b.tokens[i].space) before.add(i);
        for (int i = hero + 1; i < b.tokens.length; i++) if (!b.tokens[i].space) after.add(i);
        float maxSide = Math.max(3.2f, heroW * 0.9f);
        List<List<Integer>> rowsBefore = wrapTokens(b.tokens, widths, before, maxSide);
        List<List<Integer>> rowsAfter = wrapTokens(b.tokens, widths, after, maxSide);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, 1f);

        float beforeH = 0f;
        for (List<Integer> r : rowsBefore) beforeH += rowHeight(r, sizes);
        float afterH = 0f;
        for (List<Integer> r : rowsAfter) afterH += rowHeight(r, sizes);
        float gap = 0.22f;
        float y = -(heroSize * 0.5f + gap + beforeH);
        for (List<Integer> row : rowsBefore) {
            float h = rowHeight(row, sizes);
            float x = -heroW * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti);
                x = b.placeToken(ti, x, y + h * 0.5f, 1f, 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
        float heroX = -heroW * 0.5f;
        b.placeToken(hero, heroX, 0f, heroSize, 0f, 0f, 0f);
        y = heroSize * 0.5f + gap;
        for (List<Integer> row : rowsAfter) {
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = heroW * 0.5f - rowW;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti);
                x = b.placeToken(ti, x, y + h * 0.5f, 1f, 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
    }

    private void layoutScatter(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 2f), 3.5f, 9f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float y = 0f;
        for (List<Integer> row : rows) {
            float shift = b.rng.span(-0.45f, 0.45f);
            float[] sizes = new float[widths.length];
            java.util.Arrays.fill(sizes, 1f);
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f + shift;
            int prev = -1;
            for (int ti : row) {
                float sz = 0.9f + b.rng.next() * 0.2f;
                float jx = b.rng.span(-0.08f, 0.08f);
                float jy = b.rng.span(-0.07f, 0.07f);
                float rot = b.rng.span(-0.045f, 0.045f);
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti) * sz;
                float nextX = x + widths[ti] * sz;
                b.placeTokenAt(ti, x + jx, y + h * 0.5f + jy, sz, rot);
                x = nextX;
                prev = ti;
            }
            y += h * 1.08f;
        }
    }

    private void layoutStack(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.9f), 3f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, 1f);
        float maxRow = 0f;
        for (List<Integer> row : rows) maxRow = Math.max(maxRow, rowWidth(b.tokens, row, widths, sizes));
        float y = 0f;
        for (List<Integer> row : rows) {
            float h = rowHeight(row, sizes);
            float x = -maxRow * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti);
                x = b.placeToken(ti, x, y + h * 0.5f, 1f, 0f, 0f, 0f);
                prev = ti;
            }
            y += h * 1.08f;
        }
    }

    private void layoutStep(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.8f), 3f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        float y = 0f;
        for (int r = 0; r < rows.size(); r++) {
            List<Integer> row = rows.get(r);
            float scale = (r & 1) == 0 ? 0.94f : 1.06f;
            java.util.Arrays.fill(sizes, 1f);
            for (int ti : row) sizes[ti] = scale;
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float shift = rows.size() > 1 ? ((r & 1) == 0 ? -0.14f : 0.14f) : 0f;
            float x = -rowW * 0.5f + shift;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti) * sizes[ti];
                x = b.placeToken(ti, x, y + h * 0.5f, sizes[ti], 0f, 0f, 0f);
                prev = ti;
            }
            y += h * 1.04f;
        }
    }

    private void layoutArc(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.8f), 3f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, 1f);
        float y = 0f;
        for (List<Integer> row : rows) {
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti);
                float center = rowW > 0.01f ? clamp01((x + widths[ti] * 0.5f) / rowW) : 0.5f;
                float lift = (float) Math.sin(center * Math.PI) * 0.34f;
                float tilt = (center - 0.5f) * 0.28f;
                x = b.placeToken(ti, x, y + h * 0.5f - lift, 1f, tilt, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
    }

    private void layoutWave(Builder b, float[] widths, float totalW) {
        float maxW = clamp((float) Math.sqrt(totalW * 1.9f), 3.2f, 8f);
        List<List<Integer>> rows = wrapRows(b.tokens, widths, maxW);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, 1f);
        float y = 0f;
        for (int r = 0; r < rows.size(); r++) {
            List<Integer> row = rows.get(r);
            float rowW = rowWidth(b.tokens, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f;
            int prev = -1;
            int count = Math.max(1, row.size());
            int pos = 0;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(b.tokens, prev, ti);
                float phase = count <= 1 ? 0f : (pos / (float) (count - 1)) * 2f - 1f;
                float waveY = (float) Math.sin(phase * Math.PI * 0.5f + r * 0.7f) * 0.22f;
                float tilt = (float) Math.cos(phase * Math.PI * 0.5f) * ((r & 1) == 0 ? 0.09f : -0.09f);
                x = b.placeToken(ti, x, y + h * 0.5f + waveY, 1f, tilt, 0f, 0f);
                prev = ti;
                pos++;
            }
            y += h;
        }
    }

    private void staggerLineRows(Cue cue, int lineStart) {
        if (cue.glyphs.length == 0) return;
        Integer[] order = new Integer[cue.glyphs.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Float.compare(cue.glyphs[a].y, cue.glyphs[b].y));
        int row = -1;
        float lastY = Float.NaN;
        for (int idx : order) {
            MGlyph g = cue.glyphs[idx];
            if (Float.isNaN(lastY) || Math.abs(g.y - lastY) > 0.25f) {
                row++;
                lastY = g.y;
            }
            g.t0 = lineStart + row * LINE_ROW_STAGGER_MS;
        }
    }

    private void layoutColumn(Builder b) {
        List<int[]> cells = new ArrayList<>(); // {token, charIndex}
        for (int ti = 0; ti < b.tokens.length; ti++) {
            Token t = b.tokens[ti];
            if (t.space) continue;
            for (int c = t.start; c < t.end; c++) cells.add(new int[]{ti, c});
        }
        if (cells.isEmpty()) return;
        int cols = Math.max(1, (int) Math.ceil(cells.size() / 6f));
        int perCol = (int) Math.ceil(cells.size() / (float) cols);
        for (int col = 0; col < cols; col++) {
            int from = col * perCol;
            int to = Math.min(cells.size(), from + perCol);
            if (from >= to) break;
            int countInCol = to - from;
            float x = -(cols - 1) * 0.58f + col * 1.16f;
            for (int j = 0; j < countInCol; j++) {
                int[] cell = cells.get(from + j);
                float y = (j - (countInCol - 1) * 0.5f) * 1.08f;
                b.placeCharAt(cell[0], cell[1], x, y, 1f, 0f, b.rng.next());
            }
        }
    }

    /**
     * Lays a backing vocal out on its own, centered on the origin in note-font em units, with
     * its own sung timestamps. Cached per line so it survives the focus moving to the next line.
     */
    private Backing backingFor(List<? extends AliveLyricLine> lines, int index) {
        Backing cached = backings.get(index);
        if (cached != null) return cached;
        Backing built = buildBacking(lines.get(index), index);
        backings.put(index, built);
        return built;
    }

    private Backing buildBacking(AliveLyricLine line, int index) {
        Backing out = new Backing();
        AliveLyricLine bg = line.aliveBacking();
        if (bg == null || bg.aliveText() == null || bg.aliveText().trim().isEmpty()) return out;
        out.start = bg.aliveStart();
        out.end = Math.max(bg.aliveEnd(), bg.aliveStart() + 200);
        String text = bg.aliveText();
        int n = text.length();
        int[] ct0 = new int[n], ct1 = new int[n];
        for (int i = 0; i < n; i++) { ct0[i] = out.start; ct1[i] = out.end; }
        if (bg.aliveSylStart() != null && bg.aliveCharEnd() != null) {
            int count = Math.min(bg.aliveSylStart().length, bg.aliveCharEnd().length);
            for (int k = 0; k < count; k++) {
                int from = k == 0 ? 0 : Math.min(n, bg.aliveCharEnd()[k - 1]);
                int to = Math.max(from, Math.min(n, bg.aliveCharEnd()[k]));
                if (to <= from) continue;
                int s = bg.aliveSylStart()[k], e = Math.max(s, bg.aliveSylEnd()[k]);
                for (int c = from; c < to; c++) {
                    ct0[c] = s + (int) ((long) (e - s) * (c - from) / (to - from));
                    ct1[c] = s + (int) ((long) (e - s) * (c - from + 1) / (to - from));
                }
            }
        }
        float[] adv = new float[n];
        for (int i = 0; i < n; i++) adv[i] = advanceEm(String.valueOf(text.charAt(i)), true);
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        while (i < n) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch)) {
                int j = i;
                while (j < n && Character.isWhitespace(text.charAt(j))) j++;
                Token t = new Token();
                t.start = i; t.end = j; t.space = true; t.width = 0.42f * (j - i);
                tokens.add(t);
                i = j;
                continue;
            }
            int j;
            if (isCjk(ch)) {
                j = i + 1;
            } else {
                j = i + 1;
                while (j < n) {
                    char d = text.charAt(j);
                    if (Character.isWhitespace(d) || isCjk(d)) break;
                    j++;
                }
            }
            Token t = new Token();
            t.start = i; t.end = j;
            float w = 0f;
            for (int c = i; c < j; c++) w += adv[c];
            t.width = Math.max(0.05f, w);
            tokens.add(t);
            i = j;
        }
        Token[] tokArr = tokens.toArray(new Token[0]);
        float[] widths = new float[tokArr.length];
        for (int k = 0; k < tokArr.length; k++) widths[k] = tokArr[k].width;
        Rng rng = new Rng(mixSeed(0x42474E4BL, index, line.aliveStart() * 29L + text.hashCode()));
        Builder bb = new Builder(text, ct0, ct1, adv, tokArr, rng, true);
        List<List<Integer>> rows = wrapRows(tokArr, widths, 15f);
        float[] sizes = new float[widths.length];
        java.util.Arrays.fill(sizes, NOTE_SCALE);
        float y = 0f;
        for (List<Integer> row : rows) {
            float rowW = rowWidth(tokArr, row, widths, sizes);
            float h = rowHeight(row, sizes);
            float x = -rowW * 0.5f;
            int prev = -1;
            for (int ti : row) {
                if (prev >= 0) x += tokenGap(tokArr, prev, ti) * sizes[ti];
                x = bb.placeToken(ti, x, y + h * 0.5f, sizes[ti], 0f, 0f, 0f);
                prev = ti;
            }
            y += h;
        }
        if (bb.glyphs.isEmpty()) return out;
        float bx0 = Float.POSITIVE_INFINITY, by0 = Float.POSITIVE_INFINITY;
        float bx1 = Float.NEGATIVE_INFINITY, by1 = Float.NEGATIVE_INFINITY;
        for (MGlyph g : bb.glyphs) {
            bx0 = Math.min(bx0, g.x - g.size * 0.6f);
            bx1 = Math.max(bx1, g.x + g.size * 0.6f);
            by0 = Math.min(by0, g.y - g.size * 0.55f);
            by1 = Math.max(by1, g.y + g.size * 0.55f);
        }
        float cx = (bx0 + bx1) * 0.5f, cy = (by0 + by1) * 0.5f;
        for (MGlyph g : bb.glyphs) { g.x -= cx; g.y -= cy; g.word = -1; }
        out.x0 = bx0 - cx; out.x1 = bx1 - cx;
        out.y0 = by0 - cy; out.y1 = by1 - cy;
        out.glyphs = bb.glyphs.toArray(new MGlyph[0]);
        return out;
    }

    /**
     * Backing vocals are their own screen-space lane above the media card: they stay readable
     * through any camera cut and keep singing when the next line takes the focus (a backing
     * vocal is never cut off by a line change).
     */
    private void drawBackings(Canvas canvas, int width, float bandTop, float bandBottom,
                              List<? extends AliveLyricLine> lines, int focus, int ms, float alpha) {
        int n = lines.size();
        int lo = Math.max(0, focus - 4), hi = Math.min(n - 1, focus + 2);
        List<Backing> active = null;
        for (int i = lo; i <= hi; i++) {
            AliveLyricLine l = lines.get(i);
            AliveLyricLine lbg = l.aliveBacking();
            if (lbg == null || lbg.aliveText() == null || lbg.aliveText().trim().isEmpty()) continue;
            Backing b = backingFor(lines, i);
            if (b.glyphs.length == 0 || ms < b.start || ms > b.end + BACKING_FADE_MS) continue;
            if (active == null) active = new ArrayList<>();
            active.add(b);
        }
        if (active == null) return;
        if (active.size() > 1) active.sort((a, b) -> Integer.compare(a.start, b.start));
        float emPx = BACKING_TEXT_DP * density / NOTE_SCALE;
        float pad = 18f * density;
        float gap = 8f * density;
        float y = bandBottom - pad;
        int rgb = rgbInt(ink);
        int save = canvas.save();
        canvas.clipRect(0f, bandTop, width, bandBottom);
        for (int k = active.size() - 1; k >= 0; k--) {
            Backing b = active.get(k);
            float fade = ms <= b.end ? 1f
                    : 1f - clamp01((ms - b.end) / (float) BACKING_FADE_MS);
            if (fade <= 0.003f) continue;
            float bw = b.x1 - b.x0, bh = b.y1 - b.y0;
            float fit = 1f;
            float maxW = Math.max(1f, width - 2f * pad);
            if (bw * emPx > maxW && bw > 0f) fit = maxW / (bw * emPx);
            float scalePx = emPx * fit;
            float top = y - bh * scalePx;
            float cx = width * 0.5f;
            for (MGlyph g : b.glyphs) {
                if (ms < g.t0) continue;
                float age = (ms - g.t0) / 1000f;
                float set = 1f - (float) Math.exp(-age * 5.5f);
                float bulge = (float) Math.exp(-age * 1.8f);
                float sc = 1f + 0.12f * bulge;
                float px = cx + g.x * scalePx;
                float py = top + (g.y - b.y0) * scalePx;
                float sizePx = g.size * sc * scalePx;
                float a = clamp01((set + bulge * 0.2f) * fade * alpha);
                float glow = bulge > 0.01f ? clamp01(bulge * 0.25f * fade * alpha) : 0f;
                drawGlyph(canvas, g, false, px, py, sizePx, 0f, rgb, a, glow,
                        glow > 0f ? sizePx * 0.10f : 0f);
            }
            y = top - gap;
        }
        canvas.restoreToCount(save);
    }

    private void finishLayout(Cue cue, Builder b, Rng rng) {
        if (b.glyphs.isEmpty()) {
            cue.glyphs = new MGlyph[0];
            cue.words = new MWord[0];
            return;
        }
        float x0 = Float.POSITIVE_INFINITY, y0 = Float.POSITIVE_INFINITY;
        float x1 = Float.NEGATIVE_INFINITY, y1 = Float.NEGATIVE_INFINITY;
        for (MGlyph g : b.glyphs) {
            x0 = Math.min(x0, g.x - g.size * 0.6f);
            x1 = Math.max(x1, g.x + g.size * 0.6f);
            y0 = Math.min(y0, g.y - g.size * 0.55f);
            y1 = Math.max(y1, g.y + g.size * 0.55f);
        }
        for (int k = 0; k < b.wordByToken.length; k++) {
            MWord w = b.wordByToken[k];
            if (w != null && b.wordAny[k]) {
                x0 = Math.min(x0, w.x0 - 0.1f);
                x1 = Math.max(x1, w.x1 + 0.1f);
                y0 = Math.min(y0, w.y0 - 0.1f);
                y1 = Math.max(y1, w.y1 + 0.1f);
            }
        }
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        for (MGlyph g : b.glyphs) {
            g.x -= cx;
            g.y -= cy;
        }
        for (MWord w : b.wordByToken) {
            if (w == null) continue;
            w.x0 -= cx; w.x1 -= cx; w.y0 -= cy; w.y1 -= cy;
        }
        cue.x0 = x0 - cx; cue.x1 = x1 - cx;
        cue.y0 = y0 - cy; cue.y1 = y1 - cy;
    }

    private List<List<Integer>> wrapRows(Token[] tokens, float[] widths, float maxW) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < tokens.length; i++) if (!tokens[i].space) all.add(i);
        return wrapTokens(tokens, widths, all, maxW);
    }

    /** The visual gap between two words: spaces from the text, or a tiny CJK gap. */
    private static float tokenGap(Token[] tokens, int prevTi, int curTi) {
        float spaceW = 0f;
        for (int i = Math.max(0, prevTi + 1); i < Math.min(tokens.length, curTi); i++) {
            if (tokens[i].space) spaceW += tokens[i].width;
        }
        if (spaceW > 0f) return Math.min(0.55f, spaceW * 0.85f + 0.02f);
        return 0.06f;
    }

    private List<List<Integer>> wrapTokens(Token[] tokens, float[] widths, List<Integer> indices, float maxW) {
        List<List<Integer>> rows = new ArrayList<>();
        List<Integer> row = new ArrayList<>();
        float rowW = 0f;
        for (int ti : indices) {
            if (tokens[ti].space) continue;
            float w = widths[ti];
            float gap = row.isEmpty() ? 0f : tokenGap(tokens, row.get(row.size() - 1), ti);
            if (!row.isEmpty() && rowW + gap + w > maxW) {
                rows.add(row);
                row = new ArrayList<>();
                rowW = 0f;
                gap = 0f;
            }
            row.add(ti);
            rowW += gap + w;
        }
        if (!row.isEmpty()) rows.add(row);
        if (rows.isEmpty()) rows.add(Collections.<Integer>emptyList());
        return rows;
    }

    private static float rowRawWidth(Token[] tokens, List<Integer> row, float[] widths) {
        float w = 0f;
        int prev = -1;
        for (int ti : row) {
            if (prev >= 0) w += tokenGap(tokens, prev, ti);
            w += widths[ti];
            prev = ti;
        }
        return w;
    }

    private static float rowWidth(Token[] tokens, List<Integer> row, float[] widths, float[] sizes) {
        float w = 0f;
        int prev = -1;
        for (int ti : row) {
            if (prev >= 0) w += tokenGap(tokens, prev, ti) * sizes[ti];
            w += widths[ti] * sizes[ti];
            prev = ti;
        }
        return w;
    }

    private static float rowHeight(List<Integer> row, float[] sizes) {
        float max = 0f;
        for (int ti : row) max = Math.max(max, sizes[ti]);
        return Math.max(0.2f, max * LINE_HEIGHT);
    }

    // ------------------------------------------------------------------ Builder placement

    private float advanceEm(String ch) {
        return advanceEm(ch, false);
    }

    private float advanceEm(String ch, boolean note) {
        if (ch == null || ch.isEmpty()) return 0f;
        String key = (note ? "n:" : "m:") + ch;
        Float cached = advanceCache.get(key);
        if (cached != null) return cached;
        measurePaint.setTypeface(note ? serifFace
                : (ch.codePointAt(0) >= 0x2E80 ? denseFace : face));
        measurePaint.setTextSize(GLYPH_EM);
        float adv = measurePaint.measureText(ch) / GLYPH_EM;
        if (advanceCache.size() > ADVANCE_CACHE_LIMIT) advanceCache.clear();
        advanceCache.put(key, adv);
        return adv;
    }

    private float placeToken(Builder b, int ti, float xLeft, float yCenter, float size,
                             float rot, float jx, float jy) {
        Token t = b.tokens[ti];
        if (t.space) return xLeft + t.width * size;
        float x = xLeft;
        for (int c = t.start; c < t.end; c++) {
            char ch = b.text.charAt(c);
            float cw = b.adv[c] * size;
            if (!Character.isWhitespace(ch)) {
                b.placeCharAt(ti, c, x + cw * 0.5f, yCenter, size, rot, b.rng.next());
            }
            x += cw;
        }
        return x;
    }

    private void placeCharAtSize(Builder b, int ti, int c, float x, float y, float size,
                                 float rot, float seed) {
        char ch = b.text.charAt(c);
        MGlyph g = new MGlyph();
        g.ch = String.valueOf(ch);
        g.x = x;
        g.y = y;
        g.size = size;
        g.rot = rot + (seed - 0.5f) * 0.045f;
        g.seed = seed;
        g.t0 = b.ct0[c];
        g.t1 = b.ct1[c];
        g.token = ti;
        g.note = b.noteFont;
        b.glyphs.add(g);
        MWord w = b.wordByToken[ti];
        if (w == null) {
            w = new MWord();
            w.t0 = g.t0;
            w.t1 = g.t1;
            b.wordByToken[ti] = w;
        }
        b.wordAny[ti] = true;
        w.t0 = Math.min(w.t0, g.t0);
        w.t1 = Math.max(w.t1, g.t1);
        float halfW = b.adv[c] * size * 0.5f;
        float halfH = size * 0.56f;
        if (!w.any) {
            w.x0 = x - halfW; w.x1 = x + halfW; w.y0 = y - halfH; w.y1 = y + halfH;
            w.any = true;
        } else {
            w.x0 = Math.min(w.x0, x - halfW);
            w.x1 = Math.max(w.x1, x + halfW);
            w.y0 = Math.min(w.y0, y - halfH);
            w.y1 = Math.max(w.y1, y + halfH);
        }
    }


    // ------------------------------------------------------------------ shots

    private Shot makeShot(Rng rng, float start, float end, int kind, float negativeChance,
                          int invertedSoFar, float lastAngle) {
        Shot s = new Shot();
        s.start = start;
        s.end = Math.max(start + 0.05f, end);
        s.kind = kind;
        float rollRoll = rng.next();
        s.invert = invertedSoFar < 2 && rollRoll < negativeChance;
        s.offsetX = 0f;
        s.offsetY = 0f;
        switch (kind) {
            case KIND_WIDE: s.roll = rng.span(-0.05f, 0.05f); break;
            case KIND_CLOSE:
                s.roll = rng.span(-0.07f, 0.07f);
                s.offsetX = rng.span(-0.08f, 0.08f);
                s.offsetY = rng.span(-0.05f, 0.05f);
                break;
            case KIND_FOLLOW: s.roll = rng.span(-0.03f, 0.03f); break;
            case KIND_MACRO:
                s.roll = sign(rng) * rng.span(0.25f, 0.6f);
                s.offsetX = rng.span(-0.12f, 0.12f);
                s.offsetY = rng.span(-0.12f, 0.12f);
                break;
            case KIND_DUTCH:
                s.roll = sign(rng) * rng.span(0.2f, 0.4f);
                s.offsetX = rng.span(-0.1f, 0.1f);
                break;
            case KIND_VOID:
                s.roll = rng.span(-0.04f, 0.04f);
                s.offsetX = sign(rng) * rng.span(0.06f, 0.12f);
                s.offsetY = sign(rng) * rng.span(0.1f, 0.22f);
                break;
            case KIND_PULLBACK: s.roll = rng.span(-0.1f, 0.1f); break;
            default: s.roll = rng.span(-0.12f, 0.12f); break;
        }
        float angle = SCREEN_ANGLES[rng.range(SCREEN_ANGLES.length)];
        if (angle == lastAngle) angle = SCREEN_ANGLES[(indexOfAngle(angle) + 1) % SCREEN_ANGLES.length];
        s.screenAngle = angle;
        s.seed = rng.next();
        return s;
    }

    private static int indexOfAngle(float a) {
        for (int i = 0; i < SCREEN_ANGLES.length; i++) if (SCREEN_ANGLES[i] == a) return i;
        return 0;
    }

    private static float sign(Rng rng) {
        return rng.next() < 0.5f ? -1f : 1f;
    }

    private float[] planCuts(float start, float end, int count, float[] onsets, int onsetCount) {
        List<Float> cuts = new ArrayList<>();
        float spacing = (end - start) / Math.max(1, count);
        for (int index = 1; index < count; index++) {
            float ideal = start + spacing * index;
            float near = Float.POSITIVE_INFINITY;
            float bestD = Float.POSITIVE_INFINITY;
            for (int k = 0; k < onsetCount; k++) {
                float d = Math.abs(onsets[k] - ideal);
                if (d < bestD) { bestD = d; near = onsets[k]; }
            }
            float at = Math.abs(near - ideal) <= spacing * 0.4f ? near : ideal;
            float previous = cuts.isEmpty() ? start : cuts.get(cuts.size() - 1);
            if (at - previous >= MIN_SHOT && end - at >= MIN_SHOT) cuts.add(at);
        }
        float[] out = new float[cuts.size()];
        for (int i = 0; i < out.length; i++) out[i] = cuts.get(i);
        return out;
    }

    private int pickTransition(Rng rng, boolean enabled) {
        if (!enabled) return TRANS_CUT;
        float roll = rng.next();
        if (roll < 0.55f) return TRANS_CUT;
        if (roll < 0.79f) return TRANS_FLOOD;
        return TRANS_SMASH;
    }

    private Shot shotAt(Cue cue, float time) {
        Shot[] shots = cue.shots;
        if (shots.length == 0) return null;
        for (int i = shots.length - 1; i > 0; i--) {
            if (shots[i].start <= time) return shots[i];
        }
        return shots[0];
    }

    // ------------------------------------------------------------------ camera

    private Pose resolvePose(Cue cue, Shot shot, float time, float width, float height,
                             float bandTop, float bandBottom) {
        Pose pose = new Pose();
        if (shot == null) {
            pose.pxPerEm = height / 2.2f;
            pose.rollDeg = 0f;
            return pose;
        }
        float aspect = width / Math.max(1f, height);
        float u = clamp01((time - shot.start) / Math.max(0.001f, shot.end - shot.start));
        float creep = 1f - 0.035f * u;
        float[] whole = boundsFocus(cue);
        float roll = shot.roll;
        float[] focus = whole;
        // Line-timed lines have no honest word/glyph timing to follow; they keep one framed shot.
        boolean wholeOnly = cue.lineTimed || cue.words.length == 0;
        float margin;
        switch (shot.kind) {
            case KIND_CLOSE:
                if (wholeOnly) {
                    margin = 1.12f;
                } else {
                    focus = wordFocus(cue, shot.start, shot.seed);
                    margin = 1.3f;
                }
                break;
            case KIND_FOLLOW:
                if (wholeOnly) {
                    margin = 1.16f;
                } else {
                    // Cuts to the word being sung: a new angle on every sung word.
                    focus = wordFocus(cue, time, shot.seed);
                    margin = 1.45f;
                }
                break;
            case KIND_MACRO:
                if (wholeOnly) {
                    margin = 0.9f;
                } else {
                    // A huge close-up on the letter the shot starts on; once the next word is
                    // being sung it cuts to a close follow of that word (like Folia's macro).
                    int following = macroFollowWord(cue, shot, time);
                    if (following >= 0) {
                        focus = wordRectFocus(cue.words[following]);
                        margin = 1.3f;
                        roll *= MACRO_FOLLOW_ROLL;
                    } else {
                        focus = glyphFocus(cue, shot.start);
                        margin = 0.8f;
                    }
                }
                break;
            case KIND_DUTCH: margin = 1.1f; break;
            case KIND_VOID: margin = 1.85f; break;
            case KIND_PULLBACK: {
                float out = stepAt(cue, shot, time, PULLBACK_STEPS) / (float) PULLBACK_STEPS;
                if (!wholeOnly) {
                    float[] near = wordFocus(cue, shot.start, shot.seed);
                    focus = new float[]{lerp(near[0], whole[0], out), lerp(near[1], whole[1], out),
                            lerp(near[2], whole[2], out), lerp(near[3], whole[3], out)};
                }
                margin = lerp(1.15f, 1.4f, out);
                break;
            }
            case KIND_PUSHIN: {
                int psteps = (int) Math.min(PUSHIN_STEPS,
                        Math.floor(Math.max(0f, time - shot.start) / PUSHIN_BEAT));
                float into = psteps / (float) PUSHIN_STEPS;
                if (!wholeOnly) {
                    float[] near = wordFocus(cue, shot.start, shot.seed);
                    focus = new float[]{lerp(whole[0], near[0], into), lerp(whole[1], near[1], into),
                            lerp(whole[2], near[2], into), lerp(whole[3], near[3], into)};
                }
                margin = lerp(2.4f, 1.3f, into);
                break;
            }
            default: margin = 1.2f; break;
        }
        // Account for the roll when measuring the focus's on-screen footprint.
        float c = Math.abs((float) Math.cos(roll));
        float s = Math.abs((float) Math.sin(roll));
        float[] fit = {focus[0], focus[1],
                focus[2] * c + focus[3] * s, focus[2] * s + focus[3] * c};
        float visible;
        if (cue.lineTimed) {
            // The lyric band is only part of the full-screen view, so fit line-synced text to it.
            float safeH = Math.max(1f, (bandBottom - bandTop) * 0.84f);
            float safeW = Math.max(1f, width * 0.84f);
            float needH = fit[3] * height / safeH;
            float needW = fit[2] * height / safeW;
            visible = Math.max(0.05f, Math.max(needH, needW) * margin * creep);
        } else {
            float distance = Math.max(0.05f, fitDistance(fit, margin, aspect) * creep);
            visible = 2f * distance * FOV_TAN;
        }
        float phase = shot.seed * 40f;
        float drift = 0.008f * visible;
        pose.x = focus[0] - shot.offsetX * visible + wobble(time, phase) * drift;
        pose.y = focus[1] - shot.offsetY * visible + wobble(time, phase + 11f) * drift;
        float r = roll + wobble(time, phase + 23f) * 0.004f;
        pose.rollDeg = (float) Math.toDegrees(r);
        pose.pxPerEm = height / Math.max(0.001f, visible);
        return pose;
    }

    /**
     * Shifts the full-screen camera so the word being sung - or the whole line, for line-timed
     * lyrics - stays near the horizontal centre, inside the screen edges, and clear of the clock
     * and media card vertically.
     */
    private void keepSungVisible(Cue cue, Pose pose, int width, float height,
                                 float bandTop, float bandBottom, int ms) {
        pose.shiftX = 0f;
        pose.shiftY = 0f;
        if (cue.interlude || cue.glyphs.length == 0) return;
        float x0, y0, x1, y1;
        if (!cue.lineTimed && cue.words.length > 0) {
            int idx = Math.max(0, Math.min(cue.words.length - 1, wordIndexAt(cue, ms)));
            MWord w = cue.words[idx];
            x0 = w.x0; y0 = w.y0; x1 = w.x1; y1 = w.y1;
        } else {
            x0 = cue.x0; y0 = cue.y0; x1 = cue.x1; y1 = cue.y1;
        }
        float pad = 14f * density;
        double rad = Math.toRadians(pose.rollDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            float wx = (i == 0 || i == 3) ? x0 : x1;
            float wy = i < 2 ? y0 : y1;
            float dx = wx - pose.x, dy = wy - pose.y;
            float rx = (dx * cos - dy * sin) * pose.pxPerEm;
            float ry = (dx * sin + dy * cos) * pose.pxPerEm;
            float sx = width * 0.5f + rx;
            float sy = height * 0.5f + ry;
            minX = Math.min(minX, sx); maxX = Math.max(maxX, sx);
            minY = Math.min(minY, sy); maxY = Math.max(maxY, sy);
        }
        if (cue.lineTimed) {
            pose.shiftX = width * 0.5f - (minX + maxX) * 0.5f;
            pose.shiftY = (bandTop + bandBottom) * 0.5f - (minY + maxY) * 0.5f;
            return;
        }
        // Word-timed camera angles can zoom in past the screen; scale out just enough
        // for the currently sung word to stay fully visible.
        float availW = Math.max(1f, width - 2f * pad);
        float availH = Math.max(1f, (bandBottom - pad) - (bandTop + pad));
        float wordW = Math.max(1f, maxX - minX);
        float wordH = Math.max(1f, maxY - minY);
        float fit = Math.min(1f, Math.min(availW * 0.92f / wordW, availH * 0.92f / wordH));
        if (fit < 0.999f) {
            float cx = width * 0.5f, cy = height * 0.5f;
            minX = cx + (minX - cx) * fit;
            maxX = cx + (maxX - cx) * fit;
            minY = cy + (minY - cy) * fit;
            maxY = cy + (maxY - cy) * fit;
            pose.pxPerEm *= fit;
        }
        float shiftX = fitShift(minX, maxX, pad, width - pad);
        float halfW = (maxX - minX) * 0.5f;
        float center = (minX + maxX) * 0.5f + shiftX;
        float drift = width * MAX_FOCUS_DRIFT;
        float lo = Math.max(width * 0.5f - drift, pad + halfW);
        float hi = Math.min(width * 0.5f + drift, width - pad - halfW);
        if (lo <= hi) {
            float clamped = Math.max(lo, Math.min(hi, center));
            shiftX += clamped - center;
        }
        pose.shiftX = shiftX;
        pose.shiftY = fitShift(minY, maxY, bandTop + pad, bandBottom - pad);
    }

    /** How far to move a span to sit inside [lo, hi], centering it when it cannot fit. */
    private static float fitShift(float min, float max, float lo, float hi) {
        if (hi <= lo) return 0f;
        if (max - min >= hi - lo) return (lo + hi) * 0.5f - (min + max) * 0.5f;
        if (max > hi) return hi - max;
        if (min < lo) return lo - min;
        return 0f;
    }

    private static float wobble(float time, float phase) {
        return (float) (Math.sin(time * 0.23 + phase) * 0.6 + Math.sin(time * 0.37 + phase * 2.3) * 0.4);
    }

    private static float[] boundsFocus(Cue cue) {
        float w = Math.max(1.6f, cue.x1 - cue.x0);
        float h = Math.max(1.2f, cue.y1 - cue.y0);
        return new float[]{(cue.x0 + cue.x1) * 0.5f, (cue.y0 + cue.y1) * 0.5f, w, h};
    }

    private static float[] wordRectFocus(MWord w) {
        return new float[]{(w.x0 + w.x1) * 0.5f, (w.y0 + w.y1) * 0.5f,
                Math.max(1.6f, w.x1 - w.x0), Math.max(1.2f, w.y1 - w.y0)};
    }

    private float[] wordFocus(Cue cue, float timeSec, float seed) {
        if (cue.words.length == 0) return emptyFocus(cue, seed);
        int idx = wordIndexAt(cue, timeSec * 1000f);
        return wordRectFocus(cue.words[Math.max(0, Math.min(cue.words.length - 1, idx))]);
    }

    private float[] glyphFocus(Cue cue, float timeSec) {
        if (cue.glyphs.length == 0) return emptyFocus(cue, 0.3f);
        MGlyph g = glyphAt(cue, timeSec * 1000f);
        float size = g == null ? 1f : g.size * 0.9f;
        return new float[]{g == null ? 0f : g.x, g == null ? 0f : g.y, size, size};
    }

    private float[] emptyFocus(Cue cue, float seed) {
        float w = cue.x1 - cue.x0, h = cue.y1 - cue.y0;
        return new float[]{
                cue.x0 + w * (0.2f + 0.6f * seed),
                cue.y0 + h * (0.2f + 0.6f * ((seed * 7.31f) % 1f)),
                Math.max(1.2f, w * 0.3f), Math.max(1.2f, h * 0.3f)
        };
    }

    private int wordIndexAt(Cue cue, float timeMs) {
        int found = 0;
        int latest = Integer.MIN_VALUE;
        for (int i = 0; i < cue.words.length; i++) {
            MWord w = cue.words[i];
            if (w.t0 <= timeMs && w.t0 >= latest) {
                latest = w.t0;
                found = i;
            }
        }
        return found;
    }

    private MGlyph glyphAt(Cue cue, float timeMs) {
        if (cue.glyphs.length == 0) return null;
        MGlyph found = null;
        for (MGlyph g : cue.glyphs) {
            if (g.note) continue;
            if (g.t0 <= timeMs && (found == null || g.t0 >= found.t0)) found = g;
        }
        if (found == null) {
            for (MGlyph g : cue.glyphs) if (!g.note) { found = g; break; }
        }
        return found;
    }

    private int macroFollowWord(Cue cue, Shot shot, float timeSec) {
        if (cue.glyphs.length == 0 || cue.words.length == 0) return -1;
        MGlyph anchor = glyphAt(cue, shot.start * 1000f);
        if (anchor == null || anchor.word < 0 || anchor.word >= cue.words.length) return -1;
        int current = wordIndexAt(cue, timeSec * 1000f);
        if (current != anchor.word && cue.words[current].t0 > cue.words[anchor.word].t0) return current;
        return -1;
    }

    private int stepAt(Cue cue, Shot shot, float timeSec, int steps) {
        List<Float> onsets = new ArrayList<>();
        for (MWord w : cue.words) {
            float at = w.t0 / 1000f;
            if (at > shot.start + 0.3f && at < shot.end - 0.3f && !onsets.contains(at)) onsets.add(at);
        }
        Collections.sort(onsets);
        float[] times = new float[steps];
        if (onsets.size() >= steps) {
            for (int i = 0; i < steps; i++) times[i] = onsets.get((i * onsets.size()) / steps);
        } else {
            for (int i = 1; i <= steps; i++) times[i - 1] = shot.start + (shot.end - shot.start) * i / (steps + 1f);
        }
        int count = 0;
        for (float at : times) if (at <= timeSec) count++;
        return count;
    }

    private static float fitDistance(float[] focus, float margin, float aspect) {
        float h = focus[3], w = focus[2];
        return (Math.max(h * 0.5f, w / (2f * Math.max(0.2f, aspect))) * margin) / FOV_TAN;
    }

    // ------------------------------------------------------------------ rendering

    private void drawGlyphs(Canvas canvas, Cue cue, Pose pose, int width, float bandTop,
                            float bandH, int ms, float alpha, boolean outline, boolean layer) {
        double rad = Math.toRadians(pose.rollDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float ox = width * 0.5f + pose.shiftX;
        float oy = bandTop + bandH * 0.5f + pose.shiftY;
        float melt = meltAmount(cue, ms / 1000f);
        float keep = 1f - melt;
        ColorFilter inkF = layer ? null : inkFilter;
        for (MGlyph g : cue.glyphs) {
            float age = (ms - g.t0) / 1000f;
            boolean on = age >= 0f;
            if (cue.lineTimed && !on) continue;
            float rate = cue.lineTimed ? 3.2f : 4.5f;
            float set = on ? 1f - (float) Math.exp(-age * rate) : 0f;
            float solid = on ? set : 0f;
            float dim = on ? (1f - set) * 0.85f : 0.85f;
            if (solid <= 0.004f && dim <= 0.004f) continue;
            boolean hasTone = dim > 0.004f || solid * melt > 0.004f;
            boolean hasInk = solid * keep > 0.004f;
            InkMask regular = hasTone ? maskFor(g.ch, false, false) : null;
            InkMask heavy = hasInk ? maskFor(g.ch, true, outline) : null;
            if (regular == null && heavy == null) continue;
            float away = g.seed * 6.2832f;
            float scatter = melt * melt * (0.4f + frac01(g.seed * 7.31f) * 0.9f) * g.size * 0.55f;
            float gx = g.x + (float) Math.cos(away) * scatter;
            float gy = g.y + (float) Math.sin(away) * scatter;
            float dx = (gx - pose.x) * pose.pxPerEm;
            float dy = (gy - pose.y) * pose.pxPerEm;
            float sx = ox + dx * cos - dy * sin;
            float sy = oy + dx * sin + dy * cos;
            float stamp = on ? (float) Math.exp(-age * 2.2f) : 0f;
            float spin = on ? (float) Math.exp(-age * 6f) : 0f;
            float bulge = on ? (float) Math.exp(-age * 1.5f) : 0f;
            float soft = on ? Math.max(0f, 1f - set) : 1f;
            float popScale = on ? (1f + 0.18f * stamp) : 0.94f;
            float sizePx = g.size * pose.pxPerEm * popScale * (1f + 0.25f * melt);
            float rotDeg = pose.rollDeg + (float) Math.toDegrees(g.rot)
                    + (g.seed - 0.5f) * 5f * spin;
            if (regular != null) {
                float toneA = Math.max(dim, solid * melt * 0.95f);
                float a = clamp01(toneA * (layer ? 0.40f : 0.36f) * alpha);
                drawMask(canvas, regular.wide, sx, sy,
                        sizePx * (1f + 0.07f * soft + 0.10f * melt), rotDeg, a, inkF);
                drawMask(canvas, regular.tight, sx, sy, sizePx, rotDeg, a * (layer ? 0.30f : 0.35f), inkF);
            }
            if (heavy != null) {
                float sA = clamp01(solid * keep * keep * alpha);
                float bleed = clamp01(sA * (layer ? (0.38f + 0.42f * bulge) : (0.30f + 0.35f * bulge)));
                float bleedSize = sizePx * (1f + 0.04f * bulge + 0.10f * melt);
                if (outline) {
                    InkMask fill = maskFor(g.ch, true, false);
                    if (fill != null) {
                        drawMask(canvas, fill.tight, sx, sy, sizePx, rotDeg,
                                sA * 0.14f, inkF);
                    }
                    drawMask(canvas, heavy.wide, sx, sy, bleedSize, rotDeg, bleed, inkF);
                    drawMask(canvas, heavy.tight, sx, sy, sizePx, rotDeg, sA, inkF);
                } else {
                    drawMask(canvas, heavy.wide, sx, sy, bleedSize, rotDeg, bleed, inkF);
                    drawMask(canvas, heavy.tight, sx, sy, sizePx, rotDeg, sA, inkF);
                }
            }
        }
    }

    private void drawHotGlyphs(Canvas canvas, Cue cue, Pose pose, int width, float bandTop,
                               float bandH, int ms, float alpha) {
        double rad = Math.toRadians(pose.rollDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        float ox = width * 0.5f + pose.shiftX;
        float oy = bandTop + bandH * 0.5f + pose.shiftY;
        for (MGlyph g : cue.glyphs) {
            float hot = hotAmount(cue, g, ms);
            if (hot <= 0.01f) continue;
            float dx = (g.x - pose.x) * pose.pxPerEm;
            float dy = (g.y - pose.y) * pose.pxPerEm;
            float sx = ox + dx * cos - dy * sin;
            float sy = oy + dx * sin + dy * cos;
            float age = (ms - g.t0) / 1000f;
            float stamp = age >= 0f ? (float) Math.exp(-age * 2.2f) : 0f;
            float sizePx = g.size * pose.pxPerEm * (age >= 0f ? (1f + 0.18f * stamp) : 0.94f);
            float rotDeg = pose.rollDeg + (float) Math.toDegrees(g.rot);
            float a = clamp01(hot * 1.25f * alpha);
            long color = hdrColor(a, METAPHOR_HDR_GAIN, 0f);
            long glow = hdrColor(clamp01(hot * 0.5f * alpha), METAPHOR_HDR_GAIN, 0f);
            drawHdrGlyph(canvas, g, sx, sy, sizePx, rotDeg, color, glow, sizePx * 0.10f);
        }
    }

    /** Draws a cached rough ink mask tinted through [filter] at the given screen transform. */
    private void drawMask(Canvas canvas, Bitmap bmp, float sx, float sy, float sizePx,
                          float rotDeg, float alpha, ColorFilter filter) {
        if (bmp == null || alpha <= 0.004f || sizePx <= 0.01f) return;
        float cellPx = sizePx * INK_CELL / (float) INK_EM;
        float half = cellPx * 0.5f;
        Paint p = maskPaint;
        p.setColorFilter(filter);
        p.setAlpha(Math.round(255f * clamp01(alpha)));
        int save = canvas.save();
        canvas.translate(sx, sy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);
        maskRect.set(-half, -half, half, half);
        canvas.drawBitmap(bmp, null, maskRect, p);
        canvas.restoreToCount(save);
    }

    private InkMask maskFor(String ch, boolean heavy, boolean outline) {
        if (ch == null || ch.isEmpty()) return null;
        String key = (outline ? "O:" : heavy ? "H:" : "R:") + ch;
        InkMask m = inkMasks.get(key);
        if (m != null) return m;
        if (inkMasks.size() > INK_CACHE_LIMIT) inkMasks.clear();
        m = buildInkMask(ch, heavy, outline);
        inkMasks.put(key, m);
        return m;
    }

    private InkMask buildInkMask(String ch, boolean heavy, boolean outline) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(typefaceForChar(ch, heavy));
        p.setTextSize(INK_EM);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        if (outline) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(INK_EM * 0.045f);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        p.getFontMetrics(fontMetrics);
        float baseline = INK_CELL * 0.5f - (fontMetrics.ascent + fontMetrics.descent) * 0.5f;
        Bitmap raw = Bitmap.createBitmap(INK_CELL, INK_CELL, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(raw);
        c.drawText(ch, INK_CELL * 0.5f, baseline, p);
        int npx = INK_CELL * INK_CELL;
        int[] pixels = new int[npx];
        raw.getPixels(pixels, 0, INK_CELL, 0, 0, INK_CELL, INK_CELL);
        raw.recycle();
        float[] cov = new float[npx];
        for (int i = 0; i < npx; i++) cov[i] = ((pixels[i] >>> 24) & 0xff) / 255f;
        float[] soft = blurBox(cov, INK_CELL, INK_CELL, 1);
        int seed = (ch.hashCode() * 0x9E3779B9) ^ (heavy ? 0x51ED270B : 0x13579BDF)
                ^ (outline ? 0x7777777 : 0);
        float[] tight = new float[npx];
        for (int y = 0; y < INK_CELL; y++) {
            for (int x = 0; x < INK_CELL; x++) {
                int i = y * INK_CELL + x;
                float c0 = soft[i];
                if (c0 <= 0.001f) continue;
                float coarse = valueNoise(x * 0.11f, y * 0.11f, seed);
                float grain = valueNoise(x * 0.45f + 7.3f, y * 0.45f + 2.1f, seed + 17);
                float edge = smoothstep(0.32f, 0.68f,
                        c0 + (coarse - 0.5f) * 0.55f + (grain - 0.5f) * 0.18f);
                float texture = 0.80f + 0.20f * valueNoise(x * 0.23f + 4f, y * 0.23f + 9f, seed + 31);
                float a = edge * texture;
                if (valueNoise(x * 0.7f + 1.5f, y * 0.7f + 6f, seed + 53) < 0.035f) a *= 0.5f;
                tight[i] = clamp01(a);
            }
        }
        float[] wideArr = blurBox(tight, INK_CELL, INK_CELL, 3);
        InkMask m = new InkMask();
        m.tight = alphaBitmap(tight);
        m.wide = alphaBitmap(wideArr);
        return m;
    }

    private static Bitmap alphaBitmap(float[] alpha) {
        int n = alpha.length;
        int[] px = new int[n];
        for (int i = 0; i < n; i++) {
            int a = Math.round(clamp01(alpha[i]) * 255f);
            px[i] = (a << 24) | 0xFFFFFF;
        }
        Bitmap bmp = Bitmap.createBitmap(INK_CELL, INK_CELL, Bitmap.Config.ARGB_8888);
        bmp.setPixels(px, 0, INK_CELL, 0, 0, INK_CELL, INK_CELL);
        return bmp;
    }

    private static float[] blurBox(float[] src, int w, int h, int r) {
        float[] tmp = new float[w * h];
        float[] out = new float[w * h];
        int span = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float sum = 0f;
                for (int k = -r; k <= r; k++) {
                    int xx = x + k;
                    if (xx >= 0 && xx < w) sum += src[y * w + xx];
                }
                tmp[y * w + x] = sum / span;
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float sum = 0f;
                for (int k = -r; k <= r; k++) {
                    int yy = y + k;
                    if (yy >= 0 && yy < h) sum += tmp[yy * w + x];
                }
                out[y * w + x] = sum / span;
            }
        }
        return out;
    }

    private static float valueNoise(float x, float y, int seed) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        float sx = fx * fx * (3f - 2f * fx), sy = fy * fy * (3f - 2f * fy);
        float n00 = hashNoise(x0, y0, seed), n10 = hashNoise(x0 + 1, y0, seed);
        float n01 = hashNoise(x0, y0 + 1, seed), n11 = hashNoise(x0 + 1, y0 + 1, seed);
        float a = n00 + (n10 - n00) * sx;
        float b = n01 + (n11 - n01) * sx;
        return a + (b - a) * sy;
    }

    private static float hashNoise(int x, int y, int seed) {
        int hval = seed + x * 374761393 + y * 668265263;
        hval = (hval ^ (hval >>> 13)) * 1274126177;
        hval ^= hval >>> 16;
        return (hval & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    private Typeface typefaceForChar(String ch, boolean heavy) {
        if (heavy) return heavyFace;
        return ch.codePointAt(0) >= 0x2E80 ? denseFace : face;
    }

    private Typeface typefaceFor(MGlyph g, boolean heavy) {
        if (g.note) return serifFace;
        return typefaceForChar(g.ch, heavy);
    }

    private void drawGlyph(Canvas canvas, MGlyph g, boolean heavy, float sx, float sy,
                           float sizePx, float rotDeg, int rgb, float alpha,
                           float shadowAlpha, float shadowRadius) {
        if (alpha <= 0.004f || sizePx <= 0.01f) return;
        Paint p = textPaint;
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(typefaceFor(g, heavy));
        p.setTextSize(sizePx);
        int a = Math.round(255f * clamp01(alpha));
        p.setColor((a << 24) | (rgb & 0xFFFFFF));
        if (shadowAlpha > 0.004f && shadowRadius > 0.01f) {
            int sa = Math.round(255f * clamp01(shadowAlpha));
            p.setShadowLayer(shadowRadius, 0f, 0f, (sa << 24) | (rgb & 0xFFFFFF));
        } else {
            p.clearShadowLayer();
        }
        p.getFontMetrics(fontMetrics);
        float baseline = -(fontMetrics.ascent + fontMetrics.descent) * 0.5f;
        int save = canvas.save();
        canvas.translate(sx, sy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);
        canvas.drawText(g.ch, 0f, baseline, p);
        canvas.restoreToCount(save);
    }

    private void drawHdrGlyph(Canvas canvas, MGlyph g, float sx, float sy, float sizePx,
                              float rotDeg, long color, long shadowColor, float shadowRadius) {
        if (sizePx <= 0.01f) return;
        Paint p = hdrPaint;
        p.setTypeface(typefaceFor(g, true));
        p.setTextSize(sizePx);
        p.setColor(color);
        if (shadowRadius > 0.01f) {
            p.setShadowLayer(shadowRadius, 0f, 0f, shadowColor);
        } else {
            p.clearShadowLayer();
        }
        p.getFontMetrics(fontMetrics);
        float baseline = -(fontMetrics.ascent + fontMetrics.descent) * 0.5f;
        int save = canvas.save();
        canvas.translate(sx, sy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);
        canvas.drawText(g.ch, 0f, baseline, p);
        canvas.restoreToCount(save);
    }

    /** How hot a glyph is for the HDR pass: held/short sung notes, ramped like standard HDR. */
    private static float hotAmount(Cue cue, MGlyph g, int ms) {
        AliveLyricLine line = cue.line;
        if (line == null || g.note || ms < g.t0) return 0f;
        int s = -1, e = -1;
        int sylCount = (!cue.lineTimed && line.aliveSylStart() != null
                && line.aliveSylEnd() != null)
                ? Math.min(line.aliveSylStart().length, line.aliveSylEnd().length) : 0;
        if (sylCount > 0) {
            int best = Integer.MIN_VALUE;
            for (int k = 0; k < sylCount; k++) {
                int ss = line.aliveSylStart()[k], ee = line.aliveSylEnd()[k];
                if (ee <= ss || g.t0 < ss || g.t0 > ee) continue;
                if (ss >= best) { best = ss; s = ss; e = ee; }
            }
        } else if (!line.aliveHasWords()) {
            s = line.aliveStart();
            e = Math.max(line.aliveEnd(), line.aliveStart() + 200);
        }
        if (s < 0 || ms < s) return 0f;
        int dur = e - s;
        if (dur < METAPHOR_HDR_WORD_MIN_MS) return 0f;
        float amt = ms < e ? clamp01((ms - s) / (dur * 0.3f))
                : 1f - clamp01((ms - e) / (float) hdrTail(dur));
        return clamp01(amt);
    }

    private int rgbInt(float[] c) {
        return Color.rgb(Math.round(clamp01(c[0]) * 255f), Math.round(clamp01(c[1]) * 255f),
                Math.round(clamp01(c[2]) * 255f));
    }

    private static boolean isCjk(char ch) {
        return (ch >= 0x2E80 && ch <= 0x2FDF) || (ch >= 0x3040 && ch <= 0x30FF)
                || (ch >= 0x3400 && ch <= 0x4DBF) || (ch >= 0x4E00 && ch <= 0x9FFF)
                || (ch >= 0xAC00 && ch <= 0xD7AF) || (ch >= 0xF900 && ch <= 0xFAFF);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // ------------------------------------------------------------------ GPU text shader

    private static final String TEXT_FX_AGSL = """
            uniform shader uText;
            uniform float uTime;
            uniform float uMelt;
            uniform float uSeed;
            uniform float uAngle;
            uniform float uDensity;
            uniform float2 uSize;
            uniform float uClockTop;
            uniform float uClockFade;
            uniform float uLine;
            uniform float3 uInk;
            uniform float3 uTone;

            float hash21(float2 p) {
                float3 q = fract(float3(p.xyx) * 0.1031);
                q += dot(q, q.yzx + 33.33);
                return fract((q.x + q.y) * q.z);
            }

            float vnoise(float2 p) {
                float2 i = floor(p);
                float2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash21(i), hash21(i + float2(1.0, 0.0)), f.x),
                        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), f.x), f.y);
            }

            float inkOf(float cov, float threshold) {
                return smoothstep(threshold - 0.045, threshold + 0.045, cov - uMelt * 0.16);
            }

            half4 main(float2 coord) {
                float2 halfSize = max(uSize * 0.5, float2(1.0));
                float2 dc = (coord - uSize * 0.5) / halfSize;
                float dist = length(dc);
                float radial = smoothstep(0.55, 1.05, dist) * (1.0 - 0.8 * uLine);
                float topFade = 1.0 - smoothstep(uClockTop, uClockTop + uClockFade, coord.y);
                float fadeAmt = clamp(max(radial, topFade), 0.0, 1.0);
                float fade = 1.0 - fadeAmt;
                if (fade <= 0.008) return half4(0.0);

                float t = uTime;
                float tq = floor(t * 8.0) / 8.0;
                float beat = floor(t * 6.0);
                vec2 css = coord / max(uDensity, 0.001);
                float aspect = max(uSize.x / max(uSize.y, 1.0), 0.001);
                vec2 pn = float2(coord.x / max(uSize.y, 1.0), coord.y / max(uSize.y, 1.0));
                vec2 warp = (vec2(vnoise(pn * 3.2 + float2(0.0, tq * 0.16)),
                        vnoise(pn * 3.2 + float2(17.3, -tq * 0.13))) - 0.5) * 0.024
                        + (vec2(vnoise(pn * 9.0 + float2(tq * 0.3, 3.0)),
                        vnoise(pn * 9.0 + float2(31.7, -tq * 0.27))) - 0.5) * 0.007;
                warp.x /= aspect;
                vec2 p = coord + float2(warp.x * uSize.x, warp.y * uSize.y);
                float sq = tq;
                vec2 wob = vec2(
                        sin(css.y * 0.055 + sq * 1.8) + sin(css.x * 0.032 - sq * 1.1),
                        sin(css.x * 0.048 - sq * 1.5) + sin(css.y * 0.038 + sq * 1.3));
                wob += 0.32 * vec2(sin(css.y * 0.21 + css.x * 0.07 + sq * 2.6),
                        sin(css.x * 0.19 - css.y * 0.06 - sq * 2.2));
                p += wob * (0.42 * uDensity);

                float rough = (vnoise(css * 0.45 + float2(uSeed * 91.0)) - 0.5) * 0.16
                        + (hash21(floor(css * 0.9) + float2(uSeed * 13.0)) - 0.5) * 0.08;
                float threshold = 0.58 + rough;
                float blurPx = fadeAmt * 8.0 * uDensity;
                float cov;
                float ink;
                if (blurPx > 0.5) {
                    // Separable [1 2 1] Gaussian kernel on a 3x3 grid, center-weighted.
                    float b = blurPx;
                    float2 ax = float2(b, 0.0);
                    float2 ay = float2(0.0, b);
                    float2 d1 = float2(b, b);
                    float2 d2 = float2(-b, b);
                    float c0 = float(uText.eval(p).a);
                    float c1 = float(uText.eval(p + ax).a);
                    float c2 = float(uText.eval(p - ax).a);
                    float c3 = float(uText.eval(p + ay).a);
                    float c4 = float(uText.eval(p - ay).a);
                    float c5 = float(uText.eval(p + d1).a);
                    float c6 = float(uText.eval(p + d2).a);
                    float c7 = float(uText.eval(p - d1).a);
                    float c8 = float(uText.eval(p - d2).a);
                    cov = (c0 * 4.0 + (c1 + c2 + c3 + c4) * 2.0 + c5 + c6 + c7 + c8) * 0.0625;
                    ink = (inkOf(c0, threshold) * 4.0
                            + (inkOf(c1, threshold) + inkOf(c2, threshold)
                            + inkOf(c3, threshold) + inkOf(c4, threshold)) * 2.0
                            + inkOf(c5, threshold) + inkOf(c6, threshold)
                            + inkOf(c7, threshold) + inkOf(c8, threshold)) * 0.0625;
                } else {
                    cov = float(uText.eval(p).a);
                    ink = inkOf(cov, threshold);
                }
                if (cov <= 0.002 && ink <= 0.002) return half4(0.0);
                float toneField = clamp(cov * 0.95 + uMelt * 0.18, 0.0, 1.0);
                float ca = cos(uAngle);
                float sa = sin(uAngle);
                float dotSize = 7.0;
                vec2 grid = vec2(css.x * ca - css.y * sa, css.x * sa + css.y * ca) / dotSize;
                float radius = sqrt(toneField) * 0.58;
                float soft = 0.9 / dotSize;
                float dots = (1.0 - smoothstep(radius - soft, radius + soft, length(fract(grid) - 0.5)))
                        * step(0.015, toneField);
                dots *= 1.0 - 0.35 * fadeAmt;
                float fine = hash21(floor(css / 1.4) + float2(beat * 7.13 + uSeed * 3.0));
                float mottle = vnoise(css * 0.12 + float2(uSeed * 50.0));
                float speck = step(0.988, hash21(floor(css / 2.2) + float2(beat * 3.7 + 0.5)));
                vec3 col = mix(uTone, uInk, ink);
                float alpha = max(ink, dots * 0.82);
                col *= 1.0 + ((fine - 0.5) * 0.22 + (mottle - 0.5) * 0.10);
                col = clamp(col, 0.0, 1.0);
                alpha *= 1.0 - 0.45 * speck;
                alpha *= fade;
                if (alpha <= 0.002) return half4(0.0);
                return half4(col * alpha, alpha);
            }
            """;

}
