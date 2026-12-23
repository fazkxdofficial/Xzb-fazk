#!/data/data/com.termux/files/usr/bin/bash
# Xzb - fazk : build signed APK in Termux without Gradle. Run: bash build-termux.sh
set -e
cd "$(dirname "$0")"

mkdir -p tools build/obj build/dex build/gen
JAR=tools/android.jar
if [ ! -s "$JAR" ]; then
  if [ -s ../LinkFast/tools/android.jar ]; then
    cp ../LinkFast/tools/android.jar "$JAR"
  else
    echo "Downloading android.jar (android-34)..."
    curl -fL -o "$JAR" https://github.com/Reginer/aosp-android-jar/raw/main/android-34/android.jar
  fi
fi

sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.fazk.xzb">|' \
  app/src/main/AndroidManifest.xml > build/AndroidManifest.xml

echo "[1/7] aapt2 compile resources"
aapt2 compile --dir app/src/main/res -o build/res.zip

echo "[2/7] aapt2 link"
aapt2 link -o build/base.apk -I "$JAR" \
  --manifest build/AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0 \
  build/res.zip

echo "[3/7] javac"
find app/src/main/java build/gen -name '*.java' > build/sources.txt
javac --release 8 -Xlint:-options -encoding UTF-8 \
  -classpath "$JAR" -d build/obj @build/sources.txt

echo "[4/7] d8 (dex)"
jar cf build/classes.jar -C build/obj .
d8 --release --lib "$JAR" --min-api 26 --output build/dex build/classes.jar

echo "[5/7] package"
cp build/base.apk build/unsigned.apk
( cd build/dex && zip -q -j ../unsigned.apk classes.dex )
zipalign -f -p 4 build/unsigned.apk build/aligned.apk

echo "[6/7] sign"
if [ ! -f build/debug.keystore ]; then
  keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -dname "CN=Xzb fazk, OU=fazk, O=fazk, L=Local, C=US" \
    -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
apksigner sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out Xzb-fazk.apk build/aligned.apk

echo "[7/7] verify"
apksigner verify --print-certs Xzb-fazk.apk | head -n 4
echo "DONE -> $(pwd)/Xzb-fazk.apk"
