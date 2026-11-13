#!/usr/bin/env bash
# Build the release APK. Usage: ./build.sh [install]
# All caches (Gradle, Android debug key) stay inside this project folder.
set -euo pipefail
cd "$(dirname "$0")"

export GRADLE_USER_HOME="$PWD/.gradle-home"
export ANDROID_USER_HOME="$PWD/.android-home"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk}"

./gradlew assembleRelease

apk=app/build/outputs/apk/release/app-release.apk
echo "APK: $apk ($(du -h "$apk" | cut -f1))"

if [[ "${1:-}" == "install" ]]; then
    adb install -r "$apk"
fi
