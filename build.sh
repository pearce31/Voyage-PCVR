#!/bin/sh
# Builds VoyagePCVR.apk on Linux. Needs: clang + lld (any recent LLVM), a JDK (javac),
# Android SDK platform android-23 (android.jar), d8 or dalvik-exchange, aapt, zipalign, apksigner,
# and your own keystore. No Android NDK needed: the JNI bridge is built freestanding against the prebuilt libs.
set -e
SDK=${ANDROID_HOME:-/usr/lib/android-sdk}
JAR=$SDK/platforms/android-23/android.jar
JDK_INC=$(dirname $(dirname $(readlink -f $(which javac))))/include
OUT=build; rm -rf $OUT; mkdir -p $OUT/classes $OUT/apk/lib/arm64-v8a

# 1. native bridge (libvpcvr.so) — links the prebuilt Cardboard lib FIRST: it supplies the C++ runtime ALVR needs
clang --target=aarch64-linux-android26 -O2 -fPIC -shared -nostdlib -nostdinc \
  -isystem $(clang -print-resource-dir)/include -I jni/fakeinc -I $JDK_INC -I $JDK_INC/linux \
  -ffreestanding -fno-stack-protector -fuse-ld=lld -Wl,--hash-style=both -Wl,-z,noexecstack \
  -Wl,-soname,libvpcvr.so -Wl,--no-as-needed -L jni/prebuilt/arm64-v8a -lGfxPluginCardboard -lalvr_client_core \
  -o $OUT/apk/lib/arm64-v8a/libvpcvr.so jni/vpcvr.c
cp jni/prebuilt/arm64-v8a/*.so $OUT/apk/lib/arm64-v8a/

# 2. Java
javac -source 8 -target 8 -bootclasspath $JAR -d $OUT/classes $(find src -name "*.java")
if command -v d8 >/dev/null; then d8 --min-api 26 --lib $JAR --output $OUT $(find $OUT/classes -name "*.class");
else dalvik-exchange --dex --output=$OUT/classes.dex $OUT/classes; fi

# 3. package + sign
aapt package -f -M AndroidManifest.xml -I $JAR -F $OUT/base.apk
(cd $OUT && zip -q -j base.apk classes.dex && cd apk && zip -q -r ../base.apk lib)
zipalign -f -p 4 $OUT/base.apk $OUT/aligned.apk
apksigner sign --ks ${KEYSTORE:-YOUR.keystore} --out VoyagePCVR.apk $OUT/aligned.apk
echo "built VoyagePCVR.apk"
