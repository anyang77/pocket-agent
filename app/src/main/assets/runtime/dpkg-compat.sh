# Relocate the known android-tools postinst before dpkg configures it.
set -euo pipefail
usr="$TERMUX__ROOTFS/pkg-compat/data/data/com.termux/files/usr"
export DPKG_ADMINDIR="$usr/var/lib/dpkg"
script="$usr/var/lib/dpkg/info/android-tools.postinst"
for arg in "$@"; do
    case "$arg" in
        --configure|--pending)
            if [[ -f "$script" ]]; then
                old=/data/data/com.termux/files/usr
                if [[ $(cat "$script") == "#!$old/bin/sh"$'\n'"$old/bin/adb kill-server || :"$'\nexit 0' ]]; then
                    sed -i -e "1c#!$PREFIX/bin/sh" -e "2s|$old/bin/adb|$usr/bin/adb|" "$script"
                fi
                if [[ $(cat "$script") == "#!$PREFIX/bin/sh"$'\n'"$usr/bin/adb kill-server || :"$'\nexit 0' ]]; then
                    export LD_LIBRARY_PATH="$usr/lib:$PREFIX/lib"
                    exec "$PREFIX/bin/dpkg" --force-script-chrootless "$@"
                fi
            fi
            break;;
    esac
done
exec "$PREFIX/bin/dpkg" "$@"
