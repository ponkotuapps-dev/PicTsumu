//! アプリ管理作業領域に置く、出力 staging の回収記録。
//! 記録の検査はアプリ管理領域を前提とする。共有保存先の回収には未接続。
use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read, Write},
    path::{Component, Path, PathBuf},
};

/// 記録ファイルをロックしたまま保持する。クラッシュ時は記録を残す。
pub struct OutputJournal {
    path: PathBuf,
    file: File,
    token: String,
    #[cfg(any(target_os = "linux", windows))]
    staging: PathBuf,
    #[cfg(any(target_os = "linux", windows))]
    stage_identity: Option<StageIdentity>,
}

/// 作成時のファイルシステム上のディレクトリ識別子。
#[derive(Clone, Copy, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub(crate) struct StageIdentity {
    pub device: u64,
    pub inode: u64,
}

/// 回収候補の記録を、他の処理が使用できないようロックして保持する。
pub struct PendingOutput {
    /// 回収候補として記録された staging ディレクトリ。
    pub staging: PathBuf,
    /// 記録と staging の所有マーカーを照合するトークン。
    pub token: String,
    #[cfg_attr(not(any(target_os = "linux", windows)), allow(dead_code))]
    pub(crate) identity: Option<StageIdentity>,
    #[cfg_attr(not(any(target_os = "linux", windows)), allow(dead_code))]
    pub(crate) output_identity: Option<StageIdentity>,
    path: PathBuf,
    _lock: File,
}

/// 記録列挙の結果。処理できなかった記録は削除しない。
#[derive(Debug, Default)]
pub struct ScanReport {
    /// 処理関数が成功した記録の数。
    pub processed: u64,
    /// 使用中、消滅済み、または処理関数が見送った記録の数。
    pub skipped: u64,
    /// 取得・処理時にエラーとなった記録の数。
    pub errors: u64,
    /// 内容または名前が不正で回収できない記録の数。
    pub invalid: u64,
}

enum RecordStatus {
    Pending(PendingOutput),
    BusyOrGone,
    Invalid,
}

// Windows enforces the byte-range lock on reads through other handles.
/// 既にロックを保持しているファイルから記録内容を読み取る。
#[cfg(test)]
pub(super) fn read_locked_file(mut file: &File) -> io::Result<String> {
    use std::io::{Seek, SeekFrom};

    file.seek(SeekFrom::Start(0))?;
    let mut contents = String::new();
    file.read_to_string(&mut contents)?;
    Ok(contents)
}

/// 管理領域の記録を１件ずつロックして渡し、各処理の完了後に解放する。
/// 処理関数は回収した場合に true、対象外として残した場合に false を返す。
/// 取得・処理の失敗は対象のパスとともに通知してから、残りの処理を続ける。
pub fn visit_records(
    work_dir: &Path,
    mut visit: impl FnMut(PendingOutput) -> io::Result<bool>,
    mut on_error: impl FnMut(&Path, &io::Error),
    mut on_invalid: impl FnMut(&Path),
) -> io::Result<ScanReport> {
    let mut report = ScanReport::default();
    for entry in fs::read_dir(work_dir)? {
        let entry = match entry {
            Ok(v) => v,
            Err(error) => {
                on_error(work_dir, &error);
                report.errors += 1;
                continue;
            }
        };
        let name = entry.file_name();
        let Some(name) = name.to_str() else { continue };
        if !name.starts_with(".pictsumu-output-record-") || !name.ends_with(".json") {
            continue;
        }
        match inspect_record_status(work_dir, name) {
            Ok(RecordStatus::Pending(record)) => match visit(record) {
                Ok(true) => report.processed += 1,
                Ok(false) => report.skipped += 1,
                Err(error) => {
                    on_error(&work_dir.join(name), &error);
                    report.errors += 1;
                }
            },
            Ok(RecordStatus::BusyOrGone) => report.skipped += 1,
            Ok(RecordStatus::Invalid) => {
                report.invalid += 1;
                on_invalid(&work_dir.join(name));
            }
            Err(error) => {
                on_error(&work_dir.join(name), &error);
                report.errors += 1;
            }
        }
    }
    Ok(report)
}

