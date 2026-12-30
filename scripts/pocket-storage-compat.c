// Android exposes /storage/emulated/0 but the FUSE mount root
// /storage/emulated itself cannot be stat'ed from the app UID.
// Git's realpath/discovery code stats every path component and aborts with
// "failed to stat '/storage/emulated'" for any workspace under /sdcard.
// Report the hidden mount root as a normal directory so realpath can proceed.
#define _GNU_SOURCE
#include <fcntl.h>
#include <stdbool.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <unistd.h>

static const char hidden_mount_root[] = "/storage/emulated";

static bool is_hidden_mount_root(const char *path) {
    if (path == NULL) return false;
    size_t length = strlen(path);
    while (length > 1 && path[length - 1] == '/') length--;
    return length == sizeof(hidden_mount_root) - 1 &&
        memcmp(path, hidden_mount_root, length) == 0;
}

static int fake_directory(struct stat *buffer) {
    memset(buffer, 0, sizeof(*buffer));
    buffer->st_mode = S_IFDIR | 0755;
    buffer->st_nlink = 2;
    return 0;
}

int stat(const char *path, struct stat *buffer) {
    if (is_hidden_mount_root(path)) return fake_directory(buffer);
    return (int)syscall(__NR_newfstatat, AT_FDCWD, path, buffer, 0);
}

int lstat(const char *path, struct stat *buffer) {
    if (is_hidden_mount_root(path)) return fake_directory(buffer);
    return (int)syscall(__NR_newfstatat, AT_FDCWD, path, buffer, AT_SYMLINK_NOFOLLOW);
}
