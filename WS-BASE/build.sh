#!/data/data/com.termux/files/usr/bin/bash

set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
ANDROID="$ROOT/android"
BUILD="$ANDROID/build"

SDK="$HOME/android-sdk"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"

AAPT="$(command -v aapt)"
D8="$(command -v d8)"
ZIPALIGN="$(command -v zipalign)"
APKSIGNER="$(command -v apksigner)"

PACKAGE="br.com.ws.base"
KEYSTORE="$ROOT/ws-base.keystore"

echo "================================"
echo "       WS BASE COMPILER"
echo "================================"

for tool in "$AAPT" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
    if [ -z "$tool" ]; then
        echo "ERRO: ferramenta Android ausente."
        exit 1
    fi
done

[ -f "$ANDROID_JAR" ] || {
    echo "android.jar não encontrado."
    exit 1
}

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "[1/6] Gerando recursos Android..."

"$AAPT" package \
    -f -m \
    -J "$BUILD/gen" \
    -M "$ANDROID/app/src/main/AndroidManifest.xml" \
    -S "$ANDROID/app/src/main/res" \
    -I "$ANDROID_JAR" \
    --min-sdk-version 23 \
    --target-sdk-version 35 \
    --version-code 1 \
    --version-name 1.0.0 \
    -F "$BUILD/resources.ap_"

echo "[2/6] Compilando Java..."

find "$ANDROID/app/src/main/java" "$BUILD/gen" \
    -name "*.java" > "$BUILD/sources.txt"

javac \
    -source 8 \
    -target 8 \
    -bootclasspath "$ANDROID_JAR" \
    -d "$BUILD/classes" \
    @"$BUILD/sources.txt"

echo "[3/6] Gerando DEX..."

"$D8" \
    --min-api 23 \
    --lib "$ANDROID_JAR" \
    --output "$BUILD/dex" \
    $(find "$BUILD/classes" -name "*.class")

echo "[4/6] Montando APK..."

cp "$BUILD/resources.ap_" "$BUILD/unsigned.apk"

cd "$BUILD/dex"
zip -q "$BUILD/unsigned.apk" classes.dex
cd "$ROOT"

echo "[5/6] Alinhando APK..."

"$ZIPALIGN" -f 4 \
    "$BUILD/unsigned.apk" \
    "$BUILD/aligned.apk"

echo "[6/6] Assinando APK..."

if [ ! -f "$KEYSTORE" ]; then
    echo "Criando chave de assinatura."
    keytool -genkeypair \
        -keystore "$KEYSTORE" \
        -alias wsbase \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=WS BASE, OU=WS, O=WS, L=Crato, ST=CE, C=BR"
fi

read -rsp "Senha da chave de assinatura: " PASS
echo

"$APKSIGNER" sign \
    --ks "$KEYSTORE" \
    --ks-key-alias wsbase \
    --ks-pass "pass:$PASS" \
    --key-pass "pass:$PASS" \
    --out "$ROOT/WS-BASE.apk" \
    "$BUILD/aligned.apk"

"$APKSIGNER" verify "$ROOT/WS-BASE.apk"

echo
echo "================================"
echo " APK GERADO COM SUCESSO"
echo "$ROOT/WS-BASE.apk"
echo "================================"
