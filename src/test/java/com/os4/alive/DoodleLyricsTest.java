package com.os4.alive;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DoodleLyricsTest {
    @Test public void everyRowGetsSomething() {
        assertArrayEquals(new int[]{2, 4}, DoodleLyrics.split(new int[]{2, 2, 2, 2}, 2));
        assertArrayEquals(new int[]{1, 2, 3}, DoodleLyrics.split(new int[]{20, 1, 1}, 3));
        assertArrayEquals(new int[]{1}, DoodleLyrics.split(new int[]{5}, 4));
    }

    @Test public void onlyShortCjkIsWrittenDownwards() {
        assertEquals(DoodleLyrics.HUGE, DoodleLyrics.pick(2, 8, false));
        assertEquals(DoodleLyrics.HUGE, DoodleLyrics.pick(4, 20, true));
        assertEquals(DoodleLyrics.COLUMN, DoodleLyrics.pick(2, 8, true));
    }

    @Test public void everyRollHasAStyle() {
        for (int roll = 0; roll < DoodleLyrics.STYLES; roll++) {
            DoodleLyrics.pick(roll, 8, true);
            DoodleLyrics.pick(roll, 30, false);
        }
        assertEquals(DoodleLyrics.WALL, DoodleLyrics.pick(8, 30, false));
    }

    @Test public void shapesFollowTheStrokesAndStayOnTheGrid() {
        boolean[][] ink = new boolean[64][64];
        for (int i = 6; i < 58; i++) {
            for (int w = 28; w < 36; w++) ink[i][w] = ink[w][i] = true;   // a plus
        }
        for (int y = 4; y < 10; y++) for (int x = 50; x < 56; x++) ink[y][x] = true;   // and a dot
        java.util.List<float[]> shapes = ShapeLetters.shapes(ink, 1);
        org.junit.Assert.assertTrue(shapes.size() >= 2);
        for (float[] s : shapes) {
            for (float v : s) org.junit.Assert.assertTrue(v >= -10f && v <= 74f);
        }
        assertEquals(0, ShapeLetters.shapes(new boolean[64][64], 1).size());
    }

    @Test public void onlyChineseCharactersAreDense() {
        org.junit.Assert.assertTrue(DoodleLyrics.dense("\u7a7a"));
        org.junit.Assert.assertFalse(DoodleLyrics.dense("\u3061"));
        org.junit.Assert.assertFalse(DoodleLyrics.dense("Tiny"));
    }

    @Test public void aBranchingStrokeGetsASlit() {
        boolean[][] ink = new boolean[64][64];
        for (int i = 6; i < 58; i++) {
            for (int w = 28; w < 34; w++) ink[i][w] = ink[w][i] = true;
        }
        java.util.List<float[]> joints = ShapeLetters.joints(ink);
        org.junit.Assert.assertFalse(joints.isEmpty());
        for (float[] j : joints) org.junit.Assert.assertTrue(j[0] > 0 && j[0] < 64 && j[1] > 0 && j[1] < 64);
    }
}
