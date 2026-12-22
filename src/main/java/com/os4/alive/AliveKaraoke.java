// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
// Modifications Copyright (C) 2026 puhboo
package com.os4.alive;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.MaskFilter;
import android.graphics.Shader;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.os4.musiccover.aliveapi.AliveKaraokeHost;
import com.os4.musiccover.aliveapi.AliveLyricLine;

/**
 * Alive word-timed rendering (Subtle / Dramatic / Eye-candy). The core calls in with its layout
 * and paint; every mode decision, entrance, rise and staging rule lives here so effect tweaks can
 * ship in the extension APK alone.
 */
final class AliveKaraoke {
    private static final int KARAOKE_LETTER_FLY_MS = 250;
    private static final int EYE_WORD_FLY_MS = 200;
    private static final int LIFT_HOLD_MS = 60;
    private static final int LIFT_RETURN_MS = 280;

    void drawSyllableInk(AliveKaraokeHost h, Canvas c, AliveLyricLine l, StaticLayout lay,
                         TextPaint p, float[] xs, int cs, int ce, int rs, int re, int syllable,
                         int start, int end, float baseline, float whiteness, boolean lead,
                         float gain) {
        int mode = h.mode();
        if (AliveLyricsEffects.eyeCandy(mode) && l.aliveHasWords()
                && !h.still() && !h.inHeldAod()) {
            drawKaraokeSyllable(h, c, l, lay, p, xs, cs, ce, rs, re, syllable, start, end,
                    baseline, whiteness, lead, gain, true);
            return;
        }
        if (!AliveLyricsEffects.enabled(mode)) {
            h.drawRun(c, l, lay, p, xs, cs, ce, rs, re, baseline, false, gain);
            return;
        }
        boolean lifted = lead && !h.still() && !h.inHeldAod();
        boolean activeLead = lead && h.isFocus(l)
                && h.playing() && lifted && h.screenOn();
        boolean colorFill = false;
        float spring = 0f;
        int ms = h.ms();
        if (activeLead && h.rowLeadIndex() == h.focus()) {
            float seconds = (ms - start) * 0.001f;
            if (seconds >= 0f && seconds < 0.42f) {
                spring = (float) (Math.exp(-17.0 * seconds) * Math.sin(38.0 * seconds));
            }
        }
        int springSave = -1;
        float springScale = AliveLyricsEffects.springScale(mode);
        float riseScale = AliveLyricsEffects.riseScale(mode);
        if (spring != 0f) {
            springSave = c.save();
            float amt = spring * springScale;
            c.scale(1f + amt * 0.032f, 1f + amt * 0.032f,
                    (xs[cs] + xs[ce]) * 0.5f, baseline);
            baseline -= amt * h.liftPx() * 0.25f;
        }
        int[] ends = lifted ? h.clusterEnds(l) : null;
        if (ends == null || !canSplitClusters(lay, xs, ends, cs, ce, re)) {
            float progress = (l.aliveSungChars(ms) - cs) / Math.max(1f, ce - cs);
            float rise = lifted ? letterRise(h, progress,
                    clusterCompletionAt(l, cs, ce, start, end)) : 0f;
            float y = baseline - h.liftPx() * 1.65f * whiteness * rise * riseScale;
            h.drawRun(c, l, lay, p, xs, cs, ce, rs, re, y, colorFill, gain);
        } else {
            float sung = l.aliveSungChars(ms);
            for (int ch = cs; ch < ce; ) {
                int next = ends[ch];
                float progress = (sung - ch) / (next - ch);
                int completesAt = clusterCompletionAt(l, ch, next, start, end);
                float rise = letterRise(h, progress, completesAt);
                float y = baseline - h.liftPx() * 1.65f * whiteness * rise * riseScale;
                h.drawRun(c, l, lay, p, xs, ch, next, rs, re, y, colorFill, gain);
                ch = next;
            }
        }
        if (springSave >= 0) c.restoreToCount(springSave);
    }

