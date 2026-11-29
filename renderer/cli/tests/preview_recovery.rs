//! プレビュー作業領域の所有権・ロック・回収条件の結合試験。

mod support;

use std::{
    fs,
    path::Path,
    process::Command,
    time::{SystemTime, UNIX_EPOCH},
};

/// 指定作業ディレクトリの CLI 回収コマンドを実行し、標準出力を返す。
fn recover(dir: &Path) -> String {
    let output = Command::new(support::cli_path())
        .arg("__recover-preview")
        .arg(dir)
        .output()
        .unwrap();
    assert!(
        output.status.success(),
        "{}",
        String::from_utf8_lossy(&output.stderr)
    );
    String::from_utf8_lossy(&output.stdout).trim().to_owned()
}

/// Test case: Recovers only known owned preview contents.
#[test]
fn recovers_only_known_owned_preview_contents() {
    let parent = std::env::temp_dir().join(format!(
        "pictsumu-preview-recovery-{}-{}",
        std::process::id(),
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    fs::create_dir(&parent).unwrap();
    let run = || {
        let known = parent.join(".preview-1");
        fs::create_dir(&known).unwrap();
        fs::write(known.join("owner.lock"), b"PicTsumu Desktop preview v1\n").unwrap();
        fs::write(known.join("preview.webp"), b"old preview").unwrap();
        let tile = known.join(".pictsumu-render-1-2-3.tmp");
        fs::create_dir(&tile).unwrap();
        fs::write(tile.join("owner.lock"), b"PicTsumu render stores v1\n").unwrap();
        fs::write(tile.join("0.rgba"), b"old pixels").unwrap();
        let staging = known.join(".pictsumu-output-1-2-3.tmp");
        fs::create_dir(&staging).unwrap();
        fs::write(
            staging.join("owner.lock"),
            b"PicTsumu recoverable output v1\n",
        )
        .unwrap();
        fs::write(staging.join("output.tmp"), b"partial output").unwrap();
        assert_eq!(recover(&known), "PREVIEW CLEAN");
        assert!(!known.exists());

        let foreign = parent.join(".preview-2");
        fs::create_dir(&foreign).unwrap();
        fs::write(foreign.join("owner.lock"), b"PicTsumu Desktop preview v1\n").unwrap();
        fs::write(foreign.join("personal.txt"), b"keep").unwrap();
        assert_eq!(recover(&foreign), "PREVIEW SKIP");
        assert_eq!(fs::read(foreign.join("personal.txt")).unwrap(), b"keep");

        let legacy = parent.join(".preview-3");
        fs::create_dir(&legacy).unwrap();
        fs::write(legacy.join("preview.webp"), b"keep").unwrap();
        assert_eq!(recover(&legacy), "PREVIEW SKIP");
        assert!(legacy.join("preview.webp").exists());
    };
    let result = std::panic::catch_unwind(run);
    fs::remove_dir_all(&parent).unwrap();
    if let Err(error) = result {
        std::panic::resume_unwind(error);
    }
}

/// Test case: Live owner blocks recovery.
#[test]
fn live_owner_blocks_recovery() {
    let parent = std::env::temp_dir().join(format!("pictsumu-preview-lock-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let directory = parent.join(".preview-4");
    fs::create_dir(&directory).unwrap();
    let marker = directory.join("owner.lock");
    fs::write(&marker, b"PicTsumu Desktop preview v1\n").unwrap();
    let owner = fs::OpenOptions::new()
        .read(true)
        .write(true)
        .open(&marker)
        .unwrap();
    #[cfg(unix)]
    {
        use std::os::fd::AsRawFd;
        let lock = libc::flock {
            l_type: libc::F_RDLCK as _,
            l_whence: libc::SEEK_SET as _,
            l_start: 0,
            l_len: 0,
            l_pid: 0,
        };
        assert_ne!(
            unsafe { libc::fcntl(owner.as_raw_fd(), libc::F_SETLK, &lock) },
            -1
        );
    }
    #[cfg(windows)]
    owner.try_lock_shared().unwrap();
    assert_eq!(recover(&directory), "PREVIEW SKIP");
    drop(owner);
    assert_eq!(recover(&directory), "PREVIEW CLEAN");
    fs::remove_dir(&parent).unwrap();
}

/// Test case: Preview symlink is never followed.
#[cfg(unix)]
#[test]
fn preview_symlink_is_never_followed() {
    use std::os::unix::fs::symlink;
    let parent = std::env::temp_dir().join(format!("pictsumu-preview-link-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let run = || {
        let directory = parent.join(".preview-1");
        fs::create_dir(&directory).unwrap();
        fs::write(
            directory.join("owner.lock"),
            b"PicTsumu Desktop preview v1\n",
        )
        .unwrap();
        let outside = parent.join("outside");
        fs::write(&outside, b"keep").unwrap();
        symlink(&outside, directory.join("preview.webp")).unwrap();
        assert_eq!(recover(&directory), "PREVIEW SKIP");
        assert_eq!(fs::read(outside).unwrap(), b"keep");
    };
    let result = std::panic::catch_unwind(run);
    fs::remove_dir_all(&parent).unwrap();
    if let Err(error) = result {
        std::panic::resume_unwind(error);
    }
}
