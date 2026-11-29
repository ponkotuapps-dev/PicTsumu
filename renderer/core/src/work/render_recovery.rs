//! Recoverable per-render pixel stores in an app-owned work directory.
//! This path-based design is not a security boundary against concurrent mutation.
use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read, Write},
    path::{Path, PathBuf},
    sync::atomic::{AtomicU64, Ordering},
    time::{SystemTime, UNIX_EPOCH},
};

const PREFIX: &str = ".pictsumu-render-";
const MARKER: &str = "owner.lock";
const MAGIC: &[u8] = b"PicTsumu render stores v1\n";

// Android std reports file locking unsupported; Bionic supplies Linux flock.
/// 使用中の作業領域を除外するために非ブロッキング排他ロックを取得する。
#[cfg(target_os = "android")]
fn try_lock(file: &File) -> io::Result<()> {
    use std::os::fd::AsRawFd;
    extern "C" {
        /// ファイル記述子に対する Unix のアドバイザリロック操作。
        fn flock(fd: i32, operation: i32) -> i32;
    }
    const LOCK_EX: i32 = 2;
    const LOCK_NB: i32 = 4;
    if unsafe { flock(file.as_raw_fd(), LOCK_EX | LOCK_NB) } == 0 {
        Ok(())
    } else {
        Err(io::Error::last_os_error())
    }
}

/// 使用中の作業領域を除外するために非ブロッキング排他ロックを取得する。
#[cfg(not(target_os = "android"))]
fn try_lock(file: &File) -> io::Result<()> {
    file.try_lock().map_err(|error| match error {
        std::fs::TryLockError::Error(source) => source,
        std::fs::TryLockError::WouldBlock => {
            io::Error::new(io::ErrorKind::WouldBlock, "render work directory is locked")
        }
    })
}

pub(crate) struct RenderWorkDirectory {
    pub(crate) path: PathBuf,
    lock: Option<File>,
    cleanup_files: Vec<PathBuf>,
}
impl RenderWorkDirectory {
    /// レンダラー用の一意な作業ディレクトリを作成し、ロックを保持する。
    pub(crate) fn create(parent: &Path) -> io::Result<Self> {
        static NEXT: AtomicU64 = AtomicU64::new(0);
        for _ in 0..100 {
            let now = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap_or_default()
                .as_nanos();
            let path = parent.join(format!(
                "{PREFIX}{}-{now}-{}.tmp",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
            let builder = fs::DirBuilder::new();
            #[cfg(unix)]
            let mut builder = builder;
            #[cfg(unix)]
            {
                use std::os::unix::fs::DirBuilderExt;
                builder.mode(0o700);
            }
            match builder.create(&path) {
                Err(e) if e.kind() == io::ErrorKind::AlreadyExists => continue,
                Err(e) => return Err(e),
                Ok(()) => (),
            }
            let mut work = Self {
                path,
                lock: None,
                cleanup_files: Vec::new(),
            };
            let lock = OpenOptions::new()
                .read(true)
                .write(true)
                .create_new(true)
                .open(work.path.join(MARKER))?;
            if let Err(error) = try_lock(&lock) {
                drop(lock);
                let _ = fs::remove_file(work.path.join(MARKER));
                return Err(error);
            }
            work.lock = Some(lock);
            let marker = work.lock.as_mut().expect("locked marker");
            marker.write_all(MAGIC)?;
            marker.sync_all()?;
            return Ok(work);
        }
        Err(io::Error::new(
            io::ErrorKind::AlreadyExists,
            "cannot allocate render work directory",
        ))
    }
    /// Register an owned temporary file before creating it.
    pub(crate) fn register_file(&mut self, name: &str) -> io::Result<PathBuf> {
        let Some(index) = name.strip_suffix(".rgba") else {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid temporary file name",
            ));
        };
        if index.is_empty()
            || index.len() > 7
            || (index.len() > 1 && index.starts_with('0'))
            || !index.bytes().all(|b| b.is_ascii_digit())
        {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid temporary file name",
            ));
        }
        let path = self.path.join(name);
        if self.cleanup_files.contains(&path) {
            return Err(io::Error::new(
                io::ErrorKind::AlreadyExists,
                "temporary file already registered",
            ));
        }
        self.cleanup_files.push(path.clone());
        Ok(path)
    }
}
impl Drop for RenderWorkDirectory {
    /// ロックを保持したまま所有する既知の作業ファイルを回収する。
    fn drop(&mut self) {
        if self.lock.is_some() {
            let _ = remove_owned(&self.path, &mut self.lock, Some(&self.cleanup_files));
        } else {
            // Initialization failed; do not delete a marker or unknown contents.
            let _ = fs::remove_dir(&self.path);
        }
    }
}
#[derive(Default, Debug)]
pub struct RenderRecoveryReport {
    pub recovered: u64,
    pub skipped: u64,
    pub errors: u64,
}

