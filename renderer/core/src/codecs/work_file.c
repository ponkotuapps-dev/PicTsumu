#define _FILE_OFFSET_BITS 64
#define _POSIX_C_SOURCE 200809L
#include "platform_io.h"
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <windows.h>
#include <io.h>
#include <fcntl.h>
#include <wchar.h>

FILE *pictsumu_duplicate_input(intptr_t handle) {
    HANDLE copy;
    if (!DuplicateHandle(GetCurrentProcess(), (HANDLE)handle, GetCurrentProcess(), &copy, 0, FALSE, DUPLICATE_SAME_ACCESS)) return NULL;
    int fd = _open_osfhandle((intptr_t)copy, _O_RDONLY | _O_BINARY);
    if (fd < 0) { CloseHandle(copy); return NULL; }
    FILE *file = _fdopen(fd, "rb");
    if (!file) _close(fd);
    return file;
}
FILE *pictsumu_duplicate_output(intptr_t handle) {
    HANDLE copy;
    if (!DuplicateHandle(GetCurrentProcess(), (HANDLE)handle, GetCurrentProcess(), &copy, 0, FALSE, DUPLICATE_SAME_ACCESS)) return NULL;
    int fd = _open_osfhandle((intptr_t)copy, _O_WRONLY | _O_BINARY);
    if (fd < 0) { CloseHandle(copy); return NULL; }
    FILE *file = _fdopen(fd, "wb");
    if (!file) _close(fd);
    return file;
}
int pictsumu_seek(FILE *file, uint64_t offset) {
    if (offset > INT64_MAX) return -1;
    return _fseeki64(file, (__int64)offset, SEEK_SET);
}
int pictsumu_set_length(FILE *file, uint64_t length) {
    if (length > INT64_MAX) return -1;
    return _chsize_s(_fileno(file), (__int64)length) != 0;
}
FILE *pictsumu_work_file(const pictsumu_path_char *directory) {
    static volatile LONG sequence;
    if (!directory || !*directory) return NULL;
    size_t length = wcslen(directory);
    if (length > (SIZE_MAX / sizeof(wchar_t)) - 64) return NULL;
    wchar_t *name = malloc((length + 64) * sizeof(wchar_t));
    if (!name) return NULL;
    for (int i = 0; i < 128; ++i) {
        unsigned long counter = (unsigned long)InterlockedIncrement(&sequence);
        if (_snwprintf(name, length + 64, L"%ls\\pictsumu-%lu-%lu.tmp", directory,
                       (unsigned long)GetCurrentProcessId(), counter) < 0) break;
        HANDLE handle = CreateFileW(name, GENERIC_READ | GENERIC_WRITE,
                                    FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                                    NULL, CREATE_NEW, FILE_ATTRIBUTE_TEMPORARY | FILE_FLAG_DELETE_ON_CLOSE, NULL);
        if (handle != INVALID_HANDLE_VALUE) {
            free(name);
            int fd = _open_osfhandle((intptr_t)handle, _O_RDWR | _O_BINARY);
            if (fd < 0) { CloseHandle(handle); return NULL; }
            FILE *file = _fdopen(fd, "w+b");
            if (!file) _close(fd);
            return file;
        }
        if (GetLastError() != ERROR_FILE_EXISTS && GetLastError() != ERROR_ALREADY_EXISTS) break;
    }
    free(name);
    return NULL;
}
#else
#include <sys/types.h>
#include <unistd.h>
FILE *pictsumu_duplicate_input(intptr_t handle) {
    int fd = dup((int)handle);
    if (fd < 0) return NULL;
    FILE *file = fdopen(fd, "rb");
    if (!file) close(fd);
    return file;
}
FILE *pictsumu_duplicate_output(intptr_t handle) {
    int fd = dup((int)handle);
    if (fd < 0) return NULL;
    FILE *file = fdopen(fd, "wb");
    if (!file) close(fd);
    return file;
}
int pictsumu_seek(FILE *file, uint64_t offset) {
    if (offset > INT64_MAX) return -1;
    return fseeko(file, (off_t)offset, SEEK_SET);
}
int pictsumu_set_length(FILE *file, uint64_t length) {
    if (length > INT64_MAX) return -1;
    return ftruncate(fileno(file), (off_t)length);
}
/* Create a mode-0600 file, then unlink so close or process death removes it. */
FILE *pictsumu_work_file(const pictsumu_path_char *directory) {
    static const char suffix[] = "/pictsumu-XXXXXX";
    if (!directory || !*directory) return NULL;
    size_t length = strlen(directory);
    if (length > SIZE_MAX - sizeof(suffix)) return NULL;
    char *name = malloc(length + sizeof(suffix));
    if (!name) return NULL;
    memcpy(name, directory, length);
    memcpy(name + length, suffix, sizeof(suffix));
    int fd = mkstemp(name);
    if (fd < 0) { free(name); return NULL; }
    if (unlink(name)) { close(fd); free(name); return NULL; }
    free(name);
    FILE *file = fdopen(fd, "w+b");
    if (!file) close(fd);
    return file;
}
#endif