/// 指定した記録を検査し、使用中・不正な記録は対象外とする。
/// 作業領域はアプリが管理し、他者が同時に変更しないことを前提とする。
pub fn inspect_record(work_dir: &Path, name: &str) -> io::Result<Option<PendingOutput>> {
    match inspect_record_status(work_dir, name)? {
        RecordStatus::Pending(record) => Ok(Some(record)),
        RecordStatus::BusyOrGone | RecordStatus::Invalid => Ok(None),
    }
}

/// 回収記録を検査して、ロック付き候補・使用中または消失・不正を区別する。
fn inspect_record_status(work_dir: &Path, name: &str) -> io::Result<RecordStatus> {
    let Some(suffix) = name
        .strip_prefix(".pictsumu-output-record-")
        .and_then(|v| v.strip_suffix(".json"))
    else {
        return Ok(RecordStatus::Invalid);
    };
    if suffix.split('-').count() != 3
        || !suffix
            .split('-')
            .all(|v| !v.is_empty() && v.bytes().all(|c| c.is_ascii_digit()))
    {
        return Ok(RecordStatus::Invalid);
    }
    let path = work_dir.join(name);
    match fs::symlink_metadata(&path) {
        Ok(m) if m.is_file() && !m.file_type().is_symlink() => (),
        Ok(_) => return Ok(RecordStatus::Invalid),
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(RecordStatus::BusyOrGone),
        Err(e) => return Err(e),
    }
    let mut file = match OpenOptions::new().read(true).write(true).open(&path) {
        Ok(file) => file,
        Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(RecordStatus::BusyOrGone),
        Err(e) => return Err(e),
    };
    match file.try_lock() {
        Ok(()) => (),
        Err(std::fs::TryLockError::WouldBlock) => return Ok(RecordStatus::BusyOrGone),
        Err(std::fs::TryLockError::Error(error)) => return Err(error),
    }
    let mut bytes = Vec::new();
    // The journal holds up to three complete snapshots, including escaped paths.
    (&mut file).take(65_537).read_to_end(&mut bytes)?;
    if bytes.len() > 65_536 {
        return Ok(RecordStatus::Invalid);
    }
    #[derive(serde::Deserialize)]
    #[serde(deny_unknown_fields)]
    struct Record {
        version: u32,
        staging: String,
        token: String,
        #[serde(default)]
        identity: Option<StageIdentity>,
        #[serde(default)]
        output_identity: Option<StageIdentity>,
    }
    let mut latest: Option<Record> = None;
    for part in bytes.split_inclusive(|byte| *byte == b'\n') {
        let complete = part.ends_with(b"\n");
        let parsed = serde_json::from_slice::<Record>(part);
        let record = match parsed {
            Ok(record) => record,
            Err(_) if !complete && latest.is_some() => break,
            Err(_) => return Ok(RecordStatus::Invalid),
        };
        if record.output_identity.is_some() && record.identity.is_none() {
            return Ok(RecordStatus::Invalid);
        }
        if let Some(previous) = &latest {
            if record.version != previous.version
                || record.staging != previous.staging
                || record.token != previous.token
                || (previous.identity.is_some() && record.identity != previous.identity)
                || (previous.output_identity.is_some()
                    && record.output_identity != previous.output_identity)
            {
                return Ok(RecordStatus::Invalid);
            }
        }
        latest = Some(record);
    }
    let Some(record) = latest else {
        return Ok(RecordStatus::Invalid);
    };
    let staging = PathBuf::from(record.staging);
    if record.version != 1
        || record.token.len() != 64
        || !record
            .token
            .bytes()
            .all(|c| c.is_ascii_digit() || (b'a'..=b'f').contains(&c))
        || !staging.is_absolute()
        || staging
            .components()
            .any(|part| part == Component::ParentDir)
        || staging.file_name().and_then(|v| v.to_str())
            != Some(format!(".pictsumu-output-{suffix}.tmp").as_str())
    {
        return Ok(RecordStatus::Invalid);
    }
    Ok(RecordStatus::Pending(PendingOutput {
        staging,
        token: record.token,
        identity: record.identity,
        output_identity: record.output_identity,
        path,
        _lock: file,
    }))
}

