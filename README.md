# Phone apps

Two minimal Android apps (no libraries, ~30 KB each). Both use an accessibility service that is
called when the foreground app changes (no polling), and act only while a selected app is in front.

- **RotateSome** (`rotatesome/`): selected apps rotate with the phone sensor even when global
  auto-rotate is off. An invisible 0x0 overlay window requests `SCREEN_ORIENTATION_SENSOR`.
- **DimAwake** (`dimawake/`): selected apps keep the screen on; after your Screen timeout without a
  touch, the screen dims to a chosen level instead of turning off, and the next touch restores it.
  A 1x1 invisible overlay uses `FLAG_KEEP_SCREEN_ON`, `FLAG_WATCH_OUTSIDE_TOUCH` (touch happened,
  no coordinates) and a window brightness override. It is removed when the screen turns off.

While the effect is active (the overlay window was added), each app shows a silent ongoing
notification with a status bar icon (DimAwake's text also says whether it is dimmed). A selected
app in front without the icon means the service did not trigger; the icon without the effect
means the system ignored the request.

## Build

Requires JDK 17 (from `JAVA_HOME`, or `java` on `PATH`) and the Android SDK (platform 37,
build-tools 37.0.0) in `/opt/android-sdk` (or set `ANDROID_HOME`).

```bash
./build.sh                      # builds both, APKs in dist/
./build.sh install              # builds and installs both over USB (adb)
./build.sh install dimawake     # install only one
```

Gradle and Android caches are kept in `.gradle-home/` and `.android-home/` inside the project.

With [direnv](https://direnv.net/), run `direnv allow` once: on entering the folder, `.envrc`
checks Java, the SDK platform and build-tools (printing what is missing and how to install it),
and sets the same cache folders, so plain `./gradlew` calls use them too.

## Phone setup (per app)

1. Install the APK from `dist/` (open it with a file manager that can install, or `./build.sh install`).
2. Settings → Apps → <app> → ⋮ → *Allow restricted settings* (needed for sideloaded apps).
3. Open the app, allow notifications (for the status bar icon), then *Open accessibility
   settings* → <app> → turn on.
4. Tick the apps it should apply to.
