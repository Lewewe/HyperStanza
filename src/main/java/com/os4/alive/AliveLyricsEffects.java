// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
// Modifications Copyright (C) 2026 puhboo
package com.os4.alive;

public final class AliveLyricsEffects {
    private AliveLyricsEffects() {
    }

    public static final int OFF = 0;
    public static final int SUBTLE = 1;
    public static final int DRAMATIC = 2;
    public static final int EYE_CANDY = 3;
    /** Full-screen ink/halftone style; see MetaphorLyrics. */
    public static final int METAPHOR = 4;
    /** Ransom-note letters; see CutoutLyrics. Everywhere else it behaves as METAPHOR. */
    public static final int CUTOUT = 5;
    /** Music-video poster type; see PosterLyrics. */
    public static final int POSTER = 6;
    /** Hand-made lyric video type; see DoodleLyrics. */
    public static final int DOODLE = 7;
    /** Painted brush-script lines; see BrushLyrics. */
    public static final int BRUSH = 8;
    /** Bent neon signs; see NeonLyrics. */
    public static final int NEON = 9;
    /** Heavy type on a turning cube; see KineticLyrics. */
    public static final int KINETIC = 10;
    /** The last style the settings offer. */
    public static final int LAST = KINETIC;

    private static final int TRAIL_MS_SUBTLE = 260;
    private static final int TRAIL_MS_DRAMATIC = 460;
    private static final int TRANS_MS_SUBTLE = 240;
    private static final int TRANS_MS_DRAMATIC = 380;
    /** A translation follows the lyric, but should finish before it competes with the next word. */
    private static final int TRANS_MS_EYE_CANDY = 400;
    private static final int LIFT_HOLD_MS = 60;
    private static final int LIFT_RETURN_MS = 280;
    private static final int EYE_WORD_FLY_MS = 200;

    public static int clampMode(int mode) {
        if (mode <= OFF) return OFF;
        return Math.min(mode, METAPHOR);
    }

    public static boolean enabled(int mode) {
        return clampMode(mode) != OFF;
    }

    public static boolean eyeCandy(int mode) {
        return clampMode(mode) == EYE_CANDY;
    }

    public static boolean metaphor(int mode) {
        return clampMode(mode) == METAPHOR;
    }

    public static int wordEntranceMs(int mode, boolean backing) {
        int m = clampMode(mode);
        // Eye-candy is a quick focus pull, not a spring. Backing vocals remain a little quieter.
        if (m == EYE_CANDY) return backing ? 180 : 200;
        return m >= DRAMATIC ? 250 : 210;
    }

    public static float wordEntranceOffsetDp(int mode, boolean backing) {
        int m = clampMode(mode);
        // The preview stays in its final text position; its soft focus alone signals "next".
        if (m == EYE_CANDY) return 0f;
        return m >= DRAMATIC ? 3f : 1.5f;
    }

    public static float wordEntranceRotation(int mode, boolean backing) {
        int m = clampMode(mode);
        // Rotation reads as a bounce when several lyric tokens arrive in quick succession.
        if (m == EYE_CANDY) return 0f;
        return 0f;
    }

    public static float wordEntranceScale(int mode, boolean backing) {
        int m = clampMode(mode);
        if (m == EYE_CANDY) return backing ? 0.004f : 0.008f;
        return m >= DRAMATIC ? 0.01f : 0f;
    }

    public static float wordEntranceBlurDp(int mode, boolean backing) {
        int m = clampMode(mode);
        // The staged token should read like the current word's unsung letters, with only a
        // hint of depth to say "next" rather than a visibly separate fuzzy layer.
        if (m == EYE_CANDY) return backing ? 0.6f : 0.9f;
        return m >= DRAMATIC ? 1.2f : 0f;
    }

    public static float glowMultiplier(int mode) {
        int m = clampMode(mode);
        if (m == EYE_CANDY) return 1.35f;
        if (m == DRAMATIC) return 1.3f;
        return 0.9f;
    }

    /** Per-letter rise amplitude: Directed is a far more visible lift than Subtle. */
    public static float riseScale(int mode) {
        int m = clampMode(mode);
        if (m == DRAMATIC) return 1.75f;
        return 1f;
    }

    /** Spring exaggeration on the lead token. */
    public static float springScale(int mode) {
        int m = clampMode(mode);
        if (m == DRAMATIC) return 1.5f;
        if (m == SUBTLE) return 0.55f;
        return 1f;
    }