impl PendingOutput {
    /// 対応する staging の回収完了後にだけ、ロックを保持して記録を削除する。
    pub fn complete(self) -> io::Result<()> {
        remove_record(&self.path)
    }
}

/// 処理完了した回収記録を削除する。
fn remove_record(path: &Path) -> io::Result<()> {
    fs::remove_file(path)?;
    sync_directory(path.parent().ok_or_else(|| {
        io::Error::new(
            io::ErrorKind::InvalidInput,
            "record has no parent directory",
        )
    })?)
}

/// 記録の変更に伴う親ディレクトリの同期を OS に応じて処理する。
#[cfg(unix)]
fn sync_directory(path: &Path) -> io::Result<()> {
    File::open(path)?.sync_all()
}

// Windows でのディレクトリ同期は別途実装・検証が必要。
/// 記録の変更に伴う親ディレクトリの同期を OS に応じて処理する。
#[cfg(not(unix))]
fn sync_directory(_path: &Path) -> io::Result<()> {
    Ok(())
}

impl OutputJournal {
    /// 取得済みのロックを使って回収記録の内容を読み込む。
    #[cfg(test)]
    pub(super) fn read_locked_record(&self) -> io::Result<String> {
        read_locked_file(&self.file)
    }

    /// 呼出し側が一意に選んだ staging の絶対パスを、新規記録として同期する。
    /// `work_dir` はアプリが管理するディレクトリでなければならない。
    pub fn create(work_dir: &Path, staging: &Path) -> io::Result<Self> {
        if !staging.is_absolute() {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "staging path must be absolute",
            ));
        }
        let name = staging
            .file_name()
            .and_then(|v| v.to_str())
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "invalid staging name"))?;
        let suffix = name
            .strip_prefix(".pictsumu-output-")
            .and_then(|v| v.strip_suffix(".tmp"))
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "invalid staging name"))?;
        if suffix.split('-').count() != 3
            || !suffix
                .split('-')
                .all(|v| !v.is_empty() && v.bytes().all(|c| c.is_ascii_digit()))
        {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid staging name",
            ));
        }
        let stage_path = staging.to_str().ok_or_else(|| {
            io::Error::new(io::ErrorKind::InvalidInput, "staging path is not UTF-8")
        })?;
        let token = super::secure_random::token()?
            .iter()
            .map(|byte| format!("{byte:02x}"))
            .collect::<String>();
        let path = work_dir.join(format!(".pictsumu-output-record-{suffix}.json"));
        let mut file = OpenOptions::new()
            .read(true)
            .write(true)
            .create_new(true)
            .open(&path)?;
        let result = (|| {
            file.try_lock().map_err(io::Error::other)?;
            serde_json::to_writer(
                &mut file,
                &serde_json::json!({"version": 1, "staging": stage_path, "token": token}),
            )?;
            file.write_all(b"\n")?;
            file.sync_all()?;
            sync_directory(work_dir)
        })();
        if let Err(error) = result {
            drop(file);
            let _ = fs::remove_file(&path);
            return Err(error);
        }
        Ok(Self {
            path,
            file,
            token,
            #[cfg(any(target_os = "linux", windows))]
            staging: staging.to_path_buf(),
            #[cfg(any(target_os = "linux", windows))]
            stage_identity: None,
        })
    }

    /// 作成したディレクトリの識別子を記録し、マーカー作成前に同期する。
    #[cfg(any(target_os = "linux", windows))]
    pub(crate) fn bind_staging(&mut self) -> io::Result<()> {
        use std::io::Seek;
        #[cfg(target_os = "linux")]
        use std::os::unix::fs::MetadataExt;
        #[cfg(target_os = "linux")]
        let directory = super::safe_directory::open_created_directory(&self.staging)?;
        #[cfg(target_os = "linux")]
        let metadata = directory.metadata()?;
        #[cfg(target_os = "linux")]
        let identity = StageIdentity {
            device: metadata.dev(),
            inode: metadata.ino(),
        };
        #[cfg(windows)]
        let (_, identity) = super::windows_directory::open_with_identity(&self.staging)?;
        #[cfg(any(target_os = "linux", windows))]
        {
            self.stage_identity = Some(identity);
        }
        self.file.seek(std::io::SeekFrom::End(0))?;
        serde_json::to_writer(
            &mut self.file,
            &serde_json::json!({
                "version": 1, "staging": self.staging, "token": self.token, "identity": identity
            }),
        )?;
        self.file.write_all(b"\n")?;
        self.file.sync_all()
    }

    /// 出力ファイルの識別子を、描画を始める前に記録する。
    #[cfg(any(target_os = "linux", windows))]
    pub(crate) fn bind_output(&mut self, file: &File) -> io::Result<()> {
        use std::io::Seek;
        let identity = self
            .stage_identity
            .ok_or_else(|| io::Error::other("staging identity missing"))?;
        #[cfg(windows)]
        let output_identity = super::windows_directory::file_identity(file)?;
        #[cfg(target_os = "linux")]
        let output_identity = {
            use std::os::unix::fs::MetadataExt;
            let metadata = file.metadata()?;
            StageIdentity {
                device: metadata.dev(),
                inode: metadata.ino(),
            }
        };
        self.file.seek(std::io::SeekFrom::End(0))?;
        serde_json::to_writer(
            &mut self.file,
            &serde_json::json!({
                "version": 1, "staging": self.staging, "token": self.token,
                "identity": identity, "output_identity": output_identity
            }),
        )?;
        self.file.write_all(b"\n")?;
        self.file.sync_all()
    }

    /// staging に書き込む照合用トークン。
    pub(crate) fn token(&self) -> &str {
        &self.token
    }

    /// staging の回収が終わった場合にだけ呼び、記録を削除する。
    pub fn complete(self) -> io::Result<()> {
        // ロックを保持したまま名前を削除し、削除後にハンドルを閉じる。
        let result = remove_record(&self.path);
        drop(self.file);
        result
    }
}

