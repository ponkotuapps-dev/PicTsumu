//! Shared ownership of app-managed inputs while a Desktop child uses them.
use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read},
    path::Path,
};

const MAGIC: &[u8] = b"PicTsumu Desktop inputs v1\n";

/// 管理入力ディレクトリの共有ロックを取得し、返す File で処理終了まで保持する。
pub fn acquire(path: &Path) -> io::Result<File> {
    if path.file_name().and_then(|s| s.to_str()) != Some(".input-owners.lock")
        || !matches!(fs::symlink_metadata(path), Ok(m) if m.is_file() && !m.file_type().is_symlink())
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "invalid input owner marker",
        ));
    }
    let mut options = OpenOptions::new();
    options.read(true).write(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.custom_flags(libc::O_NOFOLLOW);
    }
    let mut file = options.open(path)?;
    crate::preview_lock::lock(&file, false)?;
    let mut bytes = Vec::new();
    (&mut file)
        .take((MAGIC.len() + 1) as u64)
        .read_to_end(&mut bytes)?;
    if bytes != MAGIC {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "invalid input owner marker",
        ));
    }
    Ok(file)
}
