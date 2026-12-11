#!/usr/bin/env bash
# 核心判定逻辑的离线单测（不需要 Android 设备）
# 依赖：ANDROID_JAR（含 org.json 桩，仅编译用）、JSON_JAR（真实 org.json，运行用）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
ANDROID_JAR="${ANDROID_JAR:-/tmp/android.jar}"
JSON_JAR="${JSON_JAR:-/tmp/json.jar}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

javac -nowarn -cp "$ANDROID_JAR" -d "$OUT" \
  "$ROOT"/app/src/main/java/com/chuzhihang/ksubeta/core/*.java \
  "$ROOT"/tools/test/T.java
java -cp "$ANDROID_JAR:$JSON_JAR:$OUT" T
