package app.dimawake;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Settings screen: service status, dimmed brightness level and the list of apps. */
public class MainActivity extends Activity {

    private static final class AppEntry {
        final String pkg;
        final String label;
        final Drawable icon;

        AppEntry(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
        }
    }

    private SharedPreferences prefs;
    private Set<String> selected;
    private final List<AppEntry> apps = new ArrayList<>();
    private TextView status;
    private TextView levelLabel;
    private TextView hint;
    private final AppAdapter adapter = new AppAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = Prefs.get(this);
        selected = Prefs.selected(prefs);
        status = findViewById(R.id.status);
        levelLabel = findViewById(R.id.level_label);
        hint = findViewById(R.id.hint);
        findViewById(R.id.open_settings).setOnClickListener(
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        SeekBar level = findViewById(R.id.level);
        level.setProgress(Prefs.level(prefs));
        levelLabel.setText(getString(R.string.level, level.getProgress()));
        level.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                levelLabel.setText(getString(R.string.level, value));
                if (fromUser) previewBrightness(value / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                previewBrightness(bar.getProgress() / 100f);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                previewBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
                prefs.edit().putInt(Prefs.KEY_LEVEL, bar.getProgress()).apply();
            }
        });

        ListView list = findViewById(R.id.list);
        list.setEmptyView(findViewById(R.id.empty));
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> toggle(apps.get(position)));

        loadApps();
        requestNotificationPermission();
    }

    /** The status bar icon (effect active) needs this permission since Android 13. */
    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText(isServiceEnabled() ? R.string.status_on : R.string.status_off);
        int timeoutMs = Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_OFF_TIMEOUT, 60_000);
        hint.setText(getString(R.string.hint, formatDuration(timeoutMs)));
    }

    private static String formatDuration(int ms) {
        int s = ms / 1000;
        if (s < 60) return s + " s";
        if (s % 60 == 0) return (s / 60) + " min";
        return (s / 60) + " min " + (s % 60) + " s";
    }

    /** While dragging the slider, show the chosen level on this screen. */
    private void previewBrightness(float value) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = value;
        getWindow().setAttributes(lp);
    }

    private boolean isServiceEnabled() {
        AccessibilityManager am = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo info :
                am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)) return true;
        }
        return false;
    }

    private void toggle(AppEntry app) {
        if (!selected.remove(app.pkg)) selected.add(app.pkg);
        prefs.edit().putStringSet(Prefs.KEY_APPS, new HashSet<>(selected)).apply();
        adapter.notifyDataSetChanged();
    }

    /** Loads launchable apps off the UI thread; selected apps are listed first. */
    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Set<String> seen = new HashSet<>();
            List<AppEntry> result = new ArrayList<>();
            for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                result.add(new AppEntry(pkg, ri.loadLabel(pm).toString(), ri.loadIcon(pm)));
            }
            Collator collator = Collator.getInstance();
            result.sort((a, b) -> {
                boolean sa = selected.contains(a.pkg);
                boolean sb = selected.contains(b.pkg);
                if (sa != sb) return sa ? -1 : 1;
                return collator.compare(a.label, b.label);
            });
            runOnUiThread(() -> {
                apps.clear();
                apps.addAll(result);
                adapter.notifyDataSetChanged();
            });
        }).start();
    }

    private final class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return apps.size();
        }

        @Override
        public Object getItem(int position) {
            return apps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View view, ViewGroup parent) {
            if (view == null) {
                view = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_app, parent, false);
            }
            AppEntry app = apps.get(position);
            ((ImageView) view.findViewById(R.id.icon)).setImageDrawable(app.icon);
            ((TextView) view.findViewById(R.id.label)).setText(app.label);
            ((CheckBox) view.findViewById(R.id.check)).setChecked(selected.contains(app.pkg));
            return view;
        }
    }
}
