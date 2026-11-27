package app.dimawake;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Event driven, no polling. While a selected app is in front and the phone is unlocked,
 * a 1x1 invisible overlay window:
 * - keeps the screen on (FLAG_KEEP_SCREEN_ON),
 * - is notified of every touch anywhere (FLAG_WATCH_OUTSIDE_TOUCH, no coordinates),
 * - after the system screen timeout without a touch, overrides the display brightness.
 * The next touch removes the override. The overlay is removed when the screen turns off,
 * so the lock screen keeps its normal timeout.
 */
public class DimService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "DimAwake";
    private static final int DEFAULT_TIMEOUT_MS = 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable dimRunnable = this::dim;
    /** Caches whether "package/class" is a real activity (vs. dialog, IME, system UI). */
    private final Map<String, Boolean> activityCache = new HashMap<>();

    private WindowManager windowManager;
    private KeyguardManager keyguardManager;
    private SharedPreferences prefs;
    private Set<String> selected;
    private Set<String> homePackages = Collections.emptySet();
    private int level;
    private String currentPackage;
    /** Screen is on and not locked. */
    private boolean unlocked;

    private View overlay;
    private WindowManager.LayoutParams params;
    private boolean dimmed;
    private StatusNotification notification;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            unlocked = !Intent.ACTION_SCREEN_OFF.equals(intent.getAction())
                    && !keyguardManager.isKeyguardLocked();
            update();
        }
    };

    @Override
    protected void onServiceConnected() {
        windowManager = getSystemService(WindowManager.class);
        keyguardManager = getSystemService(KeyguardManager.class);
        notification = new StatusNotification(this);
        unlocked = getSystemService(PowerManager.class).isInteractive()
                && !keyguardManager.isKeyguardLocked();

        prefs = Prefs.get(this);
        selected = Prefs.selected(prefs);
        level = Prefs.level(prefs);
        prefs.registerOnSharedPreferenceChangeListener(this);
        homePackages = findHomePackages(getPackageManager());
        Log.d(TAG, "connected, home packages: " + homePackages);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenReceiver, filter);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        CharSequence cls = event.getClassName();
        if (pkg == null || cls == null) return;
        String p = pkg.toString();
        // Home screen events always count (gesture "go home" may not report an activity class).
        // Otherwise ignore keyboards, notification shade, toasts, our own overlay etc.
        boolean accept = homePackages.contains(p) || isActivity(p, cls.toString());
        Log.d(TAG, "window " + p + "/" + cls + (accept ? " -> foreground" : " ignored"));
        if (!accept) return;
        currentPackage = p;
        update();
    }

    private static Set<String> findHomePackages(PackageManager pm) {
        Set<String> result = new HashSet<>();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (ResolveInfo ri : pm.queryIntentActivities(home, 0)) {
            result.add(ri.activityInfo.packageName);
        }
        return result;
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (Prefs.KEY_APPS.equals(key)) {
            selected = Prefs.selected(sp);
            update();
        } else if (Prefs.KEY_LEVEL.equals(key)) {
            level = Prefs.level(sp);
            if (dimmed) dim();
        }
    }

    private boolean isActivity(String pkg, String cls) {
        String key = pkg + '/' + cls;
        Boolean cached = activityCache.get(key);
        if (cached != null) return cached;
        boolean result;
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, cls), 0);
            result = true;
        } catch (PackageManager.NameNotFoundException e) {
            result = false;
        }
        activityCache.put(key, result);
        return result;
    }

    private void update() {
        boolean want = unlocked && currentPackage != null && selected.contains(currentPackage);
        if (want && overlay == null) {
            show();
        } else if (!want && overlay != null) {
            hide();
        }
    }

    @SuppressLint("ClickableViewAccessibility") // invisible 1x1 window, nothing to click
    private void show() {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSPARENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        View v = new View(this);
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE
                    || e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                onUserActivity();
            }
            return false;
        });
        try {
            windowManager.addView(v, lp);
        } catch (RuntimeException e) {
            return; // Not attached yet; retry on next event.
        }
        overlay = v;
        params = lp;
        dimmed = false;
        updateNotification();
        scheduleDim();
    }

    /** Status bar icon while the overlay exists; the text tells whether it is dimmed now. */
    private void updateNotification() {
        notification.show(dimmed
                ? getString(R.string.notification_dimmed, level, currentPackage)
                : getString(R.string.notification_awake, currentPackage));
    }

    private void hide() {
        handler.removeCallbacks(dimRunnable);
        try {
            windowManager.removeView(overlay);
        } catch (RuntimeException ignored) {
            // Already gone.
        }
        overlay = null;
        params = null;
        dimmed = false;
        notification.cancel();
    }

    private void onUserActivity() {
        if (dimmed) {
            dimmed = false;
            setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
            updateNotification();
        }
        scheduleDim();
    }

    private void scheduleDim() {
        handler.removeCallbacks(dimRunnable);
        int timeout = Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_OFF_TIMEOUT, DEFAULT_TIMEOUT_MS);
        handler.postDelayed(dimRunnable, timeout);
    }

    private void dim() {
        if (overlay == null) return;
        dimmed = true;
        setBrightness(level / 100f);
        updateNotification();
    }

    private void setBrightness(float value) {
        params.screenBrightness = value;
        try {
            windowManager.updateViewLayout(overlay, params);
        } catch (RuntimeException ignored) {
            // Window gone; the next update() recreates it.
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (overlay != null) hide();
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(screenReceiver);
        }
        super.onDestroy();
    }
}