    public static float breathingScale(int mode, boolean active, boolean playing, boolean still,
                                int ms, int lineStart, int lineEnd, float sungChars) {
        if (!enabled(mode) || !active || !playing || still) return 1f;
        float span = Math.max(1f, lineEnd - lineStart);
        float progress = clamp01((ms - lineStart) / span);
        float cycles = mode >= DRAMATIC ? 1.9f : 1.35f;
        float phase = (float) (Math.PI * 2f * (progress * cycles + sungChars * 0.015f));
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase);
        float depth = mode >= DRAMATIC ? 0.018f : 0.012f;
        return 1f + depth * pulse;
    }

    public static int trailDurationMs(int mode) {
        int m = clampMode(mode);
        if (m <= OFF) return 0;
        return m >= DRAMATIC ? TRAIL_MS_DRAMATIC : TRAIL_MS_SUBTLE;
    }

    public static float wordTrailIntensity(int mode, int nowMs, int sylEndMs, int sylDurMs,
                                    int glowMinMs) {
        int tail = trailDurationMs(mode);
        if (tail <= 0 || nowMs <= sylEndMs || nowMs >= sylEndMs + tail) return 0f;
        float u = clamp01((nowMs - sylEndMs) / (float) tail);
        float decay = (1f - u) * (1f - u);
        float base = mode == EYE_CANDY ? 0.58f : mode >= DRAMATIC ? 0.5f : 0.22f;
        float held = sylDurMs <= glowMinMs ? 0f
                : clamp01((sylDurMs - glowMinMs) / (float) Math.max(1, glowMinMs));
        float heldBoost = mode == EYE_CANDY ? 0.48f : mode >= DRAMATIC ? 0.4f : 0.16f;
        return (base + heldBoost * held) * decay;
    }

    public static float glowWidthScale(int mode, int sylDurMs, int glowMinMs, float glow) {
        if (!enabled(mode) || glow <= 0f) return 1f;
        if (sylDurMs <= glowMinMs) return 1f;
        float held = clamp01((sylDurMs - glowMinMs) / (float) Math.max(1, glowMinMs));
        float max = mode == EYE_CANDY ? 1.7f : mode >= DRAMATIC ? 1.55f : 1.18f;
        return 1f + (max - 1f) * held * clamp01(glow);
    }

    public static float translationFade(int mode, boolean playing, boolean still, long elapsedMs) {
        if (!enabled(mode) || still || !playing) return 1f;
        if (elapsedMs <= 0L) return 0f;
        int span = mode == EYE_CANDY ? TRANS_MS_EYE_CANDY
                : mode >= DRAMATIC ? TRANS_MS_DRAMATIC : TRANS_MS_SUBTLE;
        return clamp01(elapsedMs / (float) span);
    }

    public static float translationLiftDp(int mode, float fade) {
        if (!enabled(mode)) return 0f;
        float max = mode == EYE_CANDY ? 2f : mode >= DRAMATIC ? 6f : 2.5f;
        float t = 1f - clamp01(fade);
        return max * t * t;
    }

    public static boolean translationNeedsFrame(int mode, boolean playing, boolean still,
                                         long startedAt, long now) {
        if (!enabled(mode) || still || !playing || startedAt <= 0L || now <= startedAt) return false;
        int span = mode == EYE_CANDY ? TRANS_MS_EYE_CANDY
                : mode >= DRAMATIC ? TRANS_MS_DRAMATIC : TRANS_MS_SUBTLE;
        return now - startedAt < span;
    }

    public static boolean suppressLineBlur(int mode) {
        return eyeCandy(mode);
    }

    public static boolean hideBackingUntilStart(int mode) {
        return eyeCandy(mode);
    }

    public static int visibleThrough(int mode, int indexAtMs, int total) {
        return eyeCandy(mode) ? indexAtMs : total - 1;
    }

    public static boolean interludeTakeover(int mode) {
        return eyeCandy(mode);
    }

    public static boolean interludeDelayed(int mode) {
        return eyeCandy(mode);
    }

    public static boolean interludePreview(int mode) {
        return !eyeCandy(mode);
    }

    public static float interludeFaceScale(int mode) {
        return eyeCandy(mode) ? 1.18f : 1.0f;
    }

    public static boolean interludeFollowsLyrics(int mode) {
        return clampMode(mode) != EYE_CANDY;
    }

    public static boolean translationReveal(int mode) {
        return eyeCandy(mode);
    }

    public static int wordTailMs(int mode, int defaultMinMs) {
        if (!enabled(mode)) return defaultMinMs;
        int tail = LIFT_HOLD_MS + LIFT_RETURN_MS;
        if (eyeCandy(mode)) tail = Math.max(tail, EYE_WORD_FLY_MS);
        return tail;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
