#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$ROOT/build"
DIST="$ROOT/dist"

# Prefer Pocket AGY's headless dev toolchain when present
if [ -d "$HOME/.pocket-dev/bin" ]; then
    export PATH="$HOME/.pocket-dev/bin:$PATH"
fi

# Locate android.jar (ANDROID_HOME, ANDROID_SDK_ROOT, Pocket AGY dev SDK, Termux/local fallbacks)
ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ]; then
    for base in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/.pocket-dev/sdk" "$HOME/Android/Sdk" "$HOME/android-sdk"; do
        if [ -n "$base" ] && [ -d "$base/platforms" ]; then
            cand="$(find "$base/platforms" -maxdepth 2 -name android.jar 2>/dev/null | sort -V | tail -n 1 || true)"
            if [ -n "$cand" ] && [ -f "$cand" ]; then
                ANDROID_JAR="$cand"
                break
            fi
        fi
    done
fi
if [ -z "$ANDROID_JAR" ] && [ -f "$HOME/AGYRemote/sdk/android.jar" ]; then
    ANDROID_JAR="$HOME/AGYRemote/sdk/android.jar"
fi
if [ -z "$ANDROID_JAR" ] || [ ! -f "$ANDROID_JAR" ]; then
    echo "ERROR: android.jar not found. Set ANDROID_HOME or ANDROID_JAR." >&2
    exit 1
fi

for tool in aapt2 javac d8 apksigner keytool python3; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "ERROR: Missing required build tool: $tool" >&2
        exit 1
    fi
done

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/obj" "$BUILD/dex" "$BUILD/res_compiled" "$DIST"

VERSION_NAME="$(python3 -c "import xml.etree.ElementTree as ET; r=ET.parse('$ROOT/AndroidManifest.xml').getroot(); print(r.attrib.get('{http://schemas.android.com/apk/res/android}versionName','2.2.0'))")"
OUT_APK="$DIST/pocket-agy-v${VERSION_NAME}-arm64.apk"

echo "Building Pocket AGY v${VERSION_NAME} using $ANDROID_JAR"

echo "[1/6] Compiling resources with aapt2..."
aapt2 compile --dir "$ROOT/res" -o "$BUILD/res_compiled/res.zip"

echo "[2/6] Linking APK & generating R.java..."
aapt2 link \
    -o "$BUILD/unsigned.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$ROOT/AndroidManifest.xml" \
    --java "$BUILD/gen" \
    "$BUILD/res_compiled/res.zip"

echo "[3/6] Compiling Java sources..."
mapfile -t JAVA_FILES < <(find "$ROOT/src" "$BUILD/gen" -name "*.java" | sort)
javac --release 11 -encoding UTF-8 -classpath "$ANDROID_JAR" -d "$BUILD/obj" "${JAVA_FILES[@]}"

echo "[4/6] Dexing bytecode with d8..."
mapfile -t CLASS_FILES < <(find "$BUILD/obj" -name "*.class" | sort)
d8 --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/dex" "${CLASS_FILES[@]}"

echo "[5/6] Packaging classes.dex and ARM64 native libs..."
python3 - "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" "$ROOT/lib/arm64-v8a" <<'PY'
import os, sys, zipfile

apk_path, dex_path, lib_dir = sys.argv[1], sys.argv[2], sys.argv[3]
tmp_apk = apk_path + ".tmp"
skip = {"classes.dex"}
if os.path.isdir(lib_dir):
    for name in os.listdir(lib_dir):
        skip.add(f"lib/arm64-v8a/{name}")

with zipfile.ZipFile(apk_path, "r") as zin, zipfile.ZipFile(tmp_apk, "w") as zout:
    for item in zin.infolist():
        if item.filename in skip:
            continue
        zout.writestr(item, zin.read(item.filename))
    zout.write(dex_path, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
    if os.path.isdir(lib_dir):
        for name in sorted(os.listdir(lib_dir)):
            full = os.path.join(lib_dir, name)
            if os.path.isfile(full):
                zout.write(full, f"lib/arm64-v8a/{name}", compress_type=zipfile.ZIP_STORED)

os.replace(tmp_apk, apk_path)
PY

ALIGNED_APK="$BUILD/unsigned.apk"
if command -v zipalign >/dev/null 2>&1; then
    echo "[5.5/6] Aligning APK with zipalign..."
    zipalign -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
    ALIGNED_APK="$BUILD/aligned.apk"
fi

echo "[6/6] Signing & verifying APK..."
KEYSTORE="${POCKET_AGY_KEYSTORE:-}"
if [ -z "$KEYSTORE" ]; then
    if [ -f "/sdcard/PocketAGY/.keystore/pocket-agy-release.keystore" ]; then
        KEYSTORE="/sdcard/PocketAGY/.keystore/pocket-agy-release.keystore"
    else
        KEYSTORE="$HOME/.android/pocket-agy-release.keystore"
    fi
fi
mkdir -p "$(dirname "$KEYSTORE")"
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -v \
        -keystore "$KEYSTORE" \
        -storepass pocketagy \
        -alias pocketagy \
        -keypass pocketagy \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=Pocket AGY,O=Pocket AGY,C=US"
fi

apksigner sign \
    --ks "$KEYSTORE" \
    --ks-pass pass:pocketagy \
    --ks-key-alias pocketagy \
    --key-pass pass:pocketagy \
    --out "$OUT_APK" \
    "$ALIGNED_APK"

apksigner verify "$OUT_APK"
ls -lh "$OUT_APK"
echo "BUILD SUCCESS: $OUT_APK"
