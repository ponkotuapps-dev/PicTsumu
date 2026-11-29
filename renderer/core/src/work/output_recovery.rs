//! Recoverable output staging for a caller-selected destination directory.
//! This is not a security boundary against another actor mutating that directory.
use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read, Write},
    path::{Path, PathBuf},
    sync::atomic::{AtomicU64, Ordering},
    time::{SystemTime, UNIX_EPOCH},
};

const PREFIX: &str = ".pictsumu-output-";
const MAGIC: &[u8] = b"PicTsumu recoverable output v1\n";
const MARKER: &str = "owner.lock";
const STAGE: &str = "output.tmp";

/// Windows の作業ディレクトリ識別子が作成時の値と一致するか確認する。
#[cfg(any(windows, test))]
fn windows_identity_matches(
    expected: super::output_journal::StageIdentity,
    actual: super::output_journal::StageIdentity,
) -> bool {
    expected.inode != 0
        && actual.inode != 0
        && expected.device == actual.device
        && expected.inode == actual.inode
}

/// 回収途中の失敗時に所有マーカーを上書きせず復元する。
#[cfg(any(windows, test))]
fn restore_marker(directory: &Path, token: &str) -> io::Result<()> {
    let mut file = OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(directory.join(MARKER))?;
    file.write_all(MAGIC)?;
    file.write_all(token.as_bytes())?;
    file.write_all(b"\n")?;
    file.sync_all()
}

/// 記録と staging マーカーをロックしている検査結果。削除は行わない。
pub struct VerifiedTrackedStage {
    _record: super::output_journal::PendingOutput,
    #[cfg(not(windows))]
    _marker: File,
    #[cfg(windows)]
    _marker: super::windows_delete::DeletionHandle,
    #[cfg(target_os = "linux")]
    _directory: File,
    #[cfg(target_os = "linux")]
    _output: Option<File>,
    #[cfg(windows)]
    _directories: Vec<File>,
    #[cfg(windows)]
    _deletion_directory: super::windows_delete::DeletionHandle,
    #[cfg(windows)]
    _output: Option<super::windows_delete::DeletionHandle>,
    #[cfg(target_os = "linux")]
    _parent: File,
}

/// Linux の出力ディレクトリと記録の識別情報を照合する。
#[cfg(target_os = "linux")]
fn verify_linux_output(
    record: &super::output_journal::PendingOutput,
    directory: &File,
) -> io::Result<Option<Option<File>>> {
    use std::os::unix::fs::MetadataExt;
    extern "C" {
        /// 現在のプロセスの実効ユーザー ID を返す libc API。
        fn geteuid() -> u32;
    }
    match super::safe_directory::open_child_file(directory, Path::new(STAGE)) {
        Ok(file) => {
            let Some(expected) = record.output_identity else {
                return Ok(None);
            };
            let actual = file.metadata()?;
            if actual.dev() != expected.device
                || actual.ino() != expected.inode
                || actual.uid() != unsafe { geteuid() }
                || actual.nlink() != 1
            {
                return Ok(None);
            }
            Ok(Some(Some(file)))
        }
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(Some(None)),
        Err(error) => Err(error),
    }
}

/// Linux の所有マーカーの属性を検査する。
#[cfg(target_os = "linux")]
fn valid_linux_marker(marker: &File) -> io::Result<bool> {
    use std::os::unix::fs::MetadataExt;
    extern "C" {
        /// 現在のプロセスの実効ユーザー ID を返す libc API。
        fn geteuid() -> u32;
    }
    let metadata = marker.metadata()?;
    Ok(metadata.uid() == unsafe { geteuid() }
        && metadata.mode() & 0o077 == 0
        && metadata.nlink() == 1)
}

#[cfg(windows)]
impl VerifiedTrackedStage {
    /// 照合したハンドルを使い、削除完了を確認できたときだけ記録を消す。
    /// 見知らぬ内容が追加されればディレクトリ削除に失敗し、記録を残す。
    pub fn delete(self) -> io::Result<()> {
        self.delete_after_check(|| {})
    }

    /// 回収対象の確認後に、検査済みのファイル・ディレクトリを削除する。
    fn delete_after_check(self, after_check: impl FnOnce()) -> io::Result<()> {
        let Self {
            _record: record,
            _marker: marker,
            _directories: parents,
            _deletion_directory: directory,
            _output: output,
        } = self;
        // A new entry may have appeared after the original verification. Keep the
        // marker and journal intact when it is already visible at this point.
        if !super::windows_directory::has_only_files(directory.file(), &[MARKER, STAGE])? {
            return Err(io::Error::other("unexpected staging entry; retained"));
        }
        after_check();
        if let Some(output) = output {
            output.delete()?;
        }
        marker.delete()?;
        if let Err(error) = directory.mark_delete() {
            // The directory handle prevents replacement while the ownership marker
            // is recreated. Never overwrite a marker created by another actor.
            let restore = restore_marker(&record.staging, &record.token);
            return match restore {
                Ok(()) => Err(error),
                Err(restore_error) => Err(io::Error::other(format!(
                    "staging deletion failed: {error}; marker restoration failed: {restore_error}"
                ))),
            };
        }
        drop(directory);
        match fs::symlink_metadata(&record.staging) {
            Err(error) if error.kind() == io::ErrorKind::NotFound => (),
            Err(error) => return Err(error),
            Ok(_) => return Err(io::Error::other("staging deletion is not confirmed")),
        }
        let result = record.complete();
        drop(parents);
        result
    }
}

