package app.rotatesome;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.PowerManager;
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
 * While a selected app is in front and the phone is unlocked, an invisible overlay window
 * requests SCREEN_ORIENTATION_SENSOR, which rotates the display even with auto-rotate off.
 * The overlay is removed when the screen turns off, so the lock screen is not rotated.
 */
public class RotateService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "RotateSome";

    private WindowManager windowManager;
    private KeyguardManager keyguardManager;
    /** Screen is on and not locked; the lock screen must keep its normal orientation. */
    private boolean unlocked;
    private SharedPreferences prefs;
    private Set<String> selected;
    private Set<String> homePackages = Collections.emptySet();
    private String currentPackage;
    private View overlay;
    /** Caches whether "package/class" is a real activity (vs. dialog, IME, system UI). */
    private final Map<String, Boolean> activityCache = new HashMap<>();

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
        unlocked = getSystemService(PowerManager.class).isInteractive()
                && !keyguardManager.isKeyguardLocked();
        prefs = Prefs.get(this);
        selected = Prefs.selected(prefs);
        prefs.registerOnSharedPreferenceChangeListener(this);
        homePackages = findHomePackages(getPackageManager());
        Log.d(TAG, "connected, home packages: " + homePackages);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Exported: USER_PRESENT is sent by SystemUI (an app uid, not the system), which
            // NOT_EXPORTED would drop. All three actions are protected, so only the OS can send them.
            registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED);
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
        boolean sel = currentPackage != null && selected.contains(currentPackage);
        Log.d(TAG, "update " + currentPackage + " selected=" + sel + " unlocked=" + unlocked
                + " active=" + (overlay != null));
        setRotation(sel && unlocked);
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
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(screenReceiver);
        }
        super.onDestroy();
    }
}
