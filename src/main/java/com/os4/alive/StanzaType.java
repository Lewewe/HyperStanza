// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 GeMugi
package com.os4.alive;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;

import java.util.HashMap;

/**
 * The bundled display fonts used by the Brush, Neon and Kinetic styles (all SIL OFL 1.1, see
 * assets/fonts/OFL.txt). They are read from this extension's own APK, since the renderers run in
 * SystemUI; any character a font lacks (CJK, emoji) falls back to the system sans-serif.
 */
final class StanzaType {
    static final String BRUSH = "SedgwickAveDisplay-Regular.ttf";
    static final String KINETIC = "InterDisplay-Black-subset.otf";
    /** Neon tube faces first, then the thin line faces. */
    static final String[] NEON = {
            "PirataOne-Regular.ttf", "TiltNeon-Regular.ttf", "Sacramento-Regular.ttf",
            "MrDafoe-Regular.ttf", "Monoton-Regular.ttf",
            "Anton-Regular.ttf", "BungeeHairline-Regular.ttf", "Audiowide-Regular.ttf"};
    static final int NEON_TUBES = 5;

    private static final HashMap<String, Typeface> CACHE = new HashMap<>();
    private static Context assets;
    private static boolean assetsTried;

    private StanzaType() {
    }

    /** The font, or fallback when the APK or the file cannot be read. */
    static synchronized Typeface get(Context context, String file, Typeface fallback) {
        if (CACHE.containsKey(file)) {
            Typeface cached = CACHE.get(file);
            return cached != null ? cached : fallback;
        }
        Typeface face = null;
        try {
            Context own = own(context);
            if (own != null) {
                Font font = new Font.Builder(own.getAssets(), "fonts/" + file).build();
                face = new Typeface.CustomFallbackBuilder(new FontFamily.Builder(font).build())
                        .setSystemFallback("sans-serif").build();
            }
        } catch (Throwable unavailable) {
            face = null;
        }
        CACHE.put(file, face);
        return face != null ? face : fallback;
    }

    private static Context own(Context context) {
        if (assetsTried) return assets;
        assetsTried = true;
        if (context == null) return null;
        try {
            assets = context.getPackageName().equals("com.puhboo.hyperstanza") ? context
                    : context.createPackageContext("com.puhboo.hyperstanza", 0);
        } catch (Throwable unavailable) {
            assets = null;
        }
        return assets;
    }
}
