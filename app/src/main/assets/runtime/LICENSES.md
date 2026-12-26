# Embedded Termux runtime

The embedded runtime is built from the Termux bootstrap produced by:

- https://github.com/termux/termux-packages

It includes Termux packages and a Python runtime. Those components retain
their respective upstream licenses, including the GNU General Public License
where applicable. The app uses the bootstrap as an embedded Android/bionic
userland and does not require the Termux app to be installed.

## Wget compatibility bundle (arm64-v8a)

`wget-arm64.zip` reuses the unmodified Termux wget 1.25.0-2 executable,
OpenSSL 4.1.1 versioned libraries, and libuuid 2.42.4. GPL-3.0 and Apache-2.0
notices are included in the archive; see the util-linux libuuid sources for its
BSD license. Termux's corresponding package recipes:

- https://github.com/termux/termux-packages/tree/master/packages/wget
- https://github.com/termux/termux-packages/tree/master/packages/openssl
- https://github.com/termux/termux-packages/tree/master/packages/libuuid

Recreate the bundle and process-local exec compatibility library with
`bash scripts/build-runtime-compat.sh DIRECTORY_WITH_DEBS`. The script lists
and checks the exact package versions and SHA-256 hashes.