/// アプリ管理領域の記録を順に検査し、照合できた Windows の出力を回収する。
/// エラーと不正な記録は通知して残し、ほかの記録の処理を続ける。
/// Desktop の起動時および手動回収から CLI 経由で呼ばれる。
#[cfg(windows)]
pub fn recover_tracked(
    work_dir: &Path,
    on_error: impl FnMut(&Path, &io::Error),
    on_invalid: impl FnMut(&Path),
) -> io::Result<super::output_journal::ScanReport> {
    super::output_journal::visit_records(
        work_dir,
        |record| {
            let staging = record.staging.clone();
            match verify_tracked_stage(record)? {
                Some(stage) => {
                    stage.delete()?;
                    Ok(true)
                }
                None => Err(io::Error::other(format!(
                    "cannot safely verify staging {}; retained",
                    staging.display()
                ))),
            }
        },
        on_error,
        on_invalid,
    )
}

/// 記録されたディレクトリとマーカーを照合する。
/// この検査はパス差替えへの安全な削除を保証しない。
pub fn verify_tracked_stage(
    record: super::output_journal::PendingOutput,
) -> io::Result<Option<VerifiedTrackedStage>> {
    let dir = &record.staging;
    #[cfg(target_os = "linux")]
    let parent = match super::safe_directory::open_directory_no_symlinks(
        dir.parent()
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "staging has no parent"))?,
    ) {
        Ok(parent) => parent,
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(e),
    };
    #[cfg(target_os = "linux")]
    let directory =
        match super::safe_directory::open_child_directory(
            &parent,
            Path::new(dir.file_name().ok_or_else(|| {
                io::Error::new(io::ErrorKind::InvalidInput, "staging has no name")
            })?),
        ) {
            Ok(directory) => directory,
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(e),
        };
    #[cfg(target_os = "linux")]
    {
        use std::os::unix::fs::MetadataExt;
        extern "C" {
            /// 現在のプロセスの実効ユーザー ID を返す libc API。
            fn geteuid() -> u32;
        }
        let Some(identity) = record.identity else {
            return Ok(None);
        };
        let metadata = directory.metadata()?;
        if metadata.dev() != identity.device
            || metadata.ino() != identity.inode
            || metadata.uid() != unsafe { geteuid() }
            || metadata.mode() & 0o077 != 0
        {
            return Ok(None);
        }
    }
    #[cfg(windows)]
    let (directories, deletion_directory) = {
        let (mut directories, actual) = match super::windows_directory::open_guarded_path(dir) {
            Ok(value) => value,
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(io::Error::new(e.kind(), format!("open staging path: {e}"))),
        };
        let Some(expected) = record.identity else {
            return Ok(None);
        };
        if !windows_identity_matches(expected, actual) {
            return Ok(None);
        }
        let stage = directories
            .pop()
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "missing staging handle"))?;
        (
            directories,
            super::windows_delete::DeletionHandle::from_guarded_directory(stage)?,
        )
    };
    #[cfg(not(any(target_os = "linux", windows)))]
    match fs::symlink_metadata(dir) {
        Ok(m) if m.is_dir() && !m.file_type().is_symlink() => (),
        Ok(_) => return Ok(None),
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(e),
    }
    #[cfg(not(target_os = "linux"))]
    let marker_path = dir.join(MARKER);
    #[cfg(not(any(target_os = "linux", windows)))]
    match fs::symlink_metadata(&marker_path) {
        Ok(m) if m.is_file() && !m.file_type().is_symlink() => (),
        Ok(_) => return Ok(None),
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(e),
    }
    #[cfg(not(any(target_os = "linux", windows)))]
    let marker = OpenOptions::new()
        .read(true)
        .write(true)
        .open(marker_path)?;
    #[cfg(windows)]
    let marker = match super::windows_delete::DeletionHandle::open_marker(&marker_path) {
        Ok(marker) => marker,
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(io::Error::new(e.kind(), format!("open marker: {e}"))),
    };
    #[cfg(target_os = "linux")]
    let marker = match super::safe_directory::open_child_file(&directory, Path::new(MARKER)) {
        Ok(marker) => marker,
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(e),
    };
    #[cfg(target_os = "linux")]
    if !valid_linux_marker(&marker)? {
        return Ok(None);
    }
    #[cfg(windows)]
    let mut marker_file = marker.file();
    #[cfg(not(windows))]
    let mut marker_file = &marker;
    match marker_file.try_lock() {
        Ok(()) => (),
        Err(std::fs::TryLockError::WouldBlock) => return Ok(None),
        Err(std::fs::TryLockError::Error(error)) => return Err(error),
    }
    let mut actual = Vec::new();
    (&mut marker_file)
        .take((MAGIC.len() + 66) as u64)
        .read_to_end(&mut actual)?;
    let mut expected = MAGIC.to_vec();
    expected.extend_from_slice(record.token.as_bytes());
    expected.push(b'\n');
    if actual != expected {
        return Ok(None);
    }
    #[cfg(target_os = "linux")]
    let Some(output_handle) = verify_linux_output(&record, &directory)?
    else {
        return Ok(None);
    };
    #[cfg(windows)]
    let output_handle = match super::windows_delete::DeletionHandle::open(&dir.join(STAGE), false) {
        Ok(file) => {
            let Some(expected) = record.output_identity else {
                return Ok(None);
            };
            let actual = super::windows_directory::file_identity(file.file())?;
            if !windows_identity_matches(expected, actual) {
                return Ok(None);
            }
            Some(file)
        }
        Err(error) if error.kind() == io::ErrorKind::NotFound => None,
        Err(error) => {
            return Err(io::Error::new(
                error.kind(),
                format!("open output: {error}"),
            ))
        }
    };
    #[cfg(target_os = "linux")]
    let entries_path = {
        use std::os::fd::AsRawFd;
        PathBuf::from(format!("/proc/self/fd/{}", directory.as_raw_fd()))
    };
    #[cfg(not(any(target_os = "linux", windows)))]
    let entries_path = dir.to_path_buf();
    #[cfg(not(windows))]
    for entry in fs::read_dir(entries_path)
        .map_err(|error| io::Error::new(error.kind(), format!("list staging: {error}")))?
    {
        let entry = entry?;
        let name = entry.file_name();
        if name != MARKER && name != STAGE {
            return Ok(None);
        }
        let kind = entry.file_type()?;
        if !kind.is_file() || kind.is_symlink() {
            return Ok(None);
        }
    }
    #[cfg(windows)]
    if !super::windows_directory::has_only_files(deletion_directory.file(), &[MARKER, STAGE])? {
        return Ok(None);
    }
    Ok(Some(VerifiedTrackedStage {
        _record: record,
        _marker: marker,
        #[cfg(target_os = "linux")]
        _directory: directory,
        #[cfg(target_os = "linux")]
        _output: output_handle,
        #[cfg(windows)]
        _directories: directories,
        #[cfg(windows)]
        _deletion_directory: deletion_directory,
        #[cfg(windows)]
        _output: output_handle,
        #[cfg(target_os = "linux")]
        _parent: parent,
    }))
}

