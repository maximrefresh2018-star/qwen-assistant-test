#!/usr/bin/env bash
# Offline Android SDK build fallback when a Gradle dependency service or CI is
# unavailable. Set ANDROID_SDK_ROOT and JAVA_HOME to installed development tools.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
sdk="${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to Android SDK}"
jdk="${JAVA_HOME:?Set JAVA_HOME to JDK 17}"
out="${LOCAL_BUILD_DIR:-$root/.local-android-build}"
dep="${LOCAL_DEPS_DIR:-$out/deps}"
bt="$sdk/build-tools/35.0.0"; android="$sdk/platforms/android-35/android.jar"
export PATH="$jdk/bin:$PATH"
mkdir -p "$out" "$dep" "$out/gen/com/henry/assistant" "$out/classes" "$out/dex"
test -x "$bt/aapt2"; test -f "$android"
get() {
  local url="$1" name="$2"
  if [[ ! -s "$dep/$name" || ! -s "$dep/$name.sha1" ]]; then
    curl -fsSL --retry 2 -o "$dep/$name" "$url"
    curl -fsSL --retry 2 -o "$dep/$name.sha1" "$url.sha1"
  fi
  printf '%s  %s\n' "$(cat "$dep/$name.sha1")" "$dep/$name" | sha1sum -c
}
get 'https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar' jna.aar
get 'https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar' vosk.aar
get 'https://repo.maven.apache.org/maven2/junit/junit/4.13.2/junit-4.13.2.jar' junit.jar
get 'https://repo.maven.apache.org/maven2/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar' hamcrest.jar
[[ -s hologram/main/assets/model/am/final.mdl && -s hologram/main/assets/model/graph/HCLr.fst ]] || bash tools/prepare-model.sh
mkdir -p "$out/jna" "$out/vosk"; unzip -qo "$dep/jna.aar" -d "$out/jna"; unzip -qo "$dep/vosk.aar" -d "$out/vosk"
mapfile -t version < <(python3 - <<'PY'
import re
from pathlib import Path
s=Path("build.gradle").read_text()
print(re.search(r"versionCode\s+(\d+)",s)[1])
print(re.search(r"versionName\s+'([^']+)'",s)[1])
PY
)
code="${version[0]}"; name="${version[1]}"
python3 - "$out" "$code" "$name" <<'PY'
import sys
from pathlib import Path
out=Path(sys.argv[1]);code,name=sys.argv[2:]
s=Path("hologram/main/AndroidManifest.xml").read_text()
s=s.replace("<manifest xmlns:android=",f'<manifest package="com.henry.assistant" android:versionCode="{code}" android:versionName="{name}" xmlns:android=')
s=s.replace("<application android:",'<application android:debuggable="true" android:extractNativeLibs="true" android:')
(out/"AndroidManifest.xml").write_text(s)
(out/"gen/com/henry/assistant/BuildConfig.java").write_text(f'package com.henry.assistant; public final class BuildConfig {{ public static final boolean DEBUG = true; public static final String VERSION_NAME = "{name}"; }}')
PY
"$bt/aapt2" compile --dir hologram/main/res -o "$out/resources.zip"
"$bt/aapt2" compile --dir "$out/jna/res" -o "$out/jna-res.zip"
"$bt/aapt2" link -I "$android" --manifest "$out/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 34 --version-code "$code" --version-name "$name" --java "$out/gen" -A hologram/main/assets -R "$out/resources.zip" -R "$out/jna-res.zip" --auto-add-overlay -o "$out/resources.apk"
find hologram/main/java "$out/gen" -name '*.java' -print0 | xargs -0 "$jdk/bin/javac" --release 8 -cp "$android:$out/jna/classes.jar:$out/vosk/classes.jar" -d "$out/classes"
mkdir -p "$out/testclasses"
find hologram/test/java -name '*.java' -print0 | xargs -0 "$jdk/bin/javac" --release 8 -cp "$dep/junit.jar:$dep/hamcrest.jar:$out/classes" -d "$out/testclasses"
mapfile -t tests < <(find hologram/test/java -name '*Test.java' | sed 's@hologram/test/java/@@;s@/@.@g;s/\.java$//')
"$jdk/bin/java" -cp "$dep/junit.jar:$dep/hamcrest.jar:$out/classes:$out/testclasses" org.junit.runner.JUnitCore "${tests[@]}" | tee "$out/unit-tests.log"
"$jdk/bin/jar" cf "$out/app.jar" -C "$out/classes" .
"$bt/d8" --min-api 26 --lib "$android" --output "$out/dex" "$out/app.jar" "$out/jna/classes.jar" "$out/vosk/classes.jar"
cp "$out/resources.apk" "$out/unsigned.apk"
python3 - "$out" <<'PY'
import sys,zipfile
from pathlib import Path
out=Path(sys.argv[1])
with zipfile.ZipFile(out/"unsigned.apk","a",zipfile.ZIP_DEFLATED) as z:
  for d in (out/"dex").glob("classes*.dex"):z.write(d,d.name)
  for lib in ("jna","vosk"):
    for abi in ("arm64-v8a","armeabi-v7a","x86_64"):
      for p in (out/lib/"jni"/abi).glob("*.so"):z.write(p,"lib/"+abi+"/"+p.name)
PY
"$bt/zipalign" -f -p 4 "$out/unsigned.apk" "$out/aligned.apk"
key="${ANDROID_DEBUG_KEYSTORE:-$out/debug.keystore}"
if [[ ! -s "$key" ]]; then
  mkdir -p "$(dirname "$key")"
  "$jdk/bin/keytool" -genkeypair -keystore "$key" -storepass android -alias androiddebugkey -keypass android -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -keysize 2048 -validity 10000
fi
"$bt/apksigner" sign --ks "$key" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$out/Henry-$name.apk" "$out/aligned.apk"
"$bt/apksigner" verify --verbose "$out/Henry-$name.apk"
"$bt/aapt2" dump badging "$out/Henry-$name.apk" | head -15
sha256sum "$out/Henry-$name.apk"
echo "LOCAL_APK_READY $out/Henry-$name.apk"
