//! Desktop 管理入力の共有ロックと子プロセス終了時の解放を検証する。

mod support;

use std::{
    fs::{self, OpenOptions},
    process::{Command, Stdio},
    thread,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

/// テスト用ファイルへの排他ロックが取得可能か確認する。
#[cfg(unix)]
fn exclusive(file: &std::fs::File) -> bool {
    use std::os::fd::AsRawFd;
    let mut lock: libc::flock = unsafe { std::mem::zeroed() };
    lock.l_type = libc::F_WRLCK as _;
    lock.l_whence = libc::SEEK_SET as _;
    unsafe { libc::fcntl(file.as_raw_fd(), libc::F_SETLK, &lock) == 0 }
}

/// テスト用ファイルのロックを解除する。
#[cfg(unix)]
fn unlock(file: &std::fs::File) {
    use std::os::fd::AsRawFd;
    let mut lock: libc::flock = unsafe { std::mem::zeroed() };
    lock.l_type = libc::F_UNLCK as _;
    lock.l_whence = libc::SEEK_SET as _;
    assert_eq!(
        unsafe { libc::fcntl(file.as_raw_fd(), libc::F_SETLK, &lock) },
        0
    );
}

/// テスト用ファイルへの排他ロックが取得可能か確認する。
#[cfg(windows)]
fn exclusive(file: &std::fs::File) -> bool {
    match file.try_lock() {
        Ok(()) => true,
        Err(std::fs::TryLockError::WouldBlock) => false,
        Err(error) => panic!("cannot test input lock: {error}"),
    }
}

/// テスト用ファイルのロックを解除する。
#[cfg(windows)]
fn unlock(file: &std::fs::File) {
    use std::os::windows::io::AsRawHandle;
    #[link(name = "kernel32")]
    extern "system" {
        /// 指定したファイルのバイト範囲ロックを解除する。
        fn UnlockFile(
            handle: *mut std::ffi::c_void,
            low: u32,
            high: u32,
            low_len: u32,
            high_len: u32,
        ) -> i32;
    }
    assert_ne!(
        unsafe { UnlockFile(file.as_raw_handle(), 0, 0, u32::MAX, u32::MAX) },
        0
    );
}

/// Test case: Child holds shared input lock before request until exit.
#[test]
fn child_holds_shared_input_lock_before_request_until_exit() {
    let root = support::manifest_dir()
        .join("../../test-reports")
        .join(format!(
            "desktop-input-lock-{}-{}",
            std::process::id(),
            SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
    fs::create_dir_all(&root).unwrap();
    let marker = root.join(".input-owners.lock");
    fs::write(&marker, b"PicTsumu Desktop inputs v1\n").unwrap();
    let file = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&marker)
        .unwrap();
    let mut child = Command::new(support::cli_path())
        .args([
            "--desktop-parent-pipe",
            "--desktop-request-stdin",
            "--desktop-input-lock",
        ])
        .arg(&marker)
        .args(["thumbnail", "-"])
        .stdin(Stdio::piped())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()
        .unwrap();
    let deadline = Instant::now() + Duration::from_secs(5);
    while exclusive(&file) {
        unlock(&file);
        assert!(
            child.try_wait().unwrap().is_none(),
            "child exited before obtaining input lock"
        );
        assert!(Instant::now() < deadline, "child did not obtain input lock");
        thread::sleep(Duration::from_millis(10));
    }
    drop(child.stdin.take());
    assert!(!child.wait().unwrap().success());
    assert!(exclusive(&file));
    unlock(&file);
    drop(file);
    fs::remove_dir_all(root).unwrap();
}
