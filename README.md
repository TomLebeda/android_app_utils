# AutoRotate

Minimal Android app: selected apps rotate with the phone sensor even when global auto-rotate is off.

How it works: an accessibility service gets a callback when the foreground app changes (no polling).
While a selected app is in front, it adds an invisible 0x0 overlay window that requests
`SCREEN_ORIENTATION_SENSOR`; the overlay is removed when you leave the app.

## Build

Requires JDK 17 and the Android SDK (platform 37, build-tools 37.0.0) in `/opt/android-sdk`.

```bash
./build.sh            # builds app/build/outputs/apk/release/app-release.apk
./build.sh install    # builds and installs over USB (adb)
```

Gradle and Android caches are kept in `.gradle-home/` and `.android-home/` inside the project.

## Phone setup

1. Install the APK (`./build.sh install` with USB debugging on, or copy the APK to the phone).
2. Settings → Apps → AutoRotate → ⋮ → *Allow restricted settings* (needed for sideloaded apps).
3. Open AutoRotate → *Open accessibility settings* → AutoRotate → turn on.
4. Tick the apps that should auto-rotate.
