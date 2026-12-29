// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
package com.os4.alive;

import android.content.Context;

import android.graphics.Canvas;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.os4.musiccover.aliveapi.AliveCompanion;
import com.os4.musiccover.aliveapi.AliveEngine;
import com.os4.musiccover.aliveapi.AliveHost;
import com.os4.musiccover.aliveapi.AliveKaraokeHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;
import com.os4.musiccover.aliveapi.AliveMetaphorRenderer;
import com.os4.musiccover.aliveapi.AlivePreview;

/** Alive effect implementation loaded by the host from this extension's APK. */
public final class AliveEngineImpl implements AliveEngine {
    private final AliveKaraoke karaoke = new AliveKaraoke();

    public AliveEngineImpl() {
    }

    @Override public int clampMode(int mode) { return AliveLyricsEffects.clampMode(mode); }

    @Override public boolean enabled(int mode) { return AliveLyricsEffects.enabled(mode); }

    @Override public boolean eyeCandy(int mode) { return AliveLyricsEffects.eyeCandy(mode); }

    // The host asks this with the current mode before it draws; the renderer factory is not told it.
    private volatile int drawMode;

    @Override public boolean metaphor(int mode) {
        drawMode = mode;
        return AliveLyricsEffects.metaphor(mode);
    }

    @Override public float glowMultiplier(int mode) { return AliveLyricsEffects.glowMultiplier(mode); }

    @Override public float wordTrailIntensity(int mode, int nowMs, int sylEndMs, int sylDurMs,
                                              int glowMinMs) {
        return AliveLyricsEffects.wordTrailIntensity(mode, nowMs, sylEndMs, sylDurMs, glowMinMs);
    }

    @Override public float glowWidthScale(int mode, int sylDurMs, int glowMinMs, float glow) {
        return AliveLyricsEffects.glowWidthScale(mode, sylDurMs, glowMinMs, glow);
    }

    @Override public float translationFade(int mode, boolean playing, boolean still, long elapsedMs) {
        return AliveLyricsEffects.translationFade(mode, playing, still, elapsedMs);
    }

    @Override public float translationLiftDp(int mode, float fade) {
        return AliveLyricsEffects.translationLiftDp(mode, fade);
    }

    @Override public boolean translationNeedsFrame(int mode, boolean playing, boolean still,
                                                   long startedAt, long now) {
        return AliveLyricsEffects.translationNeedsFrame(mode, playing, still, startedAt, now);
    }

    @Override public boolean suppressLineBlur(int mode) {
        return AliveLyricsEffects.suppressLineBlur(mode);
    }

    @Override public boolean hideBackingUntilStart(int mode) {
        return AliveLyricsEffects.hideBackingUntilStart(mode);
    }

    @Override public int visibleThrough(int mode, int indexAtMs, int total) {
        return AliveLyricsEffects.visibleThrough(mode, indexAtMs, total);
    }

    @Override public boolean interludeTakeover(int mode) {
        return AliveLyricsEffects.interludeTakeover(mode);
    }

    @Override public boolean interludeDelayed(int mode) {
        return AliveLyricsEffects.interludeDelayed(mode);
    }

    @Override public boolean interludePreview(int mode) {
        return AliveLyricsEffects.interludePreview(mode);
    }

    @Override public float interludeFaceScale(int mode) {
        return AliveLyricsEffects.interludeFaceScale(mode);
    }

    @Override public boolean interludeFollowsLyrics(int mode) {
        return AliveLyricsEffects.interludeFollowsLyrics(mode);
    }

    @Override public boolean translationReveal(int mode) {
        return AliveLyricsEffects.translationReveal(mode);
    }

    @Override public int wordTailMs(int mode, int defaultMinMs) {
        return AliveLyricsEffects.wordTailMs(mode, defaultMinMs);
    }

    @Override public void drawSyllableInk(AliveKaraokeHost host, Canvas canvas,
                                          AliveLyricLine line, StaticLayout layout,
                                          TextPaint paint, float[] xs, int cs, int ce,
                                          int rs, int re, int syllable, int start, int end,
                                          float baseline, float whiteness, boolean lead,
                                          float gain) {
        karaoke.drawSyllableInk(host, canvas, line, layout, paint, xs, cs, ce, rs, re,
                syllable, start, end, baseline, whiteness, lead, gain);
    }

    @Override public AliveMetaphorRenderer createMetaphorRenderer(Context context, float density,
                                                               AliveHost host) {
        AliveMetaphorRenderer ink = new MetaphorLyrics(context, density, host);
        AliveMetaphorRenderer paper = new CutoutLyrics(density, host);
        AliveMetaphorRenderer poster = new PosterLyrics(density, host);
        AliveMetaphorRenderer doodle = new DoodleLyrics(density, host);
        AliveMetaphorRenderer brush = new BrushLyrics(context, density, host);
        AliveMetaphorRenderer neon = new NeonLyrics(context, density, host);
        AliveMetaphorRenderer kinetic = new KineticLyrics(context, density, host);
        return new AliveMetaphorRenderer() {
            private AliveMetaphorRenderer pick() {
                return drawMode == AliveLyricsEffects.CUTOUT ? paper
                        : drawMode == AliveLyricsEffects.POSTER ? poster
                        : drawMode == AliveLyricsEffects.DOODLE ? doodle
                        : drawMode == AliveLyricsEffects.BRUSH ? brush
                        : drawMode == AliveLyricsEffects.NEON ? neon
                        : drawMode == AliveLyricsEffects.KINETIC ? kinetic : ink;
            }

            @Override public void draw(Canvas canvas, int width, int height, float bandTop,
                    float bandBottom, java.util.List<? extends AliveLyricLine> lines, int focus,
                    int dotsFor, int ms, float alpha, boolean still, int linesVersion) {
                pick().draw(canvas, width, height, bandTop, bandBottom, lines,
                        focus, dotsFor, ms, alpha, still, linesVersion);
            }

            @Override public void drawHdr(Canvas canvas, int width, int height, float bandTop,
                    float bandBottom, java.util.List<? extends AliveLyricLine> lines, int focus,
                    int dotsFor, int ms, float alpha, int linesVersion) {
                pick().drawHdr(canvas, width, height, bandTop, bandBottom, lines,
                        focus, dotsFor, ms, alpha, linesVersion);
            }
        };
    }

    @Override public AlivePreview createPreview(Context context, float density, int mode) {
        return new AlivePreviewRenderer(context, density, mode);
    }

    @Override public AliveCompanion createCompanion(Context context, float density) {
        return new MascotCompanion(context, density);
    }
}
