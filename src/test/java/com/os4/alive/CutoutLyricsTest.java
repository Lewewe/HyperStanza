package com.os4.alive;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CutoutLyricsTest {
    @Test public void lettersFollowTheirSyllable() {
        int[] start = {0, 1000}, end = {600, 2000}, chars = {4, 8};
        assertEquals(0, CutoutLyrics.charTime(0, 8, 0, 2000, start, end, chars));
        assertEquals(300, CutoutLyrics.charTime(2, 8, 0, 2000, start, end, chars));
        assertEquals(1000, CutoutLyrics.charTime(4, 8, 0, 2000, start, end, chars));
        assertEquals(2000, CutoutLyrics.charTime(9, 10, 0, 2000, start, end, chars));
    }

    @Test public void longLinesAreCutBetweenWords() {
        org.junit.Assert.assertArrayEquals(new int[]{0}, CutoutLyrics.parts("short line", 32));
        org.junit.Assert.assertArrayEquals(new int[]{0, 24},
                CutoutLyrics.parts("But it's nothing scary, nothing to be afraid", 32));
        org.junit.Assert.assertArrayEquals(new int[]{0, 8}, CutoutLyrics.parts("aaaaaaa bbbbbbb", 8));
        org.junit.Assert.assertArrayEquals(new int[]{0}, CutoutLyrics.parts("aaaaaaaaaaaaaaaa", 8));
        assertEquals(2, CutoutLyrics.parts("\u5b57\u5b57\u5b57\u5b57\u5b57\u5b57\u5b57\u5b57\u5b57\u5b57", 16).length);
    }

    @Test public void holdFollowsTheSyllable() {
        int[] start = {0, 1000}, end = {600, 2500}, chars = {4, 8};
        assertEquals(600, CutoutLyrics.holdMs(3, start, end, chars));
        assertEquals(1500, CutoutLyrics.holdMs(4, start, end, chars));
        assertEquals(0, CutoutLyrics.holdMs(0, null, null, null));
    }

    @Test public void paperHoldsThenJumps() {
        assertEquals(CutoutLyrics.jitter(1000, 3, 0), CutoutLyrics.jitter(1124, 3, 0), 0f);
        org.junit.Assert.assertNotEquals(CutoutLyrics.jitter(1000, 3, 0), CutoutLyrics.jitter(1125, 3, 0), 0f);
        for (int i = 0; i < 200; i++) org.junit.Assert.assertTrue(Math.abs(CutoutLyrics.jitter(i * 125, i, 1)) <= 1f);
    }

    @Test public void longWordsBreakAtHyphens() {
        String[] text = {"l", "a", "-", "l", "a"};
        float[] widths = {10, 10, 10, 10, 10};
        assertEquals(3, CutoutLyrics.breakAt(text, widths, 45));
        assertEquals(2, CutoutLyrics.breakAt(text, widths, 25));
        assertEquals(1, CutoutLyrics.breakAt(text, widths, 5));
    }

    @Test public void lineTimingStaggersBriefly() {
        assertEquals(5000, CutoutLyrics.charTime(0, 10, 5000, 9000, null, null, null));
        assertEquals(5450, CutoutLyrics.charTime(5, 10, 5000, 9000, null, null, null));
    }
}
