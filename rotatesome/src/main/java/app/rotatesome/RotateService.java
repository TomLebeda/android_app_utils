package app.rotatesome;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Event driven, no polling: Android calls onAccessibilityEvent when a window changes.
 * While a selected app is in front, an invisible overlay window requests
 * SCREEN_ORIENTATION_SENSOR, which rotates the display even with auto-rotate off.
 */
public class RotateService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "RotateSome";

    private WindowManager windowManager;
    private SharedPreferences prefs;
    private Set<String> selected;
    private Set<String> homePackages = Collections.emptySet();
    private String currentPackage;
    private View overlay;
    private StatusNotification notification;
    /** Caches whether "package/class" is a real activity (vs. dialog, IME, system UI). */
    private final Map<String, Boolean> activityCache = new HashMap<>();

    @Override
    protected void onServiceConnected() {
        windowManager = getSystemService(WindowManager.class);
        notification = new StatusNotification(this);
        prefs = Prefs.get(this);
        selected = Prefs.selected(prefs);
        prefs.registerOnSharedPreferenceChangeListener(this);
        homePackages = findHomePackages(getPackageManager());
        Log.d(TAG, "connected, home packages: " + homePackages);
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
        boolean want = currentPackage != null && selected.contains(currentPackage);
        Log.d(TAG, "update " + currentPackage + " selected=" + want + " active=" + (overlay != null));
        setRotation(want);
    }

    private void setRotation(boolean on) {
        if (on == (overlay != null) || windowManager == null) return;
        if (on) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    0, 0,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSPARENT);
            lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR;
            View v = new View(this);
            try {
                windowManager.addView(v, lp);
            } catch (RuntimeException e) {
                // Window could not be added (service not fully connected yet); retry on next event.
                Log.w(TAG, "could not add overlay", e);
                return;
            }
            overlay = v;
            notification.show(getString(R.string.notification_text, currentPackage));
        } else {
            try {
                windowManager.removeView(overlay);
            } catch (RuntimeException ignored) {
                // Already gone.
            }
            overlay = null;
            notification.cancel();
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        setRotation(false);
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onDestroy();
    }
}
