# Run as the app UID in the embedded runtime. This does not use the network
# outside the device or change user project files, settings or package records.
set -Eeuo pipefail
work=$(mktemp -d "${TMPDIR:-$PREFIX/tmp}/toolchain-check.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
step='prepare'
trap 'printf "%s: self-test failed (line %s)\n" "$step" "$LINENO" >&2' ERR
cd "$work"
# Do not inherit the user's npm, Git, SSH, Cargo or wget defaults.
export HOME="$work/home" GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
export CARGO_HOME="$work/home/.cargo" NPM_CONFIG_USERCONFIG=/dev/null
export GIT_CONFIG_COUNT=0
mkdir -p "$HOME"

step='Bash / Python / pip / SQLite'
printf '%s\n' ready > data.txt
python3 - <<'PY'
import sqlite3, subprocess
assert sqlite3.connect(':memory:').execute('select 6 * 7').fetchone()[0] == 42
assert subprocess.check_output(['sh', '-c', 'printf ok'], text=True) == 'ok'
PY
python3 -m pip list --disable-pip-version-check --format=freeze > pip.txt
rg -qi '^pip==' pip.txt
printf 'PASS %s\n' "$step"

step='Node.js / npm'
node <<'JS'
const assert = require('node:assert/strict');
const { exec, execSync } = require('node:child_process');
assert.equal(execSync('printf node-sync', { encoding: 'utf8' }), 'node-sync');
exec('printf node-async', (error, stdout) => { assert.ifError(error); assert.equal(stdout, 'node-async'); });
JS
printf '%s\n' '{"scripts":{"check":"printf npm-ok"}}' > package.json
npm --ignore-scripts run --silent check > npm.txt
[[ $(cat npm.txt) == npm-ok ]]
printf 'PASS %s\n' "$step"

step='clang / Make'
printf '%s\n' '#include <stdio.h>' 'int main(void) { puts("c-ok"); }' > main.c
printf 'all:\n\t@clang main.c -o c-smoke && ./c-smoke\n' > Makefile
make --no-print-directory > c.txt
[[ $(cat c.txt) == c-ok ]]
printf 'PASS %s\n' "$step"

step='Git / OpenSSH'
git init -q repo
git -C repo add --all
git -C repo -c user.name=PocketAgent -c user.email=check@example.invalid -c commit.gpgsign=false commit -qm check --allow-empty
git clone -q --no-local -- "$work/repo" "$work/clone"
[[ $(git -C clone log -1 --format=%s) == check ]]
ssh -F /dev/null -V
ssh-keygen -q -t ed25519 -f "$work/test_key" -N ''
ssh-keygen -l -f "$work/test_key.pub" | grep -q ED25519
printf 'PASS %s\n' "$step"

step='OpenJDK 17'
printf '%s\n' 'class Hello { public static void main(String[] args) { System.out.print("java-ok"); } }' > Hello.java
javac Hello.java
java -cp . Hello > java.txt
[[ $(cat java.txt) == java-ok ]]
printf 'PASS %s\n' "$step"

step='Rust / Cargo / rustfmt'
mkdir -p rust-smoke/src
printf '[package]\nname = "rust-smoke"\nversion = "0.1.0"\nedition = "2021"\n' > rust-smoke/Cargo.toml
printf 'fn main() {\n    println!("rust-ok");\n}\n' > rust-smoke/src/main.rs
rustfmt --check rust-smoke/src/main.rs
(cd rust-smoke; cargo run --offline --quiet) > rust.txt
[[ $(cat rust.txt) == rust-ok ]]
printf 'PASS %s\n' "$step"

step='ripgrep / ShellCheck / tar / unzip'
printf '#!/bin/sh\nprintf "%%s\\n" ready\n' > check.sh
shellcheck check.sh
rg -qx ready data.txt
tar -cf check.tar data.txt
[[ $(tar -xOf check.tar data.txt) == ready ]]
python3 -c 'from zipfile import ZipFile; z = ZipFile("check.zip", "w"); z.write("data.txt"); z.close()'
[[ $(unzip -p check.zip data.txt) == ready ]]
printf 'PASS %s\n' "$step"

step='curl / wget'
python3 - <<'PYTHON'
import functools, http.server, os, pathlib, subprocess, threading
handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=os.getcwd())
with http.server.ThreadingHTTPServer(('127.0.0.1', 0), handler) as server:
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        url = f'http://127.0.0.1:{server.server_port}/data.txt'
        subprocess.run(['curl', '-qfsS', '--noproxy', '*', '--max-time', '10', '-o', 'curl.txt', url], check=True)
        subprocess.run(['wget', '--no-config', '--no-proxy', '--timeout=10', '--tries=1', '-qO', 'wget.txt', url], check=True)
        for name in ('curl.txt', 'wget.txt'):
            assert pathlib.Path(name).read_bytes() == b'ready\n'
    finally:
        server.shutdown()
PYTHON
printf 'PASS %s\n' "$step"

step='ADB / Fastboot'
adb version > adb.txt
fastboot --version > fastboot.txt
rg -q '^Android Debug Bridge version' adb.txt
rg -q '^fastboot version' fastboot.txt
printf 'PASS %s\n' "$step"
