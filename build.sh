#!/usr/bin/env bash
# Build all apps and copy the APKs to dist/.
# Usage: ./build.sh                     build all
#        ./build.sh install [app...]    build and install over USB (default: all apps)
# All caches (Gradle, Android debug key) stay inside this project folder.
set -euo pipefail
cd "$(dirname "$0")"

export GRADLE_USER_HOME="$PWD/.gradle-home"
export ANDROID_USER_HOME="$PWD/.android-home"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
# Java: gradlew uses $JAVA_HOME if set, otherwise `java` from PATH.

declare -A NAMES=([rotatesome]=RotateSome [dimawake]=DimAwake)

./gradlew assembleRelease

mkdir -p dist
for m in "${!NAMES[@]}"; do
    cp "$m/build/outputs/apk/release/$m-release.apk" "dist/${NAMES[$m]}.apk"
done
du -h dist/*.apk

if [[ "${1:-}" == "install" ]]; then
    shift
    for m in "${@:-${!NAMES[@]}}"; do
        adb install -r "dist/${NAMES[$m]}.apk"
    done
fi
