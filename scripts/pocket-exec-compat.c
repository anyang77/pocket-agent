// Loaded before termux-exec: translate only absolute executable paths from
// the upstream Termux prefix, then let termux-exec do the actual launch.
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <limits.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static int (*next_execve)(const char *, char *const[], char *const[]);
static int (*next_execv)(const char *, char *const[]);
static int (*next_execvp)(const char *, char *const[]);
static int (*next_execvpe)(const char *, char *const[], char *const[]);

__attribute__((constructor)) static void init(void) {
    next_execve = dlsym(RTLD_NEXT, "execve");
    next_execv = dlsym(RTLD_NEXT, "execv");
    next_execvp = dlsym(RTLD_NEXT, "execvp");
    next_execvpe = dlsym(RTLD_NEXT, "execvpe");
}

static const char *translate(const char *path, char dest[PATH_MAX]) {
    static const char upstream[] = "/data/data/com.termux/files/usr/";
    static const char upstream_alias[] = "/data/user/0/com.termux/files/usr/";
    const char *suffix;
    if (strncmp(path, upstream, sizeof(upstream) - 1) == 0) {
        suffix = path + sizeof(upstream) - 2;
    } else if (strncmp(path, upstream_alias, sizeof(upstream_alias) - 1) == 0) {
        suffix = path + sizeof(upstream_alias) - 2;
    } else {
        return path;
    }
    const char *prefix = getenv("TERMUX__PREFIX");
    if (!prefix || prefix[0] != '/') return path;
    const size_t n = strlen(prefix), m = strlen(suffix);
    if (n >= PATH_MAX || m >= PATH_MAX - n) return path;
    memcpy(dest, prefix, n);
    memcpy(dest + n, suffix, m + 1);
    return dest;
}

int execve(const char *path, char *const argv[], char *const envp[]) {
    char dest[PATH_MAX];
    if (next_execve) return next_execve(translate(path, dest), argv, envp);
    errno = ENOSYS;
    return -1;
}

int execv(const char *path, char *const argv[]) {
    char dest[PATH_MAX];
    if (next_execv) return next_execv(translate(path, dest), argv);
    errno = ENOSYS;
    return -1;
}

int execvp(const char *path, char *const argv[]) {
    char dest[PATH_MAX];
    if (next_execvp) return next_execvp(translate(path, dest), argv);
    errno = ENOSYS;
    return -1;
}

int execvpe(const char *path, char *const argv[], char *const envp[]) {
    char dest[PATH_MAX];
    if (next_execvpe) return next_execvpe(translate(path, dest), argv, envp);
    errno = ENOSYS;
    return -1;
}
