//! 中止可能な一時出力と最終ファイルの確定。
use super::platform::{native_path, NativeChar};
use super::{cancel, output_recovery};
#[cfg(any(unix, windows))]
extern "C" {
    /// 一時ファイルを既存出力を置換せず確定するネイティブ API。
    fn pictsumu_commit_file(temporary: *const NativeChar, target: *const NativeChar) -> i32;
}
use std::{fs::File, io, path::Path};

/// Write and synchronize a temporary output, then publish it without replacement.
#[cfg(any(unix, windows))]
pub fn write_atomic(output: &Path, write: impl FnOnce(&File) -> io::Result<()>) -> io::Result<()> {
    write_atomic_with_cancel(output, None, None, write)
}

/// Publish an independently staged file only if cancellation has not won.
#[cfg(any(unix, windows))]
pub fn write_atomic_cancelable(
    output: &Path,
    cancel: &cancel::CancelToken,
    write: impl FnOnce(&File) -> io::Result<()>,
) -> io::Result<()> {
    write_atomic_with_cancel(output, Some(cancel), None, write)
}

/// Linux では匿名出力を優先し、使えなければ回収記録付き staging で確定する。
#[cfg(any(unix, windows))]
pub fn write_atomic_cancelable_tracked(
    output: &Path,
    work_dir: &Path,
    cancel: &cancel::CancelToken,
    write: impl FnOnce(&File) -> io::Result<()>,
) -> io::Result<()> {
    #[cfg(target_os = "linux")]
    {
        cancel.check()?;
        let parent = output
            .parent()
            .filter(|p| !p.as_os_str().is_empty())
            .unwrap_or(Path::new("."));
        if let Ok(source) = super::anonymous_output::AnonymousOutput::create(parent) {
            write(source.file())?;
            cancel.check()?;
            source.file().sync_all()?;
            return match cancel.publish(|| source.publish_synced(output)) {
                Ok(()) => Ok(()),
                Err(error) if anonymous_publish_can_fallback(&error) => {
                    write_atomic_from_anonymous(output, work_dir, cancel, &source)
                }
                Err(error) => Err(error),
            };
        }
    }
    write_atomic_with_cancel(output, Some(cancel), Some(work_dir), write)
}

/// 匿名ファイルの公開失敗が名前付き一時ファイルへの代替を許す種類か判定する。
#[cfg(target_os = "linux")]
fn anonymous_publish_can_fallback(error: &io::Error) -> bool {
    // EPERM, ENOENT, EACCES, EXDEV, EINVAL, ENOSYS, EOPNOTSUPP.
    matches!(error.raw_os_error(), Some(1 | 2 | 13 | 18 | 22 | 38 | 95))
}

/// 匿名出力を読み直し、記録付きの名前付き staging 経由で確定する。
/// 呼び出し側は匿名出力の公開に失敗した後、これをフォールバックとして利用できる。
#[cfg(target_os = "linux")]
pub fn write_atomic_from_anonymous(
    output: &Path,
    work_dir: &Path,
    cancel: &cancel::CancelToken,
    source: &super::anonymous_output::AnonymousOutput,
) -> io::Result<()> {
    use std::io::Seek;
    let mut input = source.file().try_clone()?;
    input.rewind()?;
    write_atomic_with_cancel(output, Some(cancel), Some(work_dir), |mut destination| {
        copy_cancelable(&mut input, &mut destination, cancel)
    })
}

/// バッファ単位で中止確認しながら一時出力をコピーする。
#[cfg(target_os = "linux")]
fn copy_cancelable(
    input: &mut impl std::io::Read,
    output: &mut impl std::io::Write,
    cancel: &cancel::CancelToken,
) -> io::Result<()> {
    let mut buffer = [0u8; 64 * 1024];
    loop {
        cancel.check()?;
        let count = input.read(&mut buffer)?;
        if count == 0 {
            return Ok(());
        }
        output.write_all(&buffer[..count])?;
    }
}