    /**
     * Karaoke reveals only sung grapheme clusters. Their direction is stable per lyric cluster,
     * so redraws never reshuffle the entrance; unsafe shaping falls back to the whole syllable.
     */
    private void drawKaraokeSyllable(AliveKaraokeHost h, Canvas c, AliveLyricLine l,
                                     StaticLayout lay, TextPaint p, float[] xs, int cs, int ce,
                                     int rs, int re, int syllable, int start, int end,
                                     float baseline, float whiteness, boolean lead, float gain,
                                     boolean eyeCandy) {
        int ms = h.ms();
        if (cs >= ce || ms < 0) return;
        // In eye-candy, backing vocals wait until it is their time to be sung: no dim preview
        // ahead of their own timestamp.
        if (!lead && ms < start) return;
        int[] ends = h.clusterEnds(l);
        boolean backing = !lead;
        int entranceStart = start;
        int previousToken = previousEyeTokenOnset(l, syllable);
        // QQ provides English syllables at word boundaries. Treating each grapheme inside
        // one of those words as a separate preview made "hi" reveal "i" rather than staging
        // "there". CJK has no such whitespace boundary, so it deliberately keeps the more
        // useful character-by-character behavior below.
        if (eyeCandy && usesWordPreview(l)) {
            int wordPreviewAfter = syllable == 0 ? l.aliveStart()
                    : l.aliveSylStart()[syllable - 1];
            float wordBlur = wordEntranceBlur(h, l, true, entranceStart);
            drawKaraokeCluster(h, c, l, lay, p, xs, cs, ce, rs, re, entranceStart, start, end,
                    wordPreviewAfter, AliveLyricsEffects.wordEntranceMs(h.mode(), backing),
                    baseline, whiteness, lead, gain, wordBlur);
            return;
        }
        if (ends == null || !canSplitClusters(lay, xs, ends, cs, ce, re)) {
            float wordBlur = wordEntranceBlur(h, l, eyeCandy, entranceStart);
            drawKaraokeCluster(h, c, l, lay, p, xs, cs, ce, rs, re,
                    entranceStart, start, end, previousToken, KARAOKE_LETTER_FLY_MS, baseline,
                    whiteness, lead, gain, wordBlur);
            return;
        }
        int from = syllable == 0 ? 0 : l.aliveCharEnd()[syllable - 1];
        for (int ch = cs; ch < ce; ) {
            int next = ends[ch];
            if (next <= ch || next > ce) {
                float wordBlur = wordEntranceBlur(h, l, eyeCandy, start);
                drawKaraokeCluster(h, c, l, lay, p, xs, cs, ce, rs, re,
                        start, start, end, previousToken, KARAOKE_LETTER_FLY_MS, baseline,
                        whiteness, lead, gain, wordBlur);
                return;
            }
            int syllableEnd = l.aliveCharEnd()[syllable];
            int onset = clusterStartAt(ch, from, syllableEnd, entranceStart, end);
            int following = next < ce ? clusterStartAt(next, from, syllableEnd, start, end)
                    : ce < syllableEnd ? clusterStartAt(ce, from, syllableEnd, start, end)
                    : syllable + 1 < l.aliveSylStart().length ? l.aliveSylStart()[syllable + 1]
                    : onset + (eyeCandy ? EYE_WORD_FLY_MS : KARAOKE_LETTER_FLY_MS);
            int flightCap = eyeCandy
                    ? AliveLyricsEffects.wordEntranceMs(h.mode(), backing)
                    : KARAOKE_LETTER_FLY_MS;
            int flightMs = following > onset
                    ? Math.min(flightCap, Math.max(80, following - onset))
                    : flightCap;
            float wordBlur = wordEntranceBlur(h, l, eyeCandy, onset);
            drawKaraokeCluster(h, c, l, lay, p, xs, ch, next, rs, re,
                    onset, start, end, previousToken, flightMs, baseline, whiteness, lead, gain,
                    wordBlur);
            previousToken = onset;
            ch = next;
        }
    }

    /** Soft focus for a staged token; it resolves as the token enters its timing interval. */
    private static float wordEntranceBlur(AliveKaraokeHost h, AliveLyricLine l, boolean eyeCandy,
                                          int onset) {
        if (!eyeCandy || !h.playing()) return 0f;
        boolean backing = h.isBacking(l);
        int mode = h.mode();
        int entranceMs = AliveLyricsEffects.wordEntranceMs(mode, backing);
        float t = clamp01((h.ms() - onset) / (float) entranceMs);
        return AliveLyricsEffects.wordEntranceBlurDp(mode, backing) * h.density()
                * (1f - smoothUnit(clamp01(t / 0.55f)));
    }

