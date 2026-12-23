// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
package com.os4.alive;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Rebuilds the picture of a letter out of cut paper: thins it to a skeleton, walks the skeleton, and
 * lays a fat flat-ended slab along every straight run and a solid bowl over every bend. Works for any
 * script, since it only looks at pixels.
 */
final class ShapeLetters {
    /** Clockwise from north, as the thinning rules expect. */
    private static final int[][] RING = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};
    private static final int[][] STEPS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    /**
     * The blocks as outlines {x, y, x, y, ...} in grid cells, biggest first. A later block is meant to
     * be trimmed back from the earlier ones, so they sit side by side with a slit between.
     */
    static List<float[]> shapes(boolean[][] ink, long seed) {
        int rows = ink.length, columns = ink[0].length, area = 0, spine = 0;
        boolean[][] on = new boolean[rows][];
        for (int y = 0; y < rows; y++) {
            on[y] = ink[y].clone();
            for (boolean cell : on[y]) if (cell) area++;
        }
        thin(on);
        for (boolean[] row : on) for (boolean cell : row) if (cell) spine++;
        float width = Math.max(4.6f, Math.min(12.5f, area / (float) Math.max(1, spine) * 1.3f));
        Random random = new Random(seed);
        List<float[]> blocks = new ArrayList<>();
        for (List<float[]> path : trace(on)) {
            if (length(path, 0) <= width * .7f) {
                // A dot of its own becomes a half disc; a stub off another stroke is noise.
                float[] p = path.get(path.size() / 2);
                if (!touchesAnother(on, path)) blocks.add(dome(p[0], p[1], width * .8f, random));
                continue;
            }
            for (List<float[]> part : cut(smooth(path), width * 4.5f)) {
                if (part.size() >= 2 && length(part, 0) > width * .7f) blocks.add(shape(part, width, random));
            }
        }
        java.util.Collections.sort(blocks, (one, two) -> Float.compare(area(two), area(one)));
        return fitted(blocks, columns, rows);
    }

    /**
     * Where one stroke of a letter should be slit from the next: {x, y, direction x, direction y,
     * half the slit's length}, in grid cells. For characters too dense to rebuild from blocks.
     */
    static List<float[]> joints(boolean[][] ink) {
        int rows = ink.length, columns = ink[0].length, area = 0, spine = 0;
        boolean[][] on = new boolean[rows][];
        for (int y = 0; y < rows; y++) {
            on[y] = ink[y].clone();
            for (boolean cell : on[y]) if (cell) area++;
        }
        thin(on);
        for (boolean[] row : on) for (boolean cell : row) if (cell) spine++;
        float width = Math.max(3f, Math.min(12f, area / (float) Math.max(1, spine)));
        boolean[][] walked = new boolean[rows][columns];
        List<float[]> out = new ArrayList<>();
        for (List<float[]> path : trace(on)) {
            if (length(path, 0) > width * 2.2f) {
                // Where it branches off, or runs into, a stroke already walked: a little way along.
                boolean from = near(walked, path.get(0)), into = near(walked, path.get(path.size() - 1));
                List<float[]> line = smooth(path);
                if (from) mark(out, line, width);
                if (into) {
                    List<float[]> back = new ArrayList<>(line);
                    java.util.Collections.reverse(back);
                    mark(out, back, width);
                }
                List<List<float[]>> parts = cut(line, width * 5f);
                for (int i = 1; i < parts.size(); i++) out.add(joint(parts.get(i), 0, width));
            }
            for (float[] p : path) walked[(int) p[1]][(int) p[0]] = true;
        }
        return out;
    }

    private static boolean near(boolean[][] walked, float[] p) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) if (at(walked, (int) p[0] + x, (int) p[1] + y)) return true;
        }
        return false;
    }

    private static void mark(List<float[]> out, List<float[]> line, float width) {
        float run = 0f;
        for (int i = 1; i < line.size(); i++) {
            run += distance(line.get(i - 1), line.get(i));
            if (run >= width * .85f) {
                out.add(joint(line, i, width));
                return;
            }
        }
    }

    private static float[] joint(List<float[]> line, int i, float width) {
        float[] a = line.get(Math.max(0, i - 2)), b = line.get(Math.min(line.size() - 1, i + 3));
        return new float[]{line.get(i)[0], line.get(i)[1], b[0] - a[0], b[1] - a[1], width * .8f};
    }

    private static float area(float[] p) {
        float sum = 0f;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) sum += p[j] * p[i + 1] - p[i] * p[j + 1];
        return Math.abs(sum) * .5f;
    }

    /** Drops the blocks that would mostly hide under bigger ones. */
    private static List<float[]> fitted(List<float[]> blocks, int columns, int rows) {
        boolean[][] used = new boolean[rows][columns];
        List<float[]> out = new ArrayList<>();
        for (float[] b : blocks) {
            List<int[]> cells = new ArrayList<>();
            int taken = 0;
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < columns; x++) {
                    if (!inside(b, x + .5f, y + .5f)) continue;
                    cells.add(new int[]{x, y});
                    if (used[y][x]) taken++;
                }
            }
            if (taken * 2 > cells.size()) continue;
            for (int[] c : cells) used[c[1]][c[0]] = true;
            out.add(b);
        }
        return out;
    }

    private static boolean inside(float[] p, float x, float y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
            if (p[i + 1] > y != p[j + 1] > y
                    && x < (p[j] - p[i]) * (y - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
        }
        return in;
    }

    private static boolean touchesAnother(boolean[][] on, List<float[]> path) {
        int cells = 0;
        for (float[] p : path) {
            for (int[] s : STEPS) {
                int x = (int) p[0] + s[0], y = (int) p[1] + s[1];
                if (!at(on, x, y)) continue;
                boolean own = false;
                for (float[] q : path) own |= (int) q[0] == x && (int) q[1] == y;
                if (!own) cells++;
            }
        }
        return cells > 0;
    }

    private static float[] dome(float x, float y, float r, Random random) {
        float[] out = new float[26];
        double turn = random.nextInt(4) * Math.PI / 2;
        for (int i = 0; i < 13; i++) {
            double a = turn + Math.PI * i / 12;
            out[i * 2] = x + (float) Math.cos(a) * r;
            out[i * 2 + 1] = y + (float) Math.sin(a) * r;
        }
        return out;
    }

    /** How far the stroke bows away from the straight line between its ends. */
    private static float bow(float[] a, float[] b, float[] p) {
        float d = Math.max(.001f, distance(a, b));
        return ((b[0] - a[0]) * (a[1] - p[1]) - (a[0] - p[0]) * (b[1] - a[1])) / d;
    }

    private static float[] shape(List<float[]> q, float width, Random random) {
        float[] a = q.get(0), b = q.get(q.size() - 1);
        float span = distance(a, b), most = 0f;
        for (float[] p : q) most = Math.max(most, Math.abs(bow(a, b, p)));
        if (most < width * .45f || span < width * .8f) {
            // A slab: flat ends run a little long and askew, one side sometimes wider than the other.
            float length = Math.max(.001f, span);
            float ux = (b[0] - a[0]) / length, uy = (b[1] - a[1]) / length, nx = -uy, ny = ux;
            float e = width * .3f;
            float ax = a[0] - ux * e, ay = a[1] - uy * e, bx = b[0] + ux * e, by = b[1] + uy * e;
            int taper = random.nextInt(4);
            float wa = width * .5f * (taper == 1 ? 1.15f : taper == 2 ? .85f : 1f);
            float wb = width * .5f * (taper == 1 ? .85f : taper == 2 ? 1.15f : 1f);
            float ja = (random.nextFloat() - .5f) * width * .25f, jb = (random.nextFloat() - .5f) * width * .25f;
            return new float[]{ax + nx * wa + ux * ja, ay + ny * wa + uy * ja,
                    bx + nx * wb + ux * jb, by + ny * wb + uy * jb,
                    bx - nx * wb - ux * jb, by - ny * wb - uy * jb,
                    ax - nx * wa - ux * ja, ay - ny * wa - uy * ja};
        }
        // A bend becomes a solid bowl: the outer side of the curve, closed straight across.
        int n = q.size(), mid = n / 2;
        float[] plus = side(q, mid, width * .5f), minus = side(q, mid, -width * .5f);
        float half = Math.abs(bow(a, b, plus)) > Math.abs(bow(a, b, minus)) ? width * .5f : -width * .5f;
        float[] out = new float[n * 2 + 4];
        for (int i = 0; i < n; i++) {
            float[] p = side(q, i, half);
            out[i * 2] = p[0];
            out[i * 2 + 1] = p[1];
        }
        float[] end = side(q, n - 1, -half), start = side(q, 0, -half);
        out[n * 2] = end[0];
        out[n * 2 + 1] = end[1];
        out[n * 2 + 2] = start[0];
        out[n * 2 + 3] = start[1];
        return out;
    }

    private static float[] side(List<float[]> q, int i, float half) {
        float[] a = q.get(Math.max(0, i - 2)), b = q.get(Math.min(q.size() - 1, i + 2)), p = q.get(i);
        float d = Math.max(.001f, distance(a, b));
        return new float[]{p[0] - (b[1] - a[1]) / d * half, p[1] + (b[0] - a[0]) / d * half};
    }

    private static boolean at(boolean[][] on, int x, int y) {
        return y >= 0 && y < on.length && x >= 0 && x < on[0].length && on[y][x];
    }

    /** Zhang-Suen thinning, in place. */
    private static void thin(boolean[][] on) {
        boolean changed = true;
        boolean[] p = new boolean[8];
        List<int[]> kill = new ArrayList<>();
        while (changed) {
            changed = false;
            for (int step = 0; step < 2; step++) {
                kill.clear();
                for (int y = 0; y < on.length; y++) {
                    for (int x = 0; x < on[0].length; x++) {
                        if (!on[y][x]) continue;
                        int near = 0, turns = 0;
                        for (int i = 0; i < 8; i++) {
                            p[i] = at(on, x + RING[i][0], y + RING[i][1]);
                            if (p[i]) near++;
                        }
                        for (int i = 0; i < 8; i++) if (!p[i] && p[(i + 1) % 8]) turns++;
                        if (near < 2 || near > 6 || turns != 1) continue;
                        if (step == 0 && (p[0] && p[2] && p[4] || p[2] && p[4] && p[6])) continue;
                        if (step == 1 && (p[0] && p[2] && p[6] || p[0] && p[4] && p[6])) continue;
                        kill.add(new int[]{x, y});
                    }
                }
                for (int[] k : kill) on[k[1]][k[0]] = false;
                changed |= !kill.isEmpty();
            }
        }
    }

    /** Walks the skeleton, loose ends first, carrying straight on where strokes cross. */
    private static List<List<float[]>> trace(boolean[][] on) {
        boolean[][] seen = new boolean[on.length][on[0].length];
        List<List<float[]>> out = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < on.length; y++) {
                for (int x = 0; x < on[0].length; x++) {
                    if (!on[y][x] || seen[y][x]) continue;
                    int near = 0;
                    for (int[] s : STEPS) if (at(on, x + s[0], y + s[1])) near++;
                    if (pass == 0 && near != 1) continue;
                    List<float[]> path = new ArrayList<>();
                    for (int[] s : STEPS) {
                        if (at(on, x + s[0], y + s[1]) && seen[y + s[1]][x + s[0]]) {
                            path.add(new float[]{x + s[0] + .5f, y + s[1] + .5f});
                            break;
                        }
                    }
                    int cx = x, cy = y, dx = 0, dy = 0;
                    while (true) {
                        seen[cy][cx] = true;
                        path.add(new float[]{cx + .5f, cy + .5f});
                        int[] next = null;
                        for (int[] s : STEPS) {
                            if (!at(on, cx + s[0], cy + s[1]) || seen[cy + s[1]][cx + s[0]]) continue;
                            if (next == null || s[0] * dx + s[1] * dy > next[0] * dx + next[1] * dy) next = s;
                        }
                        if (next == null) break;
                        dx = next[0];
                        dy = next[1];
                        cx += dx;
                        cy += dy;
                    }
                    out.add(path);
                }
            }
        }
        return out;
    }

    private static List<float[]> smooth(List<float[]> p) {
        for (int pass = 0; pass < 8; pass++) {
            List<float[]> q = new ArrayList<>();
            q.add(p.get(0));
            for (int i = 1; i + 1 < p.size(); i++) {
                q.add(new float[]{(p.get(i - 1)[0] + 2 * p.get(i)[0] + p.get(i + 1)[0]) / 4f,
                        (p.get(i - 1)[1] + 2 * p.get(i)[1] + p.get(i + 1)[1]) / 4f});
            }
            q.add(p.get(p.size() - 1));
            p = q;
        }
        return p;
    }

    private static float distance(float[] a, float[] b) {
        return (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
    }

    private static float length(List<float[]> p, int from) {
        float sum = 0f;
        for (int i = from; i + 1 < p.size(); i++) sum += distance(p.get(i), p.get(i + 1));
        return sum;
    }

    /** Splits a stroke at sharp corners, after half a circle, and when it has run too long. */
    private static List<List<float[]>> cut(List<float[]> p, float most) {
        List<List<float[]>> out = new ArrayList<>();
        List<float[]> part = new ArrayList<>();
        part.add(p.get(0));
        float run = 0f;
        double turned = 0, heading = Double.NaN;
        for (int i = 1; i < p.size(); i++) {
            part.add(p.get(i));
            run += distance(p.get(i - 1), p.get(i));
            if (i >= 3) {
                double now = Math.atan2(p.get(i)[1] - p.get(i - 3)[1], p.get(i)[0] - p.get(i - 3)[0]);
                if (!Double.isNaN(heading)) turned += Math.IEEEremainder(now - heading, 2 * Math.PI);
                heading = now;
            }
            boolean corner = false;
            if (i >= 3 && i < p.size() - 3 && run > 4f) {
                float ax = p.get(i)[0] - p.get(i - 3)[0], ay = p.get(i)[1] - p.get(i - 3)[1];
                float bx = p.get(i + 3)[0] - p.get(i)[0], by = p.get(i + 3)[1] - p.get(i)[1];
                corner = Math.abs(Math.atan2(ax * by - ay * bx, ax * bx + ay * by)) > Math.toRadians(48);
            }
            if ((corner || run >= most || Math.abs(turned) > Math.toRadians(170)) && length(p, i) > 5f) {
                out.add(part);
                part = new ArrayList<>();
                part.add(p.get(i));
                run = 0f;
                turned = 0;
            }
        }
        out.add(part);
        return out;
    }

}