#[cfg(test)]
mod tests {
    //! 回収記録の追記中断・ロック・列挙と完了時の削除を検証する。
    use super::*;

    /// Test case: Torn append retains previous snapshot and rejects changed identity.
    #[cfg(target_os = "linux")]
    #[test]
    fn torn_append_retains_previous_snapshot_and_rejects_changed_identity() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-journal-torn-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let stage = root.join(".pictsumu-output-1-2-3.tmp");
        let mut journal = OutputJournal::create(&root, &stage).unwrap();
        fs::create_dir(&stage).unwrap();
        journal.bind_staging().unwrap();
        drop(journal);
        let name = ".pictsumu-output-record-1-2-3.json";
        let path = root.join(name);
        let complete = fs::read(&path).unwrap();
        assert_eq!(complete.iter().filter(|&&byte| byte == b'\n').count(), 2);
        let mut torn = complete.clone();
        torn.extend_from_slice(b"{\"version\":1,\"staging\":");
        fs::write(&path, &torn).unwrap();
        let pending = inspect_record(&root, name).unwrap().unwrap();
        assert!(pending.identity.is_some());
        assert!(pending.output_identity.is_none());
        drop(pending);
        let original: serde_json::Value =
            serde_json::from_slice(complete.split(|&v| v == b'\n').nth(1).unwrap()).unwrap();
        for field in [
            "token",
            "identity",
            "missing_identity",
            "output_without_stage",
        ] {
            let mut bad = original.clone();
            match field {
                "token" => bad["token"] = serde_json::Value::String("a".repeat(64)),
                "identity" => bad["identity"]["inode"] = serde_json::json!(u64::MAX),
                "missing_identity" => {
                    bad.as_object_mut().unwrap().remove("identity");
                }
                "output_without_stage" => {
                    bad.as_object_mut().unwrap().remove("identity");
                    bad["output_identity"] = serde_json::json!({"device": 1, "inode": 2});
                }
                _ => unreachable!(),
            }
            let mut altered = complete.clone();
            altered.extend_from_slice(&serde_json::to_vec(&bad).unwrap());
            altered.push(b'\n');
            fs::write(&path, altered).unwrap();
            assert!(
                inspect_record(&root, name).unwrap().is_none(),
                "field {field}"
            );
        }
        let mut with_output = original;
        with_output["output_identity"] = serde_json::json!({"device": 1, "inode": 2});
        let mut altered = complete;
        altered.extend_from_slice(&serde_json::to_vec(&with_output).unwrap());
        altered.push(b'\n');
        with_output["output_identity"]["inode"] = serde_json::json!(3);
        altered.extend_from_slice(&serde_json::to_vec(&with_output).unwrap());
        altered.push(b'\n');
        fs::write(&path, altered).unwrap();
        assert!(inspect_record(&root, name).unwrap().is_none());
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Process death during append preserves last complete snapshot.
    #[cfg(target_os = "linux")]
    #[test]
    fn process_death_during_append_preserves_last_complete_snapshot() {
        use std::{
            os::unix::fs::MetadataExt,
            process::Command,
            thread,
            time::{Duration, Instant, SystemTime, UNIX_EPOCH},
        };
        const CHILD: &str = "PICTSUMU_TEST_JOURNAL_APPEND_CHILD";
        if let Some(path) = std::env::var_os(CHILD) {
            let root = PathBuf::from(path);
            let stage = root.join(".pictsumu-output-1-2-3.tmp");
            let mut journal = OutputJournal::create(&root, &stage).unwrap();
            fs::create_dir(&stage).unwrap();
            journal.bind_staging().unwrap();
            let output = File::create(stage.join("output.tmp")).unwrap();
            journal.bind_output(&output).unwrap();
            journal
                .file
                .write_all(b"{\"version\":1,\"staging\":")
                .unwrap();
            journal.file.sync_all().unwrap();
            fs::write(root.join("ready"), b"ready").unwrap();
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
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let root = std::env::temp_dir().join(format!(
            "pictsumu-journal-death-{}-{nonce}",
            std::process::id()
        ));
        fs::create_dir(&root).unwrap();
        let mut child = ChildGuard(Command::new(std::env::current_exe().unwrap())
            .args(["--exact", "work::output_journal::tests::process_death_during_append_preserves_last_complete_snapshot"])
            .env(CHILD, &root).spawn().unwrap());
        let deadline = Instant::now() + Duration::from_secs(20);
        while !root.join("ready").exists() && Instant::now() < deadline {
            assert!(
                child.0.try_wait().unwrap().is_none(),
                "child exited before partial append"
            );
            thread::sleep(Duration::from_millis(20));
        }
        assert!(
            root.join("ready").exists(),
            "child did not finish partial append"
        );
        let name = ".pictsumu-output-record-1-2-3.json";
        assert!(inspect_record(&root, name).unwrap().is_none());
        child.0.kill().unwrap();
        child.0.wait().unwrap();
        let pending = inspect_record(&root, name).unwrap().unwrap();
        let metadata = fs::metadata(pending.staging.join("output.tmp")).unwrap();
        let identity = pending.output_identity.unwrap();
        assert_eq!(
            (identity.device, identity.inode),
            (metadata.dev(), metadata.ino())
        );
        assert!(fs::read(root.join(name))
            .unwrap()
            .ends_with(b"{\"version\":1,\"staging\":"));
        drop(pending);
        fs::remove_dir_all(root).unwrap();
    }
    /// Test case: Scan skips active and invalid records and continues after failure.
    #[test]
    fn scan_skips_active_and_invalid_records_and_continues_after_failure() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-journal-scan-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let active =
            OutputJournal::create(&root, &root.join(".pictsumu-output-1-1-1.tmp")).unwrap();
        drop(OutputJournal::create(&root, &root.join(".pictsumu-output-2-2-2.tmp")).unwrap());
        drop(OutputJournal::create(&root, &root.join(".pictsumu-output-3-3-3.tmp")).unwrap());
        drop(OutputJournal::create(&root, &root.join(".pictsumu-output-5-5-5.tmp")).unwrap());
        fs::write(root.join(".pictsumu-output-record-4-4-4.json"), b"broken").unwrap();
        fs::write(root.join("unrelated"), b"keep").unwrap();
        let mut errors = Vec::new();
        let mut invalid = Vec::new();
        let report = visit_records(
            &root,
            |record| {
                if record.staging.ends_with(".pictsumu-output-2-2-2.tmp") {
                    Err(io::Error::other("simulated failure"))
                } else if record.staging.ends_with(".pictsumu-output-3-3-3.tmp") {
                    Ok(false)
                } else {
                    Ok(true)
                }
            },
            |path, error| errors.push((path.to_path_buf(), error.to_string())),
            |path| invalid.push(path.to_path_buf()),
        )
        .unwrap();
        assert_eq!(
            (
                report.processed,
                report.skipped,
                report.errors,
                report.invalid
            ),
            (1, 2, 1, 1)
        );
        assert_eq!(
            invalid,
            vec![root.join(".pictsumu-output-record-4-4-4.json")]
        );
        assert_eq!(
            errors,
            vec![(
                root.join(".pictsumu-output-record-2-2-2.json"),
                "simulated failure".to_string()
            )]
        );
        assert_eq!(fs::read(root.join("unrelated")).unwrap(), b"keep");
        assert_eq!(fs::read_dir(&root).unwrap().count(), 6);
        drop(active);
        fs::remove_dir_all(root).unwrap();
    }
    /// Test case: Record persists unless explicitly completed and never overwrites.
    #[test]
    fn record_persists_unless_explicitly_completed_and_never_overwrites() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-journal-test-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let stage = root.join(".pictsumu-output-1-2-3.tmp");
        let record = root.join(".pictsumu-output-record-1-2-3.json");
        let first = OutputJournal::create(&root, &stage).unwrap();
        let name = record.file_name().unwrap().to_str().unwrap();
        assert!(inspect_record(&root, name).unwrap().is_none());
        let second_handle = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&record)
            .unwrap();
        assert!(second_handle.try_lock().is_err());
        assert!(OutputJournal::create(&root, &stage).is_err());
        let stored: serde_json::Value =
            serde_json::from_str(&first.read_locked_record().unwrap()).unwrap();
        assert_eq!(stored["version"], 1);
        assert_eq!(stored["staging"], stage.to_str().unwrap());
        drop(first);
        assert!(record.exists());
        let pending = inspect_record(&root, name).unwrap().unwrap();
        assert_eq!(pending.staging, stage);
        assert!(inspect_record(&root, name).unwrap().is_none());
        pending.complete().unwrap();
        assert!(!record.exists());
        fs::write(
            &record,
            r#"{"version":1,"staging":"/tmp/.pictsumu-output-9-9-9.tmp"}"#,
        )
        .unwrap();
        assert!(inspect_record(&root, name).unwrap().is_none());
        fs::remove_file(&record).unwrap();
        OutputJournal::create(&root, &stage)
            .unwrap()
            .complete()
            .unwrap();
        assert!(!record.exists());
        assert!(OutputJournal::create(&root, Path::new("relative")).is_err());
        fs::remove_dir(root).unwrap();
    }
}
