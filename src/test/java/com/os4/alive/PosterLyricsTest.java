package com.os4.alive;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class PosterLyricsTest {
    @Test public void unitsAreWordsAndSingleCjkCharacters() {
        List<Integer> at = new ArrayList<>();
        assertArrayEquals(new String[]{"a", "踊", "ら", "Beat", "投"},
                PosterLyrics.units("a 踊らBeat投", at));
        assertEquals(List.of(0, 2, 3, 4, 8), at);
    }

    @Test public void halvesKeepSomethingOnEachSide() {
        assertEquals(1, PosterLyrics.half(new String[]{"a", "b"}));
        assertEquals(3, PosterLyrics.half(new String[]{"踊", "ら", "に", "ゃ", "損", "で"}));
        assertEquals(1, PosterLyrics.half(new String[]{"extraordinary", "a", "b"}));
    }

    @Test public void shortLinesRunFaster() {
        assertEquals(.5f, PosterLyrics.pace(2000), 1e-4f);
        assertEquals(.95f, PosterLyrics.pace(5000), 1e-4f);
        assertEquals(1.4f, PosterLyrics.pace(9000), 1e-4f);
    }

    @Test public void everyRollGivesALayoutTheLineCanTake() {
        for (int roll = 0; roll < 8; roll++) {
            assertEquals(false, PosterLyrics.pick(roll, 20, 5, false, false) == PosterLyrics.RING);
            assertEquals(false, PosterLyrics.pick(roll, 20, 5, false, true) == PosterLyrics.COLUMNS);
            assertEquals(false, PosterLyrics.pick(roll, 4, 1, true, true) == PosterLyrics.HERO);
        }
        assertEquals(PosterLyrics.COLUMNS, PosterLyrics.pick(6, 20, 10, true, true));
    }
}
