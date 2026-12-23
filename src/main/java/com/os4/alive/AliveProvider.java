// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperMusicCover-Enhanced, https://github.com/Lewewe/HyperMusicCover-Enhanced)
package com.os4.alive;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import java.util.ArrayList;

/** Settings and schema for the alive-lyrics extension; the host controls them over this bridge. */
public final class AliveProvider extends ContentProvider {
    public static final Uri URI = Uri.parse("content://com.puhboo.hyperstanza.bridge");
    private static final String[] HOSTS = {
            "com.yzc26623.HyperMusicCoverEnhanced", "top.yzc26623.HMCEnhanced"
    };
    private SharedPreferences prefs;

    @Override public boolean onCreate() {
        prefs = getContext().getSharedPreferences("alive", 0);
        return true;
    }

    private boolean caller(String target) {
        String[] names = getContext().getPackageManager().getPackagesForUid(Binder.getCallingUid());
        if (names != null) for (String name : names) if (target.equals(name)) return true;
        return false;
    }

    private boolean host() {
        for (String host : HOSTS) {
            if (caller(host)) return true;
        }
        return false;
    }

    private int mode() {
        return Math.max(0, Math.min(AliveLyricsEffects.DOODLE, prefs.getInt("mode", 0)));
    }

    private Bundle state() {
        Bundle out = new Bundle();
        out.putBoolean("installed", true);
        out.putBoolean("enabled", mode() > 0);
        out.putString("version", BuildConfig.VERSION_NAME);
        out.putInt("mode", mode());
        out.putInt("aliveFx", mode());
        out.putBoolean("hostBlocked", prefs.getBoolean("hostBlocked", false));
        out.putBoolean("setupReady", true);
        out.putBoolean("hookActive", true);
        out.putBoolean("frameworkConnected", true);
        out.putString("scopeState", "ready");
        out.putLong("setupStartedAt", 0L);
        out.putInt("setupVersion", BuildConfig.VERSION_CODE);
        return out;
    }

    private Bundle schema() {
        Context c = getContext();
        ArrayList<String> choices = new ArrayList<>();
        choices.add(c.getString(R.string.schema_mode_off));
        choices.add(c.getString(R.string.schema_mode_subtle));
        choices.add(c.getString(R.string.schema_mode_dramatic));
        choices.add(c.getString(R.string.schema_mode_eye_candy));
        choices.add(c.getString(R.string.schema_mode_metaphor));
        choices.add(c.getString(R.string.schema_mode_cutout));
        choices.add(c.getString(R.string.schema_mode_poster));
        choices.add(c.getString(R.string.schema_mode_doodle));

        Bundle choice = new Bundle();
        choice.putString("type", "choice");
        choice.putString("key", "mode");
        choice.putString("title", c.getString(R.string.schema_mode));
        choice.putString("summary", c.getString(R.string.schema_mode_summary));
        choice.putStringArrayList("choices", choices);

        ArrayList<Bundle> items = new ArrayList<>();
        items.add(choice);
        Bundle group = new Bundle();
        group.putString("title", c.getString(R.string.schema_group));
        group.putParcelableArrayList("items", items);
        ArrayList<Bundle> groups = new ArrayList<>();
        groups.add(group);
        Bundle out = new Bundle();
        out.putParcelableArrayList("groups", groups);
        return out;
    }

    @Override public synchronized Bundle call(String method, String arg, Bundle data) {
        boolean own = Binder.getCallingUid() == Process.myUid();
        int uid = Binder.getCallingUid();
        boolean wake = "wake".equals(method) && (uid == 0 || uid == Process.SHELL_UID);
        boolean host = host();
        if (!own && !host && !wake) throw new SecurityException("Untrusted HyperStanza bridge caller");
        if ("schema".equals(method)) {
            if (!host && !own) throw new SecurityException("Only the host can read the settings page");
            return schema();
        } else if ("configure".equals(method)) {
            if (!host && !own) throw new SecurityException("Only the host can configure HyperStanza");
            if (data != null) {
                if (data.containsKey("mode")) {
                    prefs.edit().putInt("mode", Math.max(0, Math.min(AliveLyricsEffects.DOODLE, data.getInt("mode")))).apply();
                }
                if (data.containsKey("hostBlocked")) {
                    prefs.edit().putBoolean("hostBlocked", data.getBoolean("hostBlocked")).apply();
                }
            }
            getContext().getContentResolver().notifyChange(URI, null);
            return state();
        } else if ("block".equals(method)) {
            if (!host && !own) throw new SecurityException("Only the host can block HyperStanza");
            if (data != null) {
                prefs.edit().putBoolean("hostBlocked", data.getBoolean("hostBlocked")).apply();
                getContext().getContentResolver().notifyChange(URI, null);
            }
            return state();
        } else if ("query".equals(method) || "wake".equals(method)
                || "requestScopes".equals(method) || "prepareRestart".equals(method)) {
            return state();
        }
        return new Bundle();
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