pub struct Staging {
    pub path: PathBuf,
    dir: PathBuf,
    lock: Option<File>,
    journal: Option<super::output_journal::OutputJournal>,
}
impl Staging {
    /// 出力先用の名前付き一時ファイルと所有管理オブジェクトを作成する。
    pub fn create(output: &Path) -> io::Result<(File, Self)> {
        Self::create_inner(output, None)
    }

    /// アプリ管理領域に staging の記録を作成してから一時出力を作る。
    pub fn create_tracked(output: &Path, work_dir: &Path) -> io::Result<(File, Self)> {
        Self::create_inner(output, Some(work_dir))
    }

    /// 追跡記録の有無に応じて一時出力と所有マーカーを初期化する。
    fn create_inner(output: &Path, work_dir: Option<&Path>) -> io::Result<(File, Self)> {
        static NEXT: AtomicU64 = AtomicU64::new(0);
        let parent = output
            .parent()
            .filter(|p| !p.as_os_str().is_empty())
            .unwrap_or(Path::new("."));
        for _ in 0..100 {
            let timestamp = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap_or_default()
                .as_nanos();
            let target_parent = if work_dir.is_some() {
                fs::canonicalize(parent)?
            } else {
                parent.to_path_buf()
            };
            let dir = target_parent.join(format!(
                "{PREFIX}{}-{timestamp}-{}.tmp",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
            let journal = match work_dir {
                Some(work_dir) => Some(super::output_journal::OutputJournal::create(
                    work_dir, &dir,
                )?),
                None => None,
            };
            let builder = fs::DirBuilder::new();
            #[cfg(unix)]
            let mut builder = builder;
            #[cfg(unix)]
            {
                use std::os::unix::fs::DirBuilderExt;
                builder.mode(0o700);
            }
            match builder.create(&dir) {
                Ok(()) => (),
                Err(e) if e.kind() == io::ErrorKind::AlreadyExists => {
                    if let Some(record) = journal {
                        record.complete()?;
                    }
                    continue;
                }
                Err(e) => {
                    if let Some(record) = journal {
                        record.complete()?;
                    }
                    return Err(e);
                }
            }
            let path = dir.join(STAGE);
            let mut staging = Self {
                path: path.clone(),
                dir,
                lock: None,
                journal,
            };
            #[cfg(any(target_os = "linux", windows))]
            if let Some(record) = staging.journal.as_mut() {
                record.bind_staging()?;
            }
            let mut options = OpenOptions::new();
            options.read(true).write(true).create_new(true);
            #[cfg(target_os = "linux")]
            {
                use std::os::unix::fs::OpenOptionsExt;
                options.mode(0o600);
            }
            let mut lock = options.open(staging.dir.join(MARKER))?;
            lock.try_lock().map_err(io::Error::other)?;
            lock.write_all(MAGIC)?;
            if let Some(record) = staging.journal.as_ref() {
                lock.write_all(record.token().as_bytes())?;
                lock.write_all(b"\n")?;
            }
            lock.sync_all()?;
            staging.lock = Some(lock);
            let output = OpenOptions::new()
                .read(true)
                .write(true)
                .create_new(true)
                .open(path)?;
            #[cfg(any(target_os = "linux", windows))]
            if let Some(record) = staging.journal.as_mut() {
                record.bind_output(&output)?;
            }
            return Ok((output, staging));
        }
        Err(io::Error::new(
            io::ErrorKind::AlreadyExists,
            "cannot allocate recoverable staging directory",
        ))
    }
}
impl Drop for Staging {
    /// 未完成出力と所有マーカーを回収し、ディレクトリの削除成功時だけ記録を完了する。
    fn drop(&mut self) {
        match fs::remove_file(&self.path) {
            Ok(()) => (),
            Err(e) if e.kind() == io::ErrorKind::NotFound => (),
            Err(_) => return,
        }
        // Keep the lock until its name is removed; never recursively remove unknown files.
        match fs::remove_file(self.dir.join(MARKER)) {
            Ok(()) => (),
            Err(e) if e.kind() == io::ErrorKind::NotFound && self.lock.is_none() => (),
            Err(_) => return,
        }
        drop(self.lock.take());
        if fs::remove_dir(&self.dir).is_ok() {
            if let Some(record) = self.journal.take() {
                let _ = record.complete();
            }
        }
    }
}

#[derive(Default, Debug)]
pub struct RecoveryReport {
    pub recovered: u64,
    pub skipped: u64,
    pub errors: u64,
}

/// Recover recognized inactive staging directories immediately under `parent`.
/// Unknown entries, symlinks, active locks and unexpected contents are untouched.
/// The caller must provide an app-owned directory not concurrently modified by
/// untrusted actors; this path-based prototype is not an adversarial sandbox.
pub fn recover(parent: &Path) -> io::Result<RecoveryReport> {
    let mut report = RecoveryReport::default();
    for item in fs::read_dir(parent)? {
        let item = match item {
            Ok(v) => v,
            Err(_) => {
                report.errors += 1;
                continue;
            }
        };
        let name = item.file_name();
        let name = name.to_string_lossy();
        if !name.starts_with(PREFIX) || !name.ends_with(".tmp") {
            continue;
        }
        let body = &name[PREFIX.len()..name.len() - 4];
        let mut parts = body.split('-');
        if !((0..3).all(|_| {
            parts
                .next()
                .is_some_and(|part| !part.is_empty() && part.bytes().all(|b| b.is_ascii_digit()))
        }) && parts.next().is_none())
        {
            report.skipped += 1;
            continue;
        }
        let dir = item.path();
        if !matches!(item.file_type(), Ok(t) if t.is_dir() && !t.is_symlink()) {
            report.skipped += 1;
            continue;
        }
        match recover_one(&dir) {
            Ok(true) => report.recovered += 1,
            Ok(false) => report.skipped += 1,
            Err(_) => report.errors += 1,
        }
    }
    Ok(report)
}
/// 既知の作業ディレクトリを検査して回収し、回収結果を返す。
fn recover_one(dir: &Path) -> io::Result<bool> {
    let marker = dir.join(MARKER);
    let stage = dir.join(STAGE);
    if !matches!(fs::symlink_metadata(&marker), Ok(m) if m.is_file() && !m.file_type().is_symlink())
    {
        return Ok(false);
    }
    let mut lock = OpenOptions::new().read(true).write(true).open(&marker)?;
    if lock.try_lock().is_err() {
        return Ok(false);
    }
    let mut contents = Vec::new();
    (&mut lock)
        .take((MAGIC.len() + 1) as u64)
        .read_to_end(&mut contents)?;
    if contents != MAGIC {
        return Ok(false);
    }
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let name = entry.file_name();
        if name != MARKER && name != STAGE {
            return Ok(false);
        }
        let kind = entry.file_type()?;
        if !kind.is_file() || kind.is_symlink() {
            return Ok(false);
        }
    }
    match fs::remove_file(stage) {
        Ok(()) => (),
        Err(e) if e.kind() == io::ErrorKind::NotFound => (),
        Err(e) => return Err(e),
    }
    fs::remove_file(marker)?;
    drop(lock);
    fs::remove_dir(dir)?;
    Ok(true)
}

#[cfg(test)]
mod tests {
    //! 出力 staging の識別、所有マーカー、ロックと未完成データ回収を検証する。
    use super::*;