/// Recover recognizable inactive directories directly below an app-owned parent.
/// Unknown files, symlinks and locked directories are never removed.
pub fn recover_render_stores(parent: &Path) -> io::Result<RenderRecoveryReport> {
    let mut result = RenderRecoveryReport::default();
    for entry in fs::read_dir(parent)? {
        let entry = match entry {
            Ok(e) => e,
            Err(_) => {
                result.errors += 1;
                continue;
            }
        };
        let name = entry.file_name();
        let Some(name) = name.to_str() else {
            continue;
        };
        if !name.starts_with(PREFIX) || !name.ends_with(".tmp") {
            continue;
        }
        let valid = name[PREFIX.len()..name.len() - 4]
            .split('-')
            .collect::<Vec<_>>();
        if valid.len() != 3
            || valid
                .iter()
                .any(|n| n.is_empty() || !n.bytes().all(|c| c.is_ascii_digit()))
        {
            result.skipped += 1;
            continue;
        }
        if !matches!(entry.file_type(), Ok(t) if t.is_dir() && !t.is_symlink()) {
            result.skipped += 1;
            continue;
        }
        match recover_one(&entry.path()) {
            Ok(true) => result.recovered += 1,
            Ok(false) => result.skipped += 1,
            Err(_) => result.errors += 1,
        }
    }
    Ok(result)
}
/// 停止済みの既知レンダラー作業領域を検査して回収する。
fn recover_one(dir: &Path) -> io::Result<bool> {
    let marker = dir.join(MARKER);
    if !matches!(fs::symlink_metadata(&marker), Ok(m) if m.is_file() && !m.file_type().is_symlink())
    {
        return Ok(false);
    }
    let mut file = OpenOptions::new().read(true).write(true).open(marker)?;
    if try_lock(&file).is_err() {
        return Ok(false);
    }
    let mut bytes = Vec::new();
    (&mut file)
        .take((MAGIC.len() + 1) as u64)
        .read_to_end(&mut bytes)?;
    if bytes != MAGIC {
        return Ok(false);
    }
    remove_owned(dir, &mut Some(file), None)
}
/// 所有を確認した作業領域に含まれる既知ファイルだけを回収する。
fn remove_owned(
    dir: &Path,
    lock: &mut Option<File>,
    registered: Option<&[PathBuf]>,
) -> io::Result<bool> {
    let mut files = Vec::new();
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let name = entry.file_name();
        if name == MARKER {
            continue;
        }
        let Some(text) = name.to_str() else {
            return Ok(false);
        };
        let Some(index) = text.strip_suffix(".rgba") else {
            return Ok(false);
        };
        if index.is_empty()
            || (index.len() > 1 && index.starts_with('0'))
            || index.len() > 7
            || !index.bytes().all(|b| b.is_ascii_digit())
        {
            return Ok(false);
        }
        let kind = entry.file_type()?;
        if !kind.is_file() || kind.is_symlink() {
            return Ok(false);
        }
        let path = entry.path();
        if registered.is_some_and(|paths| !paths.is_empty() && !paths.contains(&path)) {
            return Ok(false);
        }
        files.push(path);
        // Bound memory when inspecting untrusted directories.
        const MAX_RECOVERY_FILES: usize = 1000;
        if files.len() > MAX_RECOVERY_FILES {
            return Ok(false);
        }
    }
    for path in files {
        fs::remove_file(path)?;
    }
    fs::remove_file(dir.join(MARKER))?;
    drop(lock.take());
    fs::remove_dir(dir)?;
    Ok(true)
}