    private void drawKaraokeCluster(AliveKaraokeHost h, Canvas c, AliveLyricLine l,
                                    StaticLayout lay, TextPaint p, float[] xs, int cs, int ce,
                                    int rs, int re, int onset, int syllableStart, int syllableEnd,
                                    int previewAfter, int flightMs, float baseline,
                                    float whiteness, boolean lead, float gain, float wordBlur) {
        int ms = h.ms();
        if (ms < onset) {
            // Eye-candy stages precisely one token ahead: the token after the currently singing
            // one is readable, but later words remain hidden until their own predecessor starts.
            if (!AliveLyricsEffects.eyeCandy(h.mode()) || ms < previewAfter
                    || hasEarlierTimedToken(h, l, onset)) return;
            // The preview is the initial reveal frame, not a separate sharp drawing. Keeping
            // its transform, alpha and softness identical prevents a sharp -> blurred -> sharp
            // handoff as the next token becomes active.
            int save = c.save();
            int oldAlpha = p.getAlpha();
            Shader oldShader = p.getShader();
            long oldColor = p.getColorLong();
            float oldRowAt = h.rowAt();
            MaskFilter oldMask = p.getMaskFilter();
            float oldRadius = p.getShadowLayerRadius();
            float oldDx = p.getShadowLayerDx();
            float oldDy = p.getShadowLayerDy();
            long oldShadow = p.getShadowLayerColorLong();
            // A preview must not inherit the current token's white karaoke fill edge or HDR
            // shimmer. It is always the deliberately dim, unsung ink until its own onset.
            p.setShader(null);
            h.setRowAt(Float.NaN);
            // setAlpha() overwrites the alpha packed into ink(...). Reset it before assigning
            // the colour, otherwise the 40%-ish unsung ink becomes fully opaque white.
            p.setAlpha(255);
            p.setColor(h.ink(h.rowUnsungA(), 0f));
            // Match the normal unsung letters exactly. Blur is Eye-candy's only added cue;
            // an extra opacity animation made the staged word brighter than its neighbours.
            if (wordBlur > 0.15f) {
                // Blur the glyph edge itself. A shadow halo always changes apparent lightness,
                // even when tinted, whereas this preserves the ordinary unsung ink exactly.
                p.clearShadowLayer();
                p.setMaskFilter(new BlurMaskFilter(wordBlur, BlurMaskFilter.Blur.NORMAL));
            }
            h.drawRun(c, l, lay, p, xs, cs, ce, rs, re, baseline, false, gain);
            p.setShader(oldShader);
            p.setColor(oldColor);
            h.setRowAt(oldRowAt);
            p.setMaskFilter(oldMask);
            p.setAlpha(oldAlpha);
            if (oldRadius > 0f) p.setShadowLayer(oldRadius, oldDx, oldDy, oldShadow);
            else p.clearShadowLayer();
            c.restoreToCount(save);
            return;
        }
        float progress = clamp01((ms - onset) / (float) Math.max(1, flightMs));
        float remaining = 1f - progress;
        float settled = 1f - remaining * remaining * remaining;
        // The row's karaoke gradient owns brightness. Eye-candy only supplies position and
        // focus, so a token cannot flash white merely because its entrance has started.
        float alpha = 1f;
        // The line itself already moves as the previous lyric is handed off. Keep Eye-candy
        // entrances on that shared baseline instead of adding a second vertical wave.
        float y = baseline;
        int save = c.save();
        float softBlur = wordBlur;
        boolean backing = !lead;
        float settleScale = 1f + AliveLyricsEffects.wordEntranceScale(h.mode(), backing)
                * (1f - settled);
        c.scale(settleScale, settleScale, xs[cs], baseline);
        Shader oldShader = p.getShader();
        long oldColor = p.getColorLong();
        int oldAlpha = p.getAlpha();
        float oldRowAt = h.rowAt();
        float oldShadowRadius = p.getShadowLayerRadius();
        float oldShadowDx = p.getShadowLayerDx();
        float oldShadowDy = p.getShadowLayerDy();
        long oldShadowColor = p.getShadowLayerColorLong();
        MaskFilter oldMask = p.getMaskFilter();
        boolean colorFill = false;
        if (oldShader != null) {
            p.setShader(oldShader);
            h.setRowAt(oldRowAt);
            p.setAlpha(Math.round(oldAlpha * alpha));
        } else {
            p.setShader(null);
            h.setRowAt(Float.NaN);
            p.setColor(oldColor);
            p.setAlpha(Math.round(oldAlpha * alpha));
        }
        // A token may enter its timing interval before its first grapheme has advanced. Keep
        // that interval visually identical to the staged preview: the row's active white fill
        // belongs to sung characters, never to an upcoming token.
        boolean tokenUnfilled = AliveLyricsEffects.eyeCandy(h.mode())
                && l.aliveSungChars(ms) <= cs;
        if (tokenUnfilled) {
            p.setShader(null);
            h.setRowAt(Float.NaN);
            p.setAlpha(255);
            p.setColor(h.ink(h.rowUnsungA(), 0f));
        }
        if (softBlur > 0.15f) {
            if (AliveLyricsEffects.eyeCandy(h.mode())) {
                p.setMaskFilter(new BlurMaskFilter(softBlur, BlurMaskFilter.Blur.NORMAL));
            } else {
                float radius = Math.max(oldShadowRadius, softBlur);
                float blurAlpha = clamp01(0.44f * (1f - settled)
                        + wordBlur / (h.density() * 3f));
                long color = oldShadowRadius > 0f ? oldShadowColor : h.hdrColor(blurAlpha, gain);
                p.setShadowLayer(radius, oldShadowDx, oldShadowDy, color);
            }
        }
        int[] ends = h.clusterEnds(l);
        if (AliveLyricsEffects.eyeCandy(h.mode())
                && ends != null && canSplitClusters(lay, xs, ends, cs, ce, re)) {
            // Keep Eye-candy's preview/reveal transform for the word as a whole, then give
            // each shaped letter the same timed rise used by Dramatic. A word sung in a few
            // frames (a short trailing token) still gets a readable staggered rise.
            float sung = l.aliveSungChars(ms);
            int span = Math.max(1, syllableEnd - syllableStart);
            int riseSpan = Math.max(span,
                    AliveLyricsEffects.wordEntranceMs(h.mode(), !lead));
            float timeProgress = clamp01((ms - syllableStart) / (float) riseSpan);
            float sungTime = cs + (ce - cs) * timeProgress;
            float riseChars = Math.min(sung, sungTime);
            float scale = riseSpan / (float) span;
            for (int ch = cs; ch < ce; ) {
                int next = ends[ch];
                if (next <= ch || next > ce) {
                    h.drawRun(c, l, lay, p, xs, cs, ce, rs, re,
                            eyeCandyRiseY(h, l, cs, ce, syllableStart, syllableEnd, y,
                                    whiteness), colorFill, gain);
                    break;
                }
                float letterProgress = (riseChars - ch) / Math.max(1f, next - ch);
                int completedAt = syllableStart + Math.round(
                        (clusterCompletionAt(l, ch, next, syllableStart, syllableEnd)
                                - syllableStart) * scale);
                float letterY = y - h.liftPx() * 1.65f * whiteness
                        * letterRise(h, letterProgress, completedAt);
                h.drawRun(c, l, lay, p, xs, ch, next, rs, re, letterY, colorFill, gain);
                ch = next;
            }
        } else {
            h.drawRun(c, l, lay, p, xs, cs, ce, rs, re,
                    eyeCandyRiseY(h, l, cs, ce, syllableStart, syllableEnd, y, whiteness),
                    colorFill, gain);
        }
        p.setShader(oldShader);
        p.setColor(oldColor);
        p.setAlpha(oldAlpha);
        h.setRowAt(oldRowAt);
        p.setMaskFilter(oldMask);
        if (oldShadowRadius > 0f) {
            p.setShadowLayer(oldShadowRadius, oldShadowDx, oldShadowDy, oldShadowColor);
        } else {
            p.clearShadowLayer();
        }
        c.restoreToCount(save);
    }