    /// Test case: Restored marker never overwrites existing file.
    #[test]
    fn restored_marker_never_overwrites_existing_file() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-restore-marker-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        restore_marker(&root, "token").unwrap();
        let mut expected = MAGIC.to_vec();
        expected.extend_from_slice(b"token\n");
        assert_eq!(fs::read(root.join(MARKER)).unwrap(), expected);
        assert_eq!(
            restore_marker(&root, "different").unwrap_err().kind(),
            io::ErrorKind::AlreadyExists
        );
        assert_eq!(fs::read(root.join(MARKER)).unwrap(), expected);
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Windows identity requires nonzero matching file id.
    #[test]
    fn windows_identity_requires_nonzero_matching_file_id() {
        use super::super::output_journal::StageIdentity;
        let id = |device, inode| StageIdentity { device, inode };
        assert!(windows_identity_matches(id(1, 2), id(1, 2)));
        assert!(!windows_identity_matches(id(1, 0), id(1, 0)));
        assert!(!windows_identity_matches(id(1, 2), id(1, 0)));
        assert!(!windows_identity_matches(id(1, 2), id(2, 2)));
        assert!(!windows_identity_matches(id(1, 2), id(1, 3)));
        assert!(windows_identity_matches(id(0, 2), id(0, 2)));
    }