/// 中止・失敗時に未完成出力を回収し、完了時に既存出力を置換せず公開する。
#[cfg(any(unix, windows))]
fn write_atomic_with_cancel(
    output: &Path,
    cancel: Option<&cancel::CancelToken>,
    work_dir: Option<&Path>,
    write: impl FnOnce(&File) -> io::Result<()>,
) -> io::Result<()> {
    if cancel.is_some_and(|token| token.is_cancelled()) {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let (file, temporary) = match work_dir {
        Some(work_dir) => output_recovery::Staging::create_tracked(output, work_dir)?,
        None => output_recovery::Staging::create(output)?,
    };
    // Close the staging handle before cleanup on every path, including errors.
    let written = write(&file).and_then(|()| {
        if let Some(cancel) = cancel {
            cancel.check()?;
        }
        file.sync_all()
    });
    drop(file);
    written?;
    #[cfg(windows)]
    let (temporary_path, output_path) = (
        native_publication_path(&temporary.path)?,
        native_publication_path(output)?,
    );
    #[cfg(unix)]
    let (temporary_path, output_path) = (native_path(&temporary.path)?, native_path(output)?);
    let commit = || {
        if unsafe { pictsumu_commit_file(temporary_path.as_ptr(), output_path.as_ptr()) } != 0 {
            Err(io::Error::last_os_error())
        } else {
            Ok(())
        }
    };
    if let Some(token) = cancel {
        token.publish(commit)
    } else {
        commit()
    }
}

/// Windows の公開操作に使用できるネイティブパスを組み立てる。
#[cfg(windows)]
fn native_publication_path(path: &Path) -> io::Result<Vec<u16>> {
    // MoveFileExW needs a verbatim path for destinations beyond MAX_PATH.
    // Resolve the parent only, since the destination may not exist.
    let parent = path
        .parent()
        .filter(|parent| !parent.as_os_str().is_empty())
        .unwrap_or(Path::new("."));
    let name = path
        .file_name()
        .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "missing output filename"))?;
    native_path(&parent.canonicalize()?.join(name))
}

#[cfg(all(test, any(unix, windows)))]
mod publication_tests {
    //! 出力のアトミック公開・中止・代替経路・異常終了からの回収を検証する。
    use super::*;
    use std::{
        fs,
        io::Write,
        sync::{Arc, Barrier},
    };

