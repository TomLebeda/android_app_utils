package app.rotatesome;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Event driven, no polling: Android calls onAccessibilityEvent when a window changes.
 * While a selected app is in front, an invisible overlay window requests
 * SCREEN_ORIENTATION_SENSOR, which rotates the display even with auto-rotate off.
 */
public class RotateService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private WindowManager windowManager;
    private SharedPreferences prefs;
    private Set<String> selected;
    private String currentPackage;
    private View overlay;
    /** Caches whether "package/class" is a real activity (vs. dialog, IME, system UI). */
    private final Map<String, Boolean> activityCache = new HashMap<>();

    @Override
    protected void onServiceConnected() {
        windowManager = getSystemService(WindowManager.class);
        prefs = Prefs.get(this);
        selected = Prefs.selected(prefs);
        prefs.registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        CharSequence cls = event.getClassName();
        if (pkg == null || cls == null) return;
        // Ignore keyboards, notification shade, toasts, our own overlay etc.
        if (!isActivity(pkg.toString(), cls.toString())) return;
        currentPackage = pkg.toString();
        update();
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
        setRotation(currentPackage != null && selected.contains(currentPackage));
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
                overlay = v;
            } catch (RuntimeException ignored) {
                // Window could not be added (service not fully connected yet); retry on next event.
            }
        } else {
            try {
                windowManager.removeView(overlay);
            } catch (RuntimeException ignored) {
                // Already gone.
            }
            overlay = null;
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
