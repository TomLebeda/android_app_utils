package app.rotatesome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Stores the set of package names that should auto-rotate. */
final class Prefs {
    static final String KEY_APPS = "apps";

    private Prefs() {}

    static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Returns a mutable copy (the set returned by SharedPreferences must not be modified). */
    static Set<String> selected(SharedPreferences prefs) {
        return new HashSet<>(prefs.getStringSet(KEY_APPS, Collections.emptySet()));
    }
}
