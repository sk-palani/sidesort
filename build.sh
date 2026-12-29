#!/bin/bash
# ./build.sh        runs the tests, then builds and signs sidesort.apk (needs ./get_tools.sh once)
# ./build.sh test   runs the tests only; any JDK 17 or newer will do
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
if [ -d tools/jdk ]; then export JAVA_HOME=$PWD/tools/jdk; export PATH=$JAVA_HOME/bin:$PATH; fi
BUILD_TOOLS=$PWD/tools/build-tools SDK=$PWD/tools/android-30/android.jar
# version.txt holds major.minor.patch. Android compares only the number made from it: 2.10.3 becomes 21003.
VERSION=$(cat version.txt)
if ! [[ $VERSION =~ ^(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$ ]]; then
  echo "version.txt must hold a version such as 2.10.0, with the last two numbers below 100" >&2; exit 1
fi
CODE=$((BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3]))
rm -rf build; mkdir -p build/gen build/classes build/test build/dex build/tmp
javac -Xlint:all -d build/test src/io/github/sk_palani/sidesort/files/*.java test/io/github/sk_palani/sidesort/files/*.java
java -cp build/test io.github.sk_palani.sidesort.files.SorterTest build/tmp
java -cp build/test io.github.sk_palani.sidesort.files.ChangesTest build/tmp
java -cp build/test io.github.sk_palani.sidesort.files.KeptTest build/tmp
java -cp build/test io.github.sk_palani.sidesort.files.PlaceTest
mkdir build/pics; python3 -I test/make_pictures.py build/pics; java -cp build/test io.github.sk_palani.sidesort.files.RatingTest build/pics
mkdir build/pics2; python3 -I test/make_pictures.py build/pics2; java -cp build/test io.github.sk_palani.sidesort.files.DuplicatesTest build/pics2
if [ "${1:-}" = test ]; then echo "All tests passed"; exit 0; fi
"$BUILD_TOOLS/aapt2" compile --dir res -o build/res.zip
"$BUILD_TOOLS/aapt2" link -I "$SDK" --manifest AndroidManifest.xml --version-code "$CODE" --version-name "$VERSION" --java build/gen -o build/raw.apk build/res.zip
javac -Xlint:-options -source 8 -target 8 -bootclasspath "$SDK:$BUILD_TOOLS/core-lambda-stubs.jar" -d build/classes build/gen/io/github/sk_palani/sidesort/R.java src/io/github/sk_palani/sidesort/*/*.java
"$BUILD_TOOLS/d8" --release --min-api 29 --lib "$SDK" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && python3 -I -m zipfile -l ../raw.apk >/dev/null && python3 -I - <<'PYTHON'
import zipfile
with zipfile.ZipFile("../raw.apk","a",zipfile.ZIP_DEFLATED) as apk: apk.write("classes.dex")
PYTHON
)
"$BUILD_TOOLS/zipalign" -f 4 build/raw.apk build/aligned.apk
# The signing key lives outside the repository and must never be committed. Keep a backup:
# an update only installs over the app if it is signed with the same key.
KEY=${SIDESORT_KEY_DIR:-${XDG_DATA_HOME:-$HOME/.local/share}/sidesort-key}
if [ ! -f "$KEY/key.p12" ]; then
  echo "No signing key in $KEY, so a new one is made. It cannot update an app signed with another key."
  (umask 077; mkdir -p "$KEY"
   head -c 24 /dev/urandom | base64 | tr -d '/+=' > "$KEY/pass"
   keytool -genkeypair -keystore "$KEY/key.p12" -storetype PKCS12 -alias app -keyalg RSA -keysize 3072 \
     -validity 10000 -dname "CN=SideSort" -storepass:file "$KEY/pass")
fi
"$BUILD_TOOLS/apksigner" sign --ks "$KEY/key.p12" --ks-pass "file:$KEY/pass" --out sidesort.apk build/aligned.apk
"$BUILD_TOOLS/apksigner" verify --verbose sidesort.apk | head -5
"$BUILD_TOOLS/aapt2" dump badging sidesort.apk | grep -E '^package|permission|launchable'
sha256sum sidesort.apk