    /** Eye-candy fallback: whole-syllable rise when per-grapheme splitting is unavailable. */
    private static float eyeCandyRiseY(AliveKaraokeHost h, AliveLyricLine l, int cs, int ce,
                                       int syllableStart, int syllableEnd, float y,
                                       float whiteness) {
        if (!AliveLyricsEffects.eyeCandy(h.mode()) || !l.aliveHasWords()) return y;
        int span = Math.max(1, syllableEnd - syllableStart);
        int riseSpan = Math.max(span, AliveLyricsEffects.wordEntranceMs(h.mode(), true));
        float progress = clamp01((h.ms() - syllableStart) / (float) riseSpan);
        int completedAt = syllableStart + riseSpan;
        return y - h.liftPx() * 1.65f * whiteness * letterRise(h, progress, completedAt);
    }

    private static float letterRise(AliveKaraokeHost h, float progress, int completedAt) {
        int ms = h.ms();
        if (ms >= completedAt) {
            float fall = clamp01((ms - completedAt - LIFT_HOLD_MS) / (float) LIFT_RETURN_MS);
            return 1f - smoothUnit(fall);
        }
        return smoothUnit(clamp01(progress));
    }

    /** A preview may not jump over an earlier provider-timed syllable. */
    private static boolean hasEarlierTimedToken(AliveKaraokeHost h, AliveLyricLine l,
                                                int candidateOnset) {
        int[] sylStart = l.aliveSylStart();
        if (sylStart == null) return false;
        int ms = h.ms();
        for (int start : sylStart) {
            if (start > ms && start < candidateOnset) return true;
        }
        return false;
    }

