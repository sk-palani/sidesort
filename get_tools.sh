#!/bin/bash
# Downloads the three build tools, checks each against its publisher's checksum, and unpacks them in tools/.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
mkdir -p tools; cd tools
[ -d jdk ] && [ -d android-30 ] && [ -d build-tools ] && { echo "Tools are already here"; exit 0; }
mkdir -p dl
get() { # name, address, checksum tool, checksum
  [ -f "dl/$1" ] || { curl -fL --retry 5 --retry-all-errors --connect-timeout 15 --speed-limit 20000 --speed-time 20 -C - -sS -o "dl/$1.part" "$2"; mv "dl/$1.part" "dl/$1"; }
  echo "$4  dl/$1" | "$3" -c -
}
get jdk.tar.gz 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz' sha256sum 0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4 & jdk_job=$!
get platform.zip https://dl.google.com/android/repository/platform-30_r03.zip sha1sum e7c6280901dcfa511af098d67dd88c4dfcbc6ea2 & platform_job=$!
get build-tools.zip https://dl.google.com/android/repository/build-tools_r34-linux.zip sha1sum d6d58e0c6925a9e4d9a541e84cd1f405c2f9d2a9 & build_tools_job=$!
wait $jdk_job; wait $platform_job; wait $build_tools_job
for tool in "jdk tar" "android-30 platform" "build-tools build-tools"; do set -- $tool
  [ -d "$1" ] && continue
  rm -rf unpacked; mkdir unpacked
  if [ "$2" = tar ]; then tar -xzf dl/jdk.tar.gz -C unpacked; else unzip -q "dl/$2.zip" -d unpacked; fi
  mv unpacked/* "$1"; rmdir unpacked
done
ls
