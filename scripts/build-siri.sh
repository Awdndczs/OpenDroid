#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later

# Builds guest/siri (the library that asks SpringBoard for Siri) without the iOS SDK: the app's
# own Android NDK clang emits an arm64 Mach-O dylib with -target arm64-apple-ios, -nostdlib and
# every declaration written out in the source, and the symbols are resolved in SpringBoard at
# load. Ad hoc signed the same way (-adhoc_codesign): the boot has no signature to check.
set -e
cd "$(dirname "$0")/.."
O=build/guest-siri
mkdir -p "$O"
cc="${NDK_CLANG:-}"
if [ -z "$cc" ]; then
  for candidate in "${ANDROID_HOME:-$HOME/dev/env/android-sdk}"/ndk/*/toolchains/llvm/prebuilt/linux-x86_64/bin/clang \
                   /home/user/dev/env/android-sdk/ndk/*/toolchains/llvm/prebuilt/linux-x86_64/bin/clang; do
    [ -x "$candidate" ] && cc="$candidate" && break
  done
fi
[ -n "$cc" ] || { echo "build-siri.sh: no NDK clang" >&2; exit 1; }
"$cc" -target arm64-apple-ios18.0 -dynamiclib -nostdlib -Os -Wall -Wextra -Werror \
  -Wl,-undefined,dynamic_lookup -Wl,-adhoc_codesign \
  -install_name /usr/libexec/idroid-siri.dylib \
  -o "$O/idroid-siri.dylib" guest/siri/idroid-siri.c
cp "$O/idroid-siri.dylib" app/assets-prebuilt/assets/daemons/
file "$O/idroid-siri.dylib"