    /// Test case: Publishes to long Unicode path without replacing output.
    #[cfg(windows)]
    #[test]
    fn publishes_to_long_unicode_path_without_replacing_output() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-long-output-{}", std::process::id()));
        let work = parent.join("work");
        let directory = parent
            .join("長い保存先".repeat(8))
            .join("a".repeat(110))
            .join("b".repeat(110));
        fs::create_dir_all(&work).unwrap();
        fs::create_dir_all(&directory).unwrap();
        let output = directory.join("出力.png");
        let token = cancel::CancelToken::new();
        write_atomic_cancelable_tracked(&output, &work, &token, |mut file| {
            file.write_all(b"first")
        })
        .unwrap();
        let second_token = cancel::CancelToken::new();
        assert!(
            write_atomic_cancelable_tracked(&output, &work, &second_token, |mut file| {
                file.write_all(b"second")
            })
            .is_err()
        );
        assert_eq!(fs::read(&output).unwrap(), b"first");
        assert_eq!(fs::read_dir(&directory).unwrap().count(), 1);
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        fs::remove_dir_all(parent).unwrap();
    }

    /// Test case: Unsupported anonymous publication falls back but collision does not.
    #[cfg(target_os = "linux")]
    #[test]
    fn unsupported_anonymous_publication_falls_back_but_collision_does_not() {
        assert!(anonymous_publish_can_fallback(
            &io::Error::from_raw_os_error(38)
        ));
        assert!(anonymous_publish_can_fallback(
            &io::Error::from_raw_os_error(13)
        ));
        assert!(!anonymous_publish_can_fallback(
            &io::Error::from_raw_os_error(17)
        ));
        assert!(!anonymous_publish_can_fallback(
            &io::Error::from_raw_os_error(5)
        ));
    }

    /// Test case: Forced exit during fallback copy leaves inspectable record.
    #[cfg(target_os = "linux")]
    #[test]
    fn forced_exit_during_fallback_copy_leaves_inspectable_record() {
        use std::{
            process::Command,
            thread,
            time::{Duration, Instant},
        };
        const CHILD: &str = "PICTSUMU_TEST_COPY_EXIT_CHILD";
        if let Some(path) = std::env::var_os(CHILD) {
            struct BlockingReader {
                root: std::path::PathBuf,
                first: bool,
            }
            impl std::io::Read for BlockingReader {
                /// テスト用コピー処理に指定条件の読み取り結果を返す。
                fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
                    if self.first {
                        self.first = false;
                        buffer[..4].copy_from_slice(b"part");
                        return Ok(4);
                    }
                    fs::write(self.root.join("ready"), b"ready")?;
                    loop {
                        thread::sleep(Duration::from_secs(1));
                    }
                }
            }
            let root = std::path::PathBuf::from(path);
            let token = cancel::CancelToken::new();
            let mut reader = BlockingReader {
                root: root.clone(),
                first: true,
            };
            let _ = write_atomic_with_cancel(
                &root.join("image.png"),
                Some(&token),
                Some(&root.join("work")),
                |mut output| copy_cancelable(&mut reader, &mut output, &token),
            );
            panic!("blocking reader returned unexpectedly");
        }
        struct ChildGuard(std::process::Child);
        impl Drop for ChildGuard {
            /// 試験が所有する子プロセスを停止し、終了を回収する。
            fn drop(&mut self) {
                let _ = self.0.kill();
                let _ = self.0.wait();
            }
        }
        let root = std::env::temp_dir().join(format!("pictsumu-copy-exit-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        fs::create_dir(root.join("work")).unwrap();
        let mut child = ChildGuard(Command::new(std::env::current_exe().unwrap())
            .args(["--exact", "work::output::publication_tests::forced_exit_during_fallback_copy_leaves_inspectable_record"])
            .env(CHILD, &root).spawn().unwrap());
        let deadline = Instant::now() + Duration::from_secs(15);
        while !root.join("ready").exists() && Instant::now() < deadline {
            assert!(child.0.try_wait().unwrap().is_none());
            thread::sleep(Duration::from_millis(10));
        }
        assert!(root.join("ready").exists(), "copy did not reach barrier");
        child.0.kill().unwrap();
        child.0.wait().unwrap();
        assert!(!root.join("image.png").exists());
        let records: Vec<_> = fs::read_dir(root.join("work"))
            .unwrap()
            .map(|e| e.unwrap().path())
            .collect();
        assert_eq!(records.len(), 1);
        let record = super::super::output_journal::inspect_record(
            &root.join("work"),
            records[0].file_name().unwrap().to_str().unwrap(),
        )
        .unwrap()
        .unwrap();
        assert_eq!(
            fs::read(record.staging.join("output.tmp")).unwrap(),
            b"part"
        );
        assert!(super::super::output_recovery::verify_tracked_stage(record)
            .unwrap()
            .is_some());
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Failed fallback read preserves existing output and cleans staging.
    #[cfg(target_os = "linux")]
    #[test]
    fn failed_fallback_read_preserves_existing_output_and_cleans_staging() {
        struct FailingReader(bool);
        impl std::io::Read for FailingReader {
            /// テスト用コピー処理に指定条件の読み取り結果を返す。
            fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
                if self.0 {
                    return Err(io::Error::other("injected read failure"));
                }
                self.0 = true;
                buffer[..4].copy_from_slice(b"part");
                Ok(4)
            }
        }
        let root =
            std::env::temp_dir().join(format!("pictsumu-copy-failure-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let work = root.join("work");
        fs::create_dir(&work).unwrap();
        let output = root.join("image.png");
        fs::write(&output, b"existing").unwrap();
        let token = cancel::CancelToken::new();
        let result =
            write_atomic_with_cancel(&output, Some(&token), Some(&work), |mut destination| {
                copy_cancelable(&mut FailingReader(false), &mut destination, &token)
            });
        assert_eq!(result.unwrap_err().to_string(), "injected read failure");
        assert_eq!(fs::read(&output).unwrap(), b"existing");
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        assert_eq!(fs::read_dir(&root).unwrap().count(), 2);
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Cancellation during fallback copy does not publish.
    #[cfg(target_os = "linux")]
    #[test]
    fn cancellation_during_fallback_copy_does_not_publish() {
        struct CancelAfterFirstRead(cancel::CancelToken);
        impl std::io::Read for CancelAfterFirstRead {
            /// テスト用コピー処理に指定条件の読み取り結果を返す。
            fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
                buffer[..4].copy_from_slice(b"data");
                assert!(self.0.cancel());
                Ok(4)
            }
        }
        let root =
            std::env::temp_dir().join(format!("pictsumu-copy-cancel-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let work = root.join("work");
        fs::create_dir(&work).unwrap();
        let output = root.join("image.png");
        let token = cancel::CancelToken::new();
        let mut source = CancelAfterFirstRead(token.clone());
        let result =
            write_atomic_with_cancel(&output, Some(&token), Some(&work), |mut destination| {
                copy_cancelable(&mut source, &mut destination, &token)
            });
        assert_eq!(result.unwrap_err().kind(), io::ErrorKind::Interrupted);
        assert!(!output.exists());
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        assert_eq!(fs::read_dir(&root).unwrap().count(), 1);
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Anonymous fallback copies without overwriting or leaving work.
    #[cfg(target_os = "linux")]
    #[test]
    fn anonymous_fallback_copies_without_overwriting_or_leaving_work() {
        let root = std::env::temp_dir().join(format!(
            "pictsumu-anonymous-fallback-{}",
            std::process::id()
        ));
        fs::create_dir(&root).unwrap();
        let work = fs::create_dir(root.join("work"))
            .map(|_| root.join("work"))
            .unwrap();
        let dest = fs::create_dir(root.join("dest"))
            .map(|_| root.join("dest"))
            .unwrap();
        let source = super::super::anonymous_output::AnonymousOutput::create(&dest).unwrap();
        source.file().write_all(&vec![42; 150_000]).unwrap();
        let target = dest.join("image.png");
        write_atomic_from_anonymous(&target, &work, &cancel::CancelToken::new(), &source).unwrap();
        assert_eq!(fs::read(&target).unwrap(), vec![42; 150_000]);
        assert!(
            write_atomic_from_anonymous(&target, &work, &cancel::CancelToken::new(), &source)
                .is_err()
        );
        assert_eq!(fs::read(&target).unwrap(), vec![42; 150_000]);
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        let stopped = cancel::CancelToken::new();
        stopped.cancel();
        assert_eq!(
            write_atomic_from_anonymous(&dest.join("cancel.png"), &work, &stopped, &source)
                .unwrap_err()
                .kind(),
            io::ErrorKind::Interrupted
        );
        assert!(!dest.join("cancel.png").exists());
        drop(source);
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Cancellation before publication removes temporary file.
    #[test]
    fn cancellation_before_publication_removes_temporary_file() {
        let path =
            std::env::temp_dir().join(format!("pictsumu-cancel-test-{}", std::process::id()));
        fs::create_dir(&path).unwrap();
        let output = path.join("output.png");
        let token = cancel::CancelToken::new();
        let peer = token.clone();
        let rendezvous = Arc::new(Barrier::new(2));
        let thread_barrier = Arc::clone(&rendezvous);
        let thread_output = output.clone();
        let worker = std::thread::spawn(move || {
            write_atomic_with_cancel(&thread_output, Some(&peer), None, |mut file| {
                file.write_all(b"partial")?;
                thread_barrier.wait();
                thread_barrier.wait();
                Ok(())
            })
        });
        rendezvous.wait();
        assert!(token.cancel());
        rendezvous.wait();
        assert_eq!(
            worker.join().unwrap().unwrap_err().kind(),
            io::ErrorKind::Interrupted
        );
        assert!(!output.exists());
        assert_eq!(fs::read_dir(&path).unwrap().count(), 0);
        let published = cancel::CancelToken::new();
        write_atomic_with_cancel(&output, Some(&published), None, |mut file| {
            file.write_all(b"complete")
        })
        .unwrap();
        assert!(!published.cancel());
        assert_eq!(fs::read(&output).unwrap(), b"complete");
        fs::remove_file(output).unwrap();
        fs::remove_dir(path).unwrap();
    }

    /// Test case: Tracked output cleans record on success failure and cancel.
    #[test]
    fn tracked_output_cleans_record_on_success_failure_and_cancel() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-tracked-output-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let work = root.join("work");
        let dest = root.join("dest");
        fs::create_dir(&work).unwrap();
        fs::create_dir(&dest).unwrap();
        let output = dest.join("image.png");
        let token = cancel::CancelToken::new();
        write_atomic_cancelable_tracked(&output, &work, &token, |mut file| {
            #[cfg(not(target_os = "linux"))]
            assert_eq!(fs::read_dir(&work)?.count(), 1);
            file.write_all(b"completed")
        })
        .unwrap();
        assert_eq!(fs::read(&output).unwrap(), b"completed");
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        let error = write_atomic_cancelable_tracked(
            &output,
            &work,
            &cancel::CancelToken::new(),
            |mut file| {
                file.write_all(b"other")?;
                Err(io::Error::other("source failed"))
            },
        )
        .unwrap_err();
        assert_eq!(error.to_string(), "source failed");
        assert_eq!(fs::read(&output).unwrap(), b"completed");
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        assert!(write_atomic_cancelable_tracked(
            &output,
            &work,
            &cancel::CancelToken::new(),
            |mut file| { file.write_all(b"replacement") }
        )
        .is_err());
        assert_eq!(fs::read(&output).unwrap(), b"completed");
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        let cancelled = cancel::CancelToken::new();
        let error = write_atomic_cancelable_tracked(
            &dest.join("cancel.png"),
            &work,
            &cancelled,
            |mut file| {
                file.write_all(b"partial")?;
                assert!(cancelled.cancel());
                Ok(())
            },
        )
        .unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
        assert!(!dest.join("cancel.png").exists());
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        fs::remove_dir_all(root).unwrap();
    }
}
