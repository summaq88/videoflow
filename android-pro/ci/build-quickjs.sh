#!/usr/bin/env bash
# Builds QuickJS (the small JavaScript engine yt-dlp needs for YouTube's challenge) for every ABI the app ships.
# Needs the Android NDK: set ANDROID_NDK_HOME, e.g. ~/Android/Sdk/ndk/27.2.12479018
set -e
NDK="${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to your NDK folder}"
cd "$(dirname "$0")/.."
rm -rf /tmp/qjs && git clone --depth 1 --branch v0.10.1 https://github.com/quickjs-ng/quickjs.git /tmp/qjs
for abi in arm64-v8a armeabi-v7a x86_64; do
  cmake -S /tmp/qjs -B /tmp/qjs-$abi -G "Unix Makefiles" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-29 -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF
  cmake --build /tmp/qjs-$abi -j 4
  mkdir -p app/src/main/jniLibs/$abi
  cp "$(find /tmp/qjs-$abi -maxdepth 2 -type f -name qjs | head -n 1)" app/src/main/jniLibs/$abi/libqjs.so
done
echo "QuickJS copied to app/src/main/jniLibs"
