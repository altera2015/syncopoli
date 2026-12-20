#!/usr/bin/env bash
# Builds the command-line tools the app runs (rsync, Dropbear's ssh client and dropbearconvert)
# for each Android ABI, from the pinned upstream releases in sources.env.
#
#   native/build.sh <ndk-dir> <work-dir> <out-dir> <min-sdk> <abi>...
#
# Writes <out-dir>/<abi>/librsync.so, libssh.so and libdropbearconvert.so: plain executables,
# named like libraries so Android installs them where an app may run them.
set -euo pipefail

ndk=$1 work=$2 out=$3 api=$4
shift 4
abis=("$@")
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=sources.env
source "$here/sources.env"

host_tag=$(uname -s | tr '[:upper:]' '[:lower:]')-x86_64
toolchain=$ndk/toolchains/llvm/prebuilt/$host_tag/bin
[ -d "$toolchain" ] || { echo "NDK toolchain not found at $toolchain" >&2; exit 1; }
jobs=$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)

triple() {
    case $1 in
        arm64-v8a) echo aarch64-linux-android ;;
        armeabi-v7a) echo armv7a-linux-androideabi ;;
        x86_64) echo x86_64-linux-android ;;
        x86) echo i686-linux-android ;;
        *) echo "unknown ABI $1" >&2; exit 1 ;;
    esac
}

# Downloads $2 to the cache once and checks it against $3.
fetch() {
    local name=$1 url=$2 sha=$3 file
    file=$work/downloads/$(basename "$url")
    mkdir -p "$work/downloads"
    if [ ! -f "$file" ] || ! echo "$sha  $file" | sha256sum -c --status; then
        echo "Downloading $name: $url" >&2
        curl -fsSL --retry 3 -o "$file.part" "$url"
        if ! echo "$sha  $file.part" | sha256sum -c --status; then
            echo "Checksum mismatch for $url; expected $sha" >&2
            rm -f "$file.part"
            exit 1
        fi
        mv "$file.part" "$file"
    fi
    echo "$file"
}

# Fresh source tree in $3 from archive $1, with the patches in patches/$2 applied.
unpack() {
    local archive=$1 name=$2 dir=$3 p
    rm -rf "$dir"
    mkdir -p "$dir"
    tar -xf "$archive" -C "$dir" --strip-components=1
    for p in "$here/patches/$name"/*.patch; do
        [ -e "$p" ] || continue
        patch -s -d "$dir" -p1 < "$p"
    done
}

cross_env() {
    local t=$1
    export CC="$toolchain/$t$api-clang" AR="$toolchain/llvm-ar" RANLIB="$toolchain/llvm-ranlib" STRIP="$toolchain/llvm-strip"
}

rsync_tar=$(fetch rsync "$RSYNC_URL" "$RSYNC_SHA256")
dropbear_tar=$(fetch dropbear "$DROPBEAR_URL" "$DROPBEAR_SHA256")

for abi in "${abis[@]}"; do
    t=$(triple "$abi")
    mkdir -p "$out/$abi"
    (
        cross_env "$t"

        echo "Building rsync $RSYNC_VERSION for $abi" >&2
        src=$work/$abi/rsync
        unpack "$rsync_tar" rsync "$src"
        cd "$src"
        # Optional libraries off: the app needs zlib compression only, from Android's libz.
        ./configure --host="$t" --disable-md2man --disable-openssl --disable-xxhash --disable-zstd \
            --disable-lz4 --disable-iconv --disable-iconv-open --disable-acl-support \
            --disable-xattr-support --disable-idn --disable-roll-simd --disable-roll-asm \
            --disable-md5-asm --with-included-popt --with-included-zlib=no > configure.log 2>&1 \
            || { tail -30 configure.log >&2; exit 1; }
        make -j"$jobs" rsync > make.log 2>&1 || { tail -30 make.log >&2; exit 1; }
        "$STRIP" -o "$out/$abi/librsync.so" rsync
    )
    (
        cross_env "$t"

        echo "Building Dropbear $DROPBEAR_VERSION for $abi" >&2
        src=$work/$abi/dropbear
        unpack "$dropbear_tar" dropbear "$src"
        cp "$here/dropbear/localoptions.h" "$src/"
        cd "$src"
        ./configure --host="$t" --disable-lastlog --disable-utmp --disable-utmpx --disable-wtmp \
            --disable-wtmpx --disable-pututline --disable-pututxline > configure.log 2>&1 \
            || { tail -30 configure.log >&2; exit 1; }
        make -j"$jobs" PROGRAMS="dbclient dropbearconvert" > make.log 2>&1 || { tail -30 make.log >&2; exit 1; }
        "$STRIP" -o "$out/$abi/libssh.so" dbclient
        "$STRIP" -o "$out/$abi/libdropbearconvert.so" dropbearconvert
    )
done
