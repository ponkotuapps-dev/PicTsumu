//! Shared ownership of Desktop preview work with the JVM process.
use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read},
    path::Path,
};

const MAGIC: &[u8] = b"PicTsumu Desktop preview v1\n";

/// プレビュー処理用の共有ロックを取得する。
pub fn acquire(path: &Path) -> io::Result<File> {
    acquire_with(path, false)
}

/// 回収処理用の排他ロックを取得する。
pub fn acquire_exclusive(path: &Path) -> io::Result<File> {
    acquire_with(path, true)
}

/// 指定した共有／排他モードで管理プレビュー領域をロックする。
fn acquire_with(path: &Path, exclusive: bool) -> io::Result<File> {
    if path.file_name().and_then(|s| s.to_str()) != Some("owner.lock")
        || !matches!(fs::symlink_metadata(path), Ok(m) if m.is_file() && !m.file_type().is_symlink())
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "invalid preview owner marker",
        ));
    }
    let mut file = OpenOptions::new().read(true).write(true).open(path)?;
    lock(&file, exclusive)?;
    let mut bytes = Vec::new();
    (&mut file)
        .take((MAGIC.len() + 1) as u64)
        .read_to_end(&mut bytes)?;
    if bytes != MAGIC {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "invalid preview owner marker",
        ));
    }
    Ok(file)
}

/// 開いたファイルに指定モードのOSロックを設定する。
#[cfg(unix)]
pub(crate) fn lock(file: &File, exclusive: bool) -> io::Result<()> {
    use std::os::fd::AsRawFd;
    // Java FileChannel uses POSIX record locks, not flock(2).
    let mut lock: libc::flock = unsafe { std::mem::zeroed() };
    lock.l_type = if exclusive {
        libc::F_WRLCK
    } else {
        libc::F_RDLCK
    } as _;
    lock.l_whence = libc::SEEK_SET as _;
    if unsafe { libc::fcntl(file.as_raw_fd(), libc::F_SETLK, &lock) } == -1 {
        let error = io::Error::last_os_error();
        if matches!(
            error.raw_os_error(),
            Some(libc::EACCES) | Some(libc::EAGAIN)
        ) {
            Err(io::Error::new(io::ErrorKind::WouldBlock, error))
        } else {
            Err(error)
        }
    } else {
        Ok(())
    }
}

/// 開いたファイルに指定モードのOSロックを設定する。
#[cfg(windows)]
pub(crate) fn lock(file: &File, exclusive: bool) -> io::Result<()> {
    let result = if exclusive {
        file.try_lock()
    } else {
        file.try_lock_shared()
    };
    result.map_err(|error| match error {
        std::fs::TryLockError::Error(source) => source,
        std::fs::TryLockError::WouldBlock => {
            io::Error::new(io::ErrorKind::WouldBlock, "preview work is locked")
        }
    })
}
