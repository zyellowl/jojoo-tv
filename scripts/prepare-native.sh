#!/usr/bin/env bash
# jojoo / build the unmodified upstream OpenSSL 3 libcrypto for the TV ABIs.
set -euo pipefail
cd "$(dirname "$0")/.."
dest="$PWD/native-cache"
mkdir -p "$dest"
release=3.5.10
digest=809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03
file="$dest/openssl-$release.tar.gz"
if [[ ! -f "$file" ]]; then
    curl -fLsS --retry 3 "https://github.com/openssl/openssl/releases/download/openssl-$release/openssl-$release.tar.gz" -o "$file.tmp"
    mv "$file.tmp" "$file"
fi
printf '%s  %s\n' "$digest" "$file" | shasum -a 256 -c -
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$ANDROID_HOME/ndk/27.2.12479018}"
case "$(uname -s)" in
  Darwin) platform=darwin-x86_64 ;;
  Linux) platform=linux-x86_64 ;;
  *) echo 'Use Linux or macOS to build the native libraries.' >&2; exit 1 ;;
esac
export PATH="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/$platform/bin:$PATH"
scratch=$(mktemp -d /tmp/jojoo-build.XXXXXXXX)
trap 'rm -rf "$scratch"' EXIT
for abi in arm64-v8a armeabi-v7a; do
    out="$dest/$abi"
    if [[ -f "$out/libcrypto.a" && -f "$out/$digest" ]]; then continue; fi
    target=android-arm
    if [[ $abi = arm64-v8a ]]; then target=android-arm64; fi
    mkdir -p "$scratch/$abi" "$out/include"
    echo "OpenSSL $release for $abi"
    (
        cd "$scratch/$abi"
        tar xzf "$file" --strip-components 1
        perl Configure "$target" -D__ANDROID_API__=26 -O2 -fPIC no-shared no-tests no-docs no-apps
        make -s -j"${JOBS:-4}" build_generated
        make -s -j"${JOBS:-4}" libcrypto.a
        cp libcrypto.a "$out/"
        cp -R include/openssl "$out/include/"
        touch "$out/$digest"
    )
done