    /// Test case: Late unknown entry restores marker and can be retried.
    #[cfg(windows)]
    #[test]
    #[ignore = "requires a filesystem permitting new entries while staging is held"]
    fn late_unknown_entry_restores_marker_and_can_be_retried() {
        let root = std::env::temp_dir().join(format!("pictsumu-late-entry-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let work = root.join("work");
        fs::create_dir(&work).unwrap();
        let (file, mut stage) = Staging::create_tracked(&root.join("image.png"), &work).unwrap();
        let stage_dir = stage.dir.clone();
        drop(file);
        drop(stage.lock.take());
        drop(stage.journal.take());
        std::mem::forget(stage);
        let record_path = fs::read_dir(&work).unwrap().next().unwrap().unwrap().path();
        let name = record_path.file_name().unwrap().to_str().unwrap();
        let pending = super::super::output_journal::inspect_record(&work, name)
            .unwrap()
            .unwrap();
        let expected_marker = fs::read(stage_dir.join(MARKER)).unwrap();
        let verified = verify_tracked_stage(pending).unwrap().unwrap();
        let unknown = stage_dir.join("unknown");
        let result = verified.delete_after_check(|| {
            fs::write(&unknown, b"late").expect("filesystem must permit adding an entry");
        });
        assert!(result.is_err());
        assert_eq!(fs::read(&unknown).unwrap(), b"late");
        assert_eq!(fs::read(stage_dir.join(MARKER)).unwrap(), expected_marker);
        assert!(record_path.exists());
        fs::remove_file(&unknown).unwrap();
        let pending = super::super::output_journal::inspect_record(&work, name)
            .unwrap()
            .unwrap();
        verify_tracked_stage(pending)
            .unwrap()
            .unwrap()
            .delete()
            .unwrap();
        assert!(!stage_dir.exists());
        assert!(!record_path.exists());
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Tracked recovery continues after unsafe candidate and skips active.
    #[cfg(windows)]
    #[test]
    fn tracked_recovery_continues_after_unsafe_candidate_and_skips_active() {
        /// テストで通常の回収を行わず一時領域を残す。
        fn abandon(mut stage: Staging, file: File) -> PathBuf {
            let path = stage.dir.clone();
            drop(file);
            drop(stage.lock.take());
            drop(stage.journal.take());
            std::mem::forget(stage);
            path
        }
        let root =
            std::env::temp_dir().join(format!("pictsumu-windows-multiple-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let work = root.join("work");
        let dest = root.join("dest");
        fs::create_dir(&work).unwrap();
        fs::create_dir(&dest).unwrap();
        let (active_file, active) =
            Staging::create_tracked(&dest.join("active.png"), &work).unwrap();
        let (bad_file, bad_stage) = Staging::create_tracked(&dest.join("bad.png"), &work).unwrap();
        let bad = abandon(bad_stage, bad_file);
        fs::write(bad.join("unknown"), b"keep").unwrap();
        let (good_file, good_stage) =
            Staging::create_tracked(&dest.join("good.png"), &work).unwrap();
        let good = abandon(good_stage, good_file);
        let mut errors = Vec::new();
        let report = recover_tracked(
            &work,
            |path, error| errors.push((path.to_path_buf(), error.to_string())),
            |_| panic!("invalid record"),
        )
        .unwrap();
        assert_eq!(
            (
                report.processed,
                report.skipped,
                report.errors,
                report.invalid
            ),
            (1, 1, 1, 0),
            "recovery errors: {errors:?}"
        );
        assert_eq!(errors.len(), 1);
        assert!(errors[0].1.contains(bad.to_str().unwrap()));
        assert_eq!(fs::read(bad.join("unknown")).unwrap(), b"keep");
        assert!(!good.exists());
        assert!(active.path.exists());
        assert_eq!(fs::read_dir(&work).unwrap().count(), 2);
        drop(active_file);
        drop(active);
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Unfinished initialization removes empty directory but not unknown content.
    #[test]
    fn unfinished_initialization_removes_empty_directory_but_not_unknown_content() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-output-init-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        let empty = parent.join("empty");
        fs::create_dir(&empty).unwrap();
        drop(Staging {
            path: empty.join(STAGE),
            dir: empty.clone(),
            lock: None,
            journal: None,
        });
        assert!(!empty.exists());

        let occupied = parent.join("occupied");
        fs::create_dir(&occupied).unwrap();
        fs::write(occupied.join("unrelated"), b"keep").unwrap();
        drop(Staging {
            path: occupied.join(STAGE),
            dir: occupied.clone(),
            lock: None,
            journal: None,
        });
        assert_eq!(fs::read(occupied.join("unrelated")).unwrap(), b"keep");
        fs::remove_dir_all(parent).unwrap();
    }

    /// Test case: Recovery removes only recognized inactive outputs.
    #[test]
    fn recovery_removes_only_recognized_inactive_outputs() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-output-recovery-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        let (file, active) = Staging::create(&parent.join("active.png")).unwrap();
        let orphan = parent.join(".pictsumu-output-1-2-3.tmp");
        fs::create_dir(&orphan).unwrap();
        fs::write(orphan.join(MARKER), MAGIC).unwrap();
        fs::write(orphan.join(STAGE), b"partial").unwrap();
        let unknown = parent.join(".pictsumu-output-4-5-6.tmp");
        fs::create_dir(&unknown).unwrap();
        fs::write(unknown.join(MARKER), b"not ours").unwrap();

        let report = recover(&parent).unwrap();
        assert_eq!(report.recovered, 1);
        assert_eq!(report.skipped, 2);
        assert!(!orphan.exists());
        assert!(active.path.exists());
        assert!(unknown.exists());
        drop(file);
        drop(active);
        fs::remove_dir_all(&parent).unwrap();
    }

    /// Test case: Tracked staging keeps record until cleanup succeeds.
    #[test]
    fn tracked_staging_keeps_record_until_cleanup_succeeds() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-tracked-stage-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        let work = parent.join("work");
        let destination = parent.join("destination");
        fs::create_dir(&work).unwrap();
        fs::create_dir(&destination).unwrap();
        let (file, stage) = Staging::create_tracked(&destination.join("image.png"), &work).unwrap();
        let records: Vec<_> = fs::read_dir(&work)
            .unwrap()
            .map(|entry| entry.unwrap().path())
            .collect();
        assert_eq!(records.len(), 1);
        let json: serde_json::Value = serde_json::from_str(
            stage
                .journal
                .as_ref()
                .unwrap()
                .read_locked_record()
                .unwrap()
                .lines()
                .last()
                .unwrap(),
        )
        .unwrap();
        assert_eq!(json["staging"], stage.dir.to_str().unwrap());
        let marker =
            super::super::output_journal::read_locked_file(stage.lock.as_ref().unwrap()).unwrap();
        assert!(marker.contains(json["token"].as_str().unwrap()));
        drop(file);
        drop(stage);
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);

        let (file, stage) = Staging::create_tracked(&destination.join("image.png"), &work).unwrap();
        fs::write(stage.dir.join("unknown"), b"keep").unwrap();
        drop(file);
        drop(stage);
        assert_eq!(fs::read_dir(&work).unwrap().count(), 1);
        fs::remove_dir_all(parent).unwrap();
    }

    /// Test case: Recovery preserves unknown content and symbolic links.
    #[cfg(unix)]
    #[test]
    fn recovery_preserves_unknown_content_and_symbolic_links() {
        use std::os::unix::fs::symlink;
        let parent =
            std::env::temp_dir().join(format!("pictsumu-output-unknown-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        let completed = parent.join("finished.png");
        fs::write(&completed, b"original image").unwrap();
        let unknown = parent.join(".pictsumu-output-10-20-30.tmp");
        fs::create_dir(&unknown).unwrap();
        fs::write(unknown.join(MARKER), MAGIC).unwrap();
        fs::write(unknown.join(STAGE), b"partial").unwrap();
        fs::write(unknown.join("other"), b"retain").unwrap();
        let linked = parent.join(".pictsumu-output-11-21-31.tmp");
        fs::create_dir(&linked).unwrap();
        fs::write(linked.join(MARKER), MAGIC).unwrap();
        symlink(&completed, linked.join(STAGE)).unwrap();
        let report = recover(&parent).unwrap();
        assert_eq!((report.recovered, report.skipped, report.errors), (0, 2, 0));
        assert_eq!(fs::read(&completed).unwrap(), b"original image");
        assert_eq!(fs::read(unknown.join("other")).unwrap(), b"retain");
        assert!(fs::symlink_metadata(linked.join(STAGE))
            .unwrap()
            .file_type()
            .is_symlink());
        fs::remove_dir_all(parent).unwrap();
    }

    /// Test case: Recovery skips another process and recovers after termination.
    #[test]
    fn recovery_skips_another_process_and_recovers_after_termination() {
        use std::{
            process::Command,
            thread,
            time::{Duration, Instant},
        };
        const CHILD_DIR: &str = "PICTSUMU_TEST_OUTPUT_RECOVERY_CHILD";
        if let Some(dir) = std::env::var_os(CHILD_DIR) {
            let parent = PathBuf::from(dir);
            let (_file, _staging) =
                Staging::create_tracked(&parent.join("image.png"), &parent.join("work")).unwrap();
            fs::write(parent.join("ready"), b"ready").unwrap();
            loop {
                thread::sleep(Duration::from_secs(1));
            }
        }
        struct ChildGuard(std::process::Child);
        impl Drop for ChildGuard {
            /// 試験が所有する子プロセスを停止し、終了を回収する。
            fn drop(&mut self) {
                let _ = self.0.kill();
                let _ = self.0.wait();
            }
        }
        let parent =
            std::env::temp_dir().join(format!("pictsumu-output-process-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        fs::create_dir(parent.join("work")).unwrap();
        let mut child = ChildGuard(Command::new(std::env::current_exe().unwrap())
            .args(["--exact", "work::output_recovery::tests::recovery_skips_another_process_and_recovers_after_termination"])
            .env(CHILD_DIR, &parent).spawn().unwrap());
        let deadline = Instant::now() + Duration::from_secs(15);
        while !parent.join("ready").exists() && Instant::now() < deadline {
            assert!(
                child.0.try_wait().unwrap().is_none(),
                "child exited before staging"
            );
            thread::sleep(Duration::from_millis(20));
        }
        assert!(
            parent.join("ready").exists(),
            "child did not finish staging"
        );
        let records: Vec<_> = fs::read_dir(parent.join("work"))
            .unwrap()
            .map(|entry| entry.unwrap().path())
            .collect();
        assert_eq!(records.len(), 1);
        let record = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&records[0])
            .unwrap();
        assert!(
            record.try_lock().is_err(),
            "record should be locked by the child"
        );
        let active = recover(&parent).unwrap();
        assert_eq!((active.recovered, active.skipped, active.errors), (0, 1, 0));
        child.0.kill().unwrap();
        child.0.wait().unwrap();
        record.try_lock().unwrap();
        let content: serde_json::Value = serde_json::from_str(
            super::super::output_journal::read_locked_file(&record)
                .unwrap()
                .lines()
                .last()
                .unwrap(),
        )
        .unwrap();
        assert!(Path::new(content["staging"].as_str().unwrap())
            .join(STAGE)
            .exists());
        drop(record);
        let record_name = records[0].file_name().unwrap().to_str().unwrap();
        let pending =
            super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                .unwrap()
                .unwrap();
        let verified = verify_tracked_stage(pending)
            .unwrap()
            .expect("matching marker");
        assert!(
            super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                .unwrap()
                .is_none()
        );
        #[cfg(target_os = "linux")]
        {
            use std::os::unix::fs::MetadataExt;
            let moved = parent.with_extension("moved");
            fs::rename(&parent, &moved).unwrap();
            fs::create_dir(&parent).unwrap();
            let stage_name = Path::new(content["staging"].as_str().unwrap())
                .file_name()
                .unwrap();
            fs::create_dir(parent.join(stage_name)).unwrap();
            let anchored = super::super::safe_directory::open_child_directory(
                &verified._parent,
                Path::new(stage_name),
            )
            .unwrap();
            assert_eq!(
                anchored.metadata().unwrap().ino(),
                verified._directory.metadata().unwrap().ino()
            );
            assert_ne!(
                anchored.metadata().unwrap().ino(),
                fs::metadata(parent.join(stage_name)).unwrap().ino()
            );
            fs::remove_dir_all(&parent).unwrap();
            fs::rename(&moved, &parent).unwrap();
        }
        drop(verified);
        #[cfg(target_os = "linux")]
        {
            use std::os::unix::fs::PermissionsExt;
            let stage = Path::new(content["staging"].as_str().unwrap());
            fs::set_permissions(stage, fs::Permissions::from_mode(0o777)).unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).unwrap().is_none());
            assert!(stage.join(STAGE).exists());
            fs::set_permissions(stage, fs::Permissions::from_mode(0o700)).unwrap();
        }
        #[cfg(windows)]
        {
            let stage = Path::new(content["staging"].as_str().unwrap());
            let original = parent.join("original-output");
            fs::rename(stage.join(STAGE), &original).unwrap();
            fs::write(stage.join(STAGE), b"replacement").unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).unwrap().is_none());
            assert_eq!(fs::read(stage.join(STAGE)).unwrap(), b"replacement");
            fs::remove_file(stage.join(STAGE)).unwrap();
            fs::rename(original, stage.join(STAGE)).unwrap();
        }
        #[cfg(any(target_os = "linux", windows))]
        {
            let saved_record = fs::read(&records[0]).unwrap();
            let mut incomplete = content.clone();
            incomplete.as_object_mut().unwrap().remove("identity");
            incomplete
                .as_object_mut()
                .unwrap()
                .remove("output_identity");
            fs::write(&records[0], serde_json::to_vec(&incomplete).unwrap()).unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).unwrap().is_none());
            fs::write(&records[0], saved_record).unwrap();
            let stage = Path::new(content["staging"].as_str().unwrap());
            let original = parent.join("original-stage");
            fs::rename(stage, &original).unwrap();
            fs::create_dir(stage).unwrap();
            fs::copy(original.join(MARKER), stage.join(MARKER)).unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).unwrap().is_none());
            fs::remove_dir_all(stage).unwrap();
            fs::rename(original, stage).unwrap();
        }
        let marker_path = Path::new(content["staging"].as_str().unwrap()).join(MARKER);
        fs::write(&marker_path, b"different owner").unwrap();
        let pending =
            super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                .unwrap()
                .unwrap();
        assert!(verify_tracked_stage(pending).unwrap().is_none());
        #[cfg(target_os = "linux")]
        {
            use std::os::unix::fs::symlink;
            let unrelated = parent.join("unrelated");
            fs::write(&unrelated, b"keep").unwrap();
            fs::remove_file(&marker_path).unwrap();
            symlink(&unrelated, &marker_path).unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).is_err());
            assert_eq!(fs::read(unrelated).unwrap(), b"keep");
        }
        let inactive = recover(&parent).unwrap();
        assert_eq!(
            (inactive.recovered, inactive.skipped, inactive.errors),
            (0, 1, 0)
        );
        assert!(
            records[0].exists(),
            "legacy recovery does not yet process the record"
        );
        #[cfg(windows)]
        {
            let mut marker = MAGIC.to_vec();
            marker.extend_from_slice(content["token"].as_str().unwrap().as_bytes());
            marker.push(b'\n');
            fs::write(&marker_path, &marker).unwrap();
            let unknown = Path::new(content["staging"].as_str().unwrap()).join("unknown");
            fs::write(&unknown, b"preserve").unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            assert!(verify_tracked_stage(pending).unwrap().is_none());
            assert_eq!(fs::read(&unknown).unwrap(), b"preserve");
            assert!(records[0].exists());
            let mut recovery_errors = Vec::new();
            let report = recover_tracked(
                &parent.join("work"),
                |path, error| {
                    recovery_errors.push((path.to_path_buf(), error.to_string()));
                },
                |_| panic!("invalid record"),
            )
            .unwrap();
            assert_eq!((report.processed, report.errors), (0, 1));
            assert_eq!(recovery_errors.len(), 1);
            assert_eq!(recovery_errors[0].0, records[0]);
            assert!(recovery_errors[0]
                .1
                .contains(unknown.parent().unwrap().to_str().unwrap()));
            assert_eq!(fs::read(&unknown).unwrap(), b"preserve");
            fs::remove_file(&unknown).unwrap();
            let pending =
                super::super::output_journal::inspect_record(&parent.join("work"), record_name)
                    .unwrap()
                    .unwrap();
            let verified = verify_tracked_stage(pending).unwrap().unwrap();
            match fs::write(&unknown, b"preserve") {
                Ok(()) => {
                    assert!(verified.delete().is_err());
                    assert!(records[0].exists());
                    assert_eq!(fs::read(&unknown).unwrap(), b"preserve");
                    assert_eq!(fs::read(&marker_path).unwrap(), marker);
                    fs::remove_file(&unknown).unwrap();
                }
                Err(error) => {
                    assert!(
                        error.kind() == io::ErrorKind::PermissionDenied
                            || error.raw_os_error() == Some(32)
                    );
                    drop(verified);
                }
            }
            let report = recover_tracked(
                &parent.join("work"),
                |_, e| panic!("recovery error: {e}"),
                |_| panic!("invalid record"),
            )
            .unwrap();
            assert_eq!(
                (
                    report.processed,
                    report.skipped,
                    report.errors,
                    report.invalid
                ),
                (1, 0, 0, 0)
            );
            assert!(!records[0].exists());
            assert!(!Path::new(content["staging"].as_str().unwrap()).exists());
        }
        fs::remove_dir_all(parent).unwrap();
    }
}
