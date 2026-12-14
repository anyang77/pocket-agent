# Use the same private APT/dpkg store for all pkg commands.
set -euo pipefail
# The store borrows bootstrap dependencies; do not let pkg replace or remove
# the bundled toolchain through a bulk upgrade or removal operation.
case "${1:-}" in
    install|add|files|list-all|list-installed|search|show|info|update|clean|autoclean|-h|--help|'') ;;
    *) echo "Unsupported pkg command in Pocket Agent: $1" >&2; exit 2 ;;
esac
compat="$TERMUX__ROOTFS/pkg-compat"
old=/data/data/com.termux/files/usr
usr="$compat$old"
adm="$usr/var/lib/dpkg"
mkdir -p "$adm" "$compat/log" "$compat/cache/archives/partial"
exec 9>"$compat/install.lock"
flock -n 9 || { echo 'Another pkg command is running' >&2; exit 1; }
if [[ ! -f "$adm/status" ]]; then
    cp "$PREFIX/var/lib/dpkg/status" "$adm/status"
fi
cat > "$compat/apt.conf" <<CONFIG
#include "$APT_CONFIG";
Dir::Log "$compat/log";
Dir::Cache "$compat/cache";
Dir::State::status "$adm/status";
Dir::State::extended_states "$compat/extended_states";
Dir::Bin::dpkg "$TERMUX__ROOTFS/pkg-compat-lib/dpkg";
DPkg::Path "$PREFIX/bin";
DPkg::Options { "--root=$compat"; "--admindir=$adm"; "--force-not-root"; };
CONFIG
export PATH="$TERMUX__ROOTFS/pkg-compat-lib:$PATH"
export APT_CONFIG="$compat/apt.conf" TERMUX_PKG_NO_MIRROR_SELECT=1
exec "$PREFIX/bin/pkg" "$@"
