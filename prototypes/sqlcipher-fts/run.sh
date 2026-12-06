#!/usr/bin/env bash
# Runs only synthetic fixtures in new temporary directories; never opens application storage.
set -euo pipefail
here=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd -- "$here/../.." && pwd)
version=4.21.0
mode=${1:-host}
case "$mode" in host|android) ;; *) echo 'Usage: run.sh [host|android]' >&2; exit 2 ;; esac
work=$(mktemp -d "${TMPDIR:-/tmp}/clma-sqlcipher-fts.XXXXXX")
remote=''
cleanup() {
    if [[ -n "$remote" ]]; then
        adb -s "$ANDROID_SERIAL" shell "rm -rf -- '$remote'" >/dev/null 2>&1 || true
    fi
    rm -rf -- "$work"
}
trap cleanup EXIT
umask 077
cd "$work"

# Fetch only pinned official development dependencies. Test process itself has no endpoints.
fetch() {
    local url=$1 expected=$2 target=$3
    curl --proto '=https' --retry 2 -fsSL --max-time 120 "$url" -o "$target"
    printf '%s  %s\n' "$expected" "$target" | sha256sum --check --status
}

if [[ "$mode" == android ]]; then
    : "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an installed Android NDK}"
    : "${ANDROID_SERIAL:?Set ANDROID_SERIAL to a dedicated Android 14 x86_64 emulator}"
    [[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
    guest_getprop() { adb -s "$ANDROID_SERIAL" shell getprop "$1" | tr -d '\r'; }
    [[ "$(guest_getprop ro.kernel.qemu)" == 1 ]]
    [[ "$(guest_getprop ro.build.version.sdk)" == 34 ]]
    [[ "$(guest_getprop ro.product.cpu.abi)" == x86_64 ]]
fi

fetch "https://codeload.github.com/sqlcipher/sqlcipher/tar.gz/refs/tags/v$version" \
    d5dbdde14020dcfaf30467b76481d3ea69abfd587197ada3faa56da85749895e sqlcipher-source.tar.gz
tar -xzf sqlcipher-source.tar.gz
src="$work/sqlcipher-$version"
mkdir fixtures
cp -a "$repo/app/src/main/assets/simple_dict" fixtures/dict

if [[ "$mode" == host ]]; then
    fetch https://github.com/wangfenjin/simple/releases/download/v0.7.1/libsimple-linux-ubuntu-22.04.zip \
        0c9a7a578fc50ef5480e69e1e1880535ae68d75e1c1580f6bf106073087642a5 simple-host.zip
    unzip -p simple-host.zip libsimple-linux-ubuntu-22.04/libsimple.so > fixtures/libsimple.so
    (
        cd "$src"
        ./configure --with-tempstore=yes --fts5 \
            CFLAGS="-O2 -DSQLITE_HAS_CODEC -DSQLITE_EXTRA_INIT=sqlcipher_extra_init -DSQLITE_EXTRA_SHUTDOWN=sqlcipher_extra_shutdown" \
            LDFLAGS="-lcrypto" > "$work/configure.log"
        make -j2 libsqlite3.so > "$work/build.log"
    )
    cp "$src/libsqlite3.so" fixtures/libsqlcipher.so
    "${CC:-cc}" -std=c11 -O2 -Wall -Wextra -Werror -I"$src" "$here/probe.c" -ldl -o fixtures/probe
    (cd fixtures && ./probe)
else
    # Generated sqlite3.h is matching API declarations, not a host library linked into the guest.
    (
        cd "$src"
        ./configure --fts5 > "$work/configure.log"
        make sqlite3.h > "$work/build.log"
    )
    fetch "https://repo.maven.apache.org/maven2/net/zetetic/sqlcipher-android/$version/sqlcipher-android-$version.aar" \
        ad958083ba8b8151a5323cea38ebe965537264fe86de744320760910dda4cc9a sqlcipher-android.aar
    unzip -p sqlcipher-android.aar jni/x86_64/libsqlcipher.so > fixtures/libsqlcipher.so
    # The repository actually ships different bytes from the upstream v0.7.1 Android ZIP.
    cp "$repo/app/src/main/jniLibs/x86_64/libsimple.so" fixtures/libsimple.so
    printf '%s  %s\n' c14959df728630ae391c081106056b5c2ee2dead3abe0a98ec794e9fa7c778e9 fixtures/libsimple.so |
        sha256sum --check --status
    clang="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android26-clang"
    "$clang" -std=c11 -O2 -Wall -Wextra -Werror -I"$src" "$here/probe.c" -ldl -o fixtures/probe

    candidate=$(adb -s "$ANDROID_SERIAL" shell 'mktemp -d /data/local/tmp/clma-sqlcipher-fts.XXXXXX' | tr -d '\r')
    [[ "$candidate" =~ ^/data/local/tmp/clma-sqlcipher-fts\.[[:alnum:]]{6}$ ]]
    remote=$candidate
    adb -s "$ANDROID_SERIAL" push fixtures/probe fixtures/libsimple.so fixtures/libsqlcipher.so fixtures/dict "$remote/"
    adb -s "$ANDROID_SERIAL" shell "cd '$remote' && chmod 700 probe && ./probe"
    for name in encrypted.db migrated.db portable.db; do
        adb -s "$ANDROID_SERIAL" pull "$remote/$name" "fixtures/$name"
    done
fi
python3 - "$work/fixtures" <<'PY'
from pathlib import Path
import sqlite3
import sys

root = Path(sys.argv[1])
for file in ("encrypted.db", "migrated.db"):
    try:
        with sqlite3.connect((root / file).resolve().as_uri() + "?mode=ro", uri=True) as db:
            db.execute("SELECT count(*) FROM sqlite_schema").fetchone()
    except sqlite3.DatabaseError as error:
        if "not a database" not in str(error).lower():
            raise
    else:
        raise SystemExit(f"Ordinary SQLite could read {file}")

with sqlite3.connect((root / "portable.db").resolve().as_uri() + "?mode=ro", uri=True) as db:
    assert db.execute("SELECT select_index FROM message_node").fetchone() == (1,)
    assert db.execute("PRAGMA user_version").fetchone() == (39,)
print(f"Ordinary SQLite {sqlite3.sqlite_version}: both encrypted files rejected; portable snapshot readable")
PY
