#!/usr/bin/env bash
# 本地构建脚本（不需要 Android SDK / Gradle）：aapt2 + javac + d8 + zipalign + apksigner
# 用法：./local-build.sh [versionName] [versionCode]
set -euo pipefail

VNAME="${1:-1.0.0}"
VCODE="${2:-1}"
ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$ROOT/build-local"
ANDROID_JAR="${ANDROID_JAR:-/tmp/android.jar}"
XPOSED_JAR="${XPOSED_JAR:-/tmp/libxposed-api.jar}"
R8_JAR="${R8_JAR:-/tmp/r8.jar}"
KS="${KS:-/tmp/ksubeta-local.jks}"

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

echo "[1/6] 编译资源"
aapt2 compile --dir "$ROOT/app/src/main/res" -o "$BUILD/res.zip"

echo "[2/6] 生成 manifest（补 package 属性，AGP 下由 namespace 提供）"
sed 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.chuzhihang.ksubeta">#' \
  "$ROOT/app/src/main/AndroidManifest.xml" > "$BUILD/AndroidManifest.xml"

echo "[3/6] 链接资源"
aapt2 link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest "$BUILD/AndroidManifest.xml" \
  "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code "$VCODE" --version-name "$VNAME"

echo "[4/6] 编译 Java"
SERVICE_JAR="${SERVICE_JAR:-/tmp/libxposed-service.jar}"
javac -nowarn -encoding UTF-8 -source 17 -target 17 \
  -cp "$ANDROID_JAR:$XPOSED_JAR:$SERVICE_JAR" \
  -d "$BUILD/classes" \
  $(find "$ROOT/app/src/main/java" -name '*.java')

echo "[5/6] 生成 dex"
java -cp "$R8_JAR" com.android.tools.r8.D8 \
  --min-api 29 --lib "$ANDROID_JAR" --output "$BUILD/dex" \
  "$SERVICE_JAR" \
  $(find "$BUILD/classes" -name '*.class')

echo "[6/6] 打包 + 对齐 + 签名"
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
zip -q -j "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex"
# 现代 API 元数据：META-INF/xposed/*
(cd "$ROOT/app/src/main/resources" && zip -q -r "$BUILD/unsigned.apk" META-INF)
zipalign -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias ksubeta -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass ksubeta123 -keypass ksubeta123 \
    -dname "CN=KSU Beta LSP" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:ksubeta123 --key-pass pass:ksubeta123 \
  --out "$ROOT/KSUBetaLSP-v$VNAME.apk" "$BUILD/aligned.apk"
apksigner verify --print-certs "$ROOT/KSUBetaLSP-v$VNAME.apk" | head -3

echo "完成：$ROOT/KSUBetaLSP-v$VNAME.apk"