    /** True for whitespace-delimited Latin lyrics, false for CJK and other character scripts. */
    private static boolean usesWordPreview(AliveLyricLine l) {
        String text = l.aliveText();
        if (l.aliveSylStart() == null || text == null || text.indexOf(' ') < 0) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isLetter(ch) && ch > 0x02ff) return false;
        }
        return true;
    }

    private static int clusterStartAt(int clusterStart, int syllableStart, int syllableEnd,
                                      int start, int end) {
        int length = Math.max(1, syllableEnd - syllableStart);
        float fraction = clamp01((clusterStart - syllableStart) / (float) length);
        return start + Math.round((end - start) * fraction);
    }

    private static int clusterCompletionAt(AliveLyricLine line, int cs, int ce,
                                           int start, int end) {
        int[] charEnd = line.aliveCharEnd();
        for (int i = 0; i < charEnd.length; i++) {
            if (cs < charEnd[i] && ce <= charEnd[i]) {
                int from = i == 0 ? 0 : charEnd[i - 1];
                float fraction = clamp01((ce - from)
                        / (float) Math.max(1, charEnd[i] - from));
                return start + Math.round((end - start) * fraction);
            }
        }
        return end;
    }

    private static boolean canSplitClusters(StaticLayout lay, float[] xs, int[] ends,
                                            int cs, int ce, int re) {
        if (lay.getParagraphDirection(lay.getLineForOffset(cs)) != 1) return false;
        for (int ch = cs; ch < ce; ) {
            int next = ends[ch];
            if (next <= ch || next > ce || lay.isRtlCharAt(ch)) return false;
            int line = lay.getLineForOffset(ch);
            float right = next < re && lay.getLineForOffset(next) == line
                    ? xs[next] : lay.getLineRight(line);
            // A trailing space at a row bound can have no advance; still splittable. Only a
            // position that jumps backwards (a cluster crossing a wrap) is not.
            if (right < xs[ch] - 0.01f) return false;
            ch = next;
        }
        return true;
    }

    /**
     * The first cluster of a syllable follows the final grapheme of the preceding syllable, not
     * that syllable's first timestamp. This matters for Japanese payloads such as どん → な:
     * using the first timestamp made both ん and な eligible as "the next" preview.
     */
    private static int previousEyeTokenOnset(AliveLyricLine l, int syllable) {
        int[] sylStart = l.aliveSylStart();
        int[] charEnd = l.aliveCharEnd();
        if (syllable <= 0 || sylStart == null || charEnd == null) return l.aliveStart();
        int prev = syllable - 1;
        int from = prev == 0 ? 0 : charEnd[prev - 1];
        int to = Math.max(from + 1, charEnd[prev]);
        int chars = Math.max(1, to - from);
        int start = sylStart[prev], end = Math.max(start, l.aliveSylEnd()[prev]);
        // A timed syllable with N graphemes starts its final visible grapheme at (N - 1) / N.
        return start + Math.round((end - start) * (chars - 1) / (float) chars);
    }

    private static float smoothUnit(float value) {
        float t = clamp01(value);
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
