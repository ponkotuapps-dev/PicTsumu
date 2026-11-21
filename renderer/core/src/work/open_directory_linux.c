#define _GNU_SOURCE
#include <fcntl.h>
#include <errno.h>
#include <linux/openat2.h>
#include <stdio.h>
#include <sys/syscall.h>
#include <unistd.h>

/* 名前を作らず、保存先と同じファイルシステムに一時出力を作る。 */
int pictsumu_open_anonymous_output(const char *directory) {
    return open(directory, O_TMPFILE | O_RDWR | O_CLOEXEC, 0666);
}

/* 完成した匿名ファイルを既存ファイルを置き換えずに公開する。 */
int pictsumu_publish_anonymous_output(int fd, const char *target) {
    int result = linkat(fd, "", AT_FDCWD, target, AT_EMPTY_PATH);
    if (result == 0) return 0;
    int error = errno;
    if (error != EPERM && error != ENOENT && error != EACCES && error != EINVAL &&
        error != ENOSYS && error != EOPNOTSUPP) return -1;
    char source[64];
    int length = snprintf(source, sizeof(source), "/proc/self/fd/%d", fd);
    if (length < 0 || (size_t)length >= sizeof(source)) { errno = error; return -1; }
    return linkat(AT_FDCWD, source, AT_FDCWD, target, AT_SYMLINK_FOLLOW);
}

/* 作成直後の staging を開く。openat2 非対応カーネルでも保存できる。 */
int pictsumu_open_staging_directory(const char *path) {
    return open(path, O_RDONLY | O_DIRECTORY | O_CLOEXEC | O_NOFOLLOW);
}

/* 指定パス全体のリンクをたどらずディレクトリを開く。 */
int pictsumu_open_directory_no_symlinks(const char *path) {
    struct open_how how = {
        .flags = O_RDONLY | O_DIRECTORY | O_CLOEXEC,
        .resolve = RESOLVE_NO_SYMLINKS | RESOLVE_NO_MAGICLINKS,
    };
    return (int)syscall(SYS_openat2, AT_FDCWD, path, &how, sizeof(how));
}

/* 開いている親を基準に、リンクをたどらず子ディレクトリを開く。 */
int pictsumu_open_child_directory(int parent_fd, const char *name) {
    struct open_how how = {
        .flags = O_RDONLY | O_DIRECTORY | O_CLOEXEC,
        .resolve = RESOLVE_BENEATH | RESOLVE_NO_SYMLINKS | RESOLVE_NO_MAGICLINKS,
    };
    return (int)syscall(SYS_openat2, parent_fd, name, &how, sizeof(how));
}

/* 所有マーカーをリンクをたどらず開く。FIFO 等で待機しない。 */
int pictsumu_open_child_file(int parent_fd, const char *name) {
    struct open_how how = {
        .flags = O_RDWR | O_CLOEXEC | O_NONBLOCK | O_NOCTTY,
        .resolve = RESOLVE_BENEATH | RESOLVE_NO_SYMLINKS | RESOLVE_NO_MAGICLINKS,
    };
    return (int)syscall(SYS_openat2, parent_fd, name, &how, sizeof(how));
}

