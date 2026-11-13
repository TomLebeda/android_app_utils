package app.dimawake;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Selected package names and the dimmed brightness level (0-100 %). */
final class Prefs {
    static final String KEY_APPS = "apps";
    static final String KEY_LEVEL = "level";
    static final int DEFAULT_LEVEL = 10;

    private Prefs() {}

    static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Returns a mutable copy (the set returned by SharedPreferences must not be modified). */
    static Set<String> selected(SharedPreferences prefs) {
        return new HashSet<>(prefs.getStringSet(KEY_APPS, Collections.emptySet()));
    }

    static int level(SharedPreferences prefs) {
        return prefs.getInt(KEY_LEVEL, DEFAULT_LEVEL);
    }
}
