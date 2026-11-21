#define _GNU_SOURCE
#include "platform_io.h"
#ifdef _WIN32
#include <windows.h>
/* MoveFileExW without MOVEFILE_REPLACE_EXISTING is atomic and non-overwriting. */
int pictsumu_commit_file(const pictsumu_path_char *temporary, const pictsumu_path_char *target) {
    return MoveFileExW(temporary, target, MOVEFILE_WRITE_THROUGH) ? 0 : -1;
}
#else
#include <errno.h>
#include <fcntl.h>
#include <unistd.h>
#if defined(__linux__)
#include <sys/syscall.h>
#ifndef RENAME_NOREPLACE
#define RENAME_NOREPLACE (1u << 0)
#endif
#endif
int pictsumu_commit_file(const pictsumu_path_char *temporary, const pictsumu_path_char *target) {
#if defined(__linux__) && defined(SYS_renameat2)
    if (syscall(SYS_renameat2, AT_FDCWD, temporary, AT_FDCWD, target, RENAME_NOREPLACE) == 0) return 0;
    if (errno != ENOSYS) return -1;
#endif
    if (link(temporary, target) != 0) return -1;
    (void)unlink(temporary);
    return 0;
}
#endif
