#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Builds the app with Gradle (the home page is Compose and MIUIX: it needs the Kotlin compiler).
# The assets the reference package carries are put in app/assets-prebuilt first: they are not in
# the repository, and the Gradle build takes them from there. The kernels come from
# scripts/build.sh, into app/jniLibs/arm64-v8a.
set -e
cd "$(dirname "$0")/.."

: "${ANDROID_HOME:=$HOME/dev/env/android-sdk}"
export ANDROID_HOME

REFERENCE="${REFERENCE_APK:-}"
if [ ! -d app/assets-prebuilt/assets ]; then
  if [ -z "$REFERENCE" ] || [ ! -f "$REFERENCE" ]; then
    echo "build-gradle.sh: no app/assets-prebuilt: set REFERENCE_APK to a package of this app" >&2
    exit 1
  fi
  mkdir -p app/assets-prebuilt
  unzip -q -o "$REFERENCE" 'assets/*' -d app/assets-prebuilt
fi

if [ ! -f app/signing/debug.keystore ]; then
  mkdir -p app/signing
  cp build/debug.keystore app/signing/debug.keystore
fi

GRADLE="${GRADLE_HOME_BIN:-$HOME/dev/gradle/gradle-9.9.4/bin/gradle}"
exec "$GRADLE" ${GRADLE_FLAGS:-} :app:assembleRelease
