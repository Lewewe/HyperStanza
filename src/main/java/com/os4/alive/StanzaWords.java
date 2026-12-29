// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 GeMugi
package com.os4.alive;

import com.os4.musiccover.aliveapi.AliveLyricLine;

import java.util.ArrayList;
import java.util.List;

/** Words of a lyric line and when each starts, shared by the Brush, Neon and Kinetic styles. */
final class StanzaWords {
    /** Line timing in the lyric-video styles: how long it takes in and out. */
    static final int IN_MS = 320, OUT_MS = 480;

    final String[] words;
    final int[] at;

    private StanzaWords(String[] words, int[] at) {
        this.words = words;
        this.at = at;
    }

    /**
     * Words (CJK as single characters) with their start. Word-timed lyrics use the syllable that
     * holds the word's first character; line-timed ones spread the words over 70% of the line.
     */
    static StanzaWords of(AliveLyricLine line) {
        List<Integer> offsets = new ArrayList<>();
        String text = line.aliveText();
        String[] words = PosterLyrics.units(text, offsets);
        int[] at = new int[words.length];
        int start = line.aliveStart();
        int span = Math.max(600, line.aliveEnd() - start);
        int[] sylStart = line.aliveHasWords() ? line.aliveSylStart() : null;
        int[] charEnd = line.aliveHasWords() ? line.aliveCharEnd() : null;
        for (int i = 0; i < words.length; i++) {
            int t = start + (int) ((long) i * span / Math.max(1, words.length) * 7 / 10);
            if (sylStart != null && charEnd != null) {
                int c = offsets.get(i);
                for (int s = 0; s < Math.min(sylStart.length, charEnd.length); s++) {
                    if (charEnd[s] > c) {
                        t = sylStart[s];
                        break;
                    }
                }
            }
            at[i] = Math.max(start, t);
        }
        return new StanzaWords(words, at);
    }

    /** Lines stay at least 1.5 s; they leave before the next one comes, never sooner than IN_MS. */
    static int exit(List<? extends AliveLyricLine> lines, int index) {
        AliveLyricLine line = lines.get(index);
        int start = line.aliveStart();
        int end = Math.max(line.aliveEnd(), start + 1500);
        long next = index + 1 < lines.size() ? lines.get(index + 1).aliveStart() : Long.MAX_VALUE;
        return (int) Math.max(start + IN_MS, Math.min(end + 700L, next - OUT_MS));
    }

    /** A steady 0..1 value for a key and a time step: the "boil" of hand-drawn type. */
    static float hash(long step, int key) {
        long h = step * 0x9E3779B97F4A7C15L + key * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        return ((h ^ (h >>> 29)) >>> 40 & 0xFFFFFF) / (float) 0x1000000;
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
