# Embedded Termux runtime

The embedded runtime is built from the Termux bootstrap produced by:

- https://github.com/termux/termux-packages

It includes Termux packages and a Python runtime. Those components retain
their respective upstream licenses, including the GNU General Public License
where applicable. The app uses the bootstrap as an embedded Android/bionic
userland and does not require the Termux app to be installed.

## Android platform tools (arm64-v8a)

ADB and Fastboot in `libpocket_platform_adb.so` and `libpocket_platform_fastboot.so`
are unmodified copies of the user-supplied `com.pox.next` toolkit
`ab7792a9502e4dcb` (`37.0.0p1-android-tools`). Their matching shared libraries
and the toolkit's accompanying notices are in `platform-tools-arm64.zip`.
The tool sources and package recipe are published upstream:

- https://android.googlesource.com/platform/packages/modules/adb/
- https://android.googlesource.com/platform/system/core/ (Fastboot)
- https://github.com/termux/termux-packages/tree/master/packages/android-tools
- https://github.com/protocolbuffers/protobuf/blob/main/LICENSE (protobuf and UTF-8 validation)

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
