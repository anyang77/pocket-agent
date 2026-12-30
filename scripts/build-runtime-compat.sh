#!/usr/bin/env bash
# On arm64 Android/Termux: pass a directory containing the three pinned .deb files.
set -euo pipefail
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
packages=$(cd -- "${1:?usage: bash scripts/build-runtime-compat.sh DIRECTORY_WITH_DEBS}" && pwd)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

extract() {
    local package="$1" version="$2" hash="$3" file name
    for file in "$packages/${package}_"*_aarch64.deb; do
        [[ -f "$file" ]] || continue
        name=$(sha256sum -- "$file")
        [[ ${name%% *} == "$hash" ]] || continue
        [[ $(dpkg-deb -f "$file" Package) == "$package" && $(dpkg-deb -f "$file" Version) == "$version" ]]
        dpkg-deb -x "$file" "$work/extracted"
        return
    done
    printf 'Missing verified %s %s (%s)\n' "$package" "$version" "$hash" >&2
    return 1
}
extract wget 1.25.0-2 6d916d43df1bd3fb6d4cd4c7046dc5aafaa96d7f4c0bf7d288ceeea5bf1026ac
extract openssl 1:4.1.1 7fc9cc8ce4e8212cabb70d782dbfdebffab1a42a5f9aee15b706be19e51a5368
extract libuuid 2.42.4 ecbaab0afd7f4c2c84d687c8e4ba46794d71001866efc261a7015f663eec4e85
usr="$work/extracted/data/data/com.termux/files/usr"
mkdir -p "$work/bundle"/{bin,lib,notices}
cp "$usr/bin/wget" "$work/bundle/bin/"
cp "$usr/lib/"{libssl.so.4,libcrypto.so.4,libuuid.so} "$work/bundle/lib/"
bootstrap="$root/app/src/main/assets/runtime/termux-bootstrap.tar.gz"
tar -xOf "$bootstrap" usr/share/LICENSES/GPL-3.0.txt > "$work/bundle/notices/wget.txt"
tar -xOf "$bootstrap" usr/share/LICENSES/Apache-2.0.txt > "$work/bundle/notices/openssl.txt"
# Only ship the versioned OpenSSL libraries, not openssl(1), symlinks, or config.
python3 - "$work" <<'PY'
import pathlib, sys, zipfile
work = pathlib.Path(sys.argv[1])
bundle = work / 'bundle'
with zipfile.ZipFile(work / 'wget-arm64.zip', 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
    for file in sorted(p for p in bundle.rglob('*') if p.is_file()):
        entry = zipfile.ZipInfo(file.relative_to(bundle).as_posix())
        archive.writestr(entry, file.read_bytes(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
PY
clang --target=aarch64-linux-android26 -std=c11 -O2 -fPIC -shared \
    -Wall -Wextra -Werror -Wl,--no-undefined \
    -o "$work/libpocket_exec_compat.so" "$root/scripts/pocket-exec-compat.c" -ldl
clang --target=aarch64-linux-android26 -std=c11 -O2 -fPIC -shared \
    -Wall -Wextra -Werror -Wl,--no-undefined \
    -o "$work/libpocket_storage_compat.so" "$root/scripts/pocket-storage-compat.c"
cp "$work/wget-arm64.zip" "$root/app/src/main/assets/runtime/"
cp "$work/libpocket_exec_compat.so" "$root/app/src/main/jniLibs/arm64-v8a/"
cp "$work/libpocket_storage_compat.so" "$root/app/src/main/jniLibs/arm64-v8a/"
