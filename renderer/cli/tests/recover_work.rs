//! 停止済みの既知作業ディレクトリだけを CLI から回収する試験。

mod support;

use std::{
    fs::{self, OpenOptions},
    process::Command,
    time::{SystemTime, UNIX_EPOCH},
};

/// Test case: Recovers only inactive recognized work.
#[test]
fn recovers_only_inactive_recognized_work() {
    let root = std::env::temp_dir().join(format!(
        "pictsumu-cli-recovery-{}-{}",
        std::process::id(),
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    fs::create_dir(&root).unwrap();
    let test = || {
        let create = |name: &str, marker: &[u8]| {
            let dir = root.join(name);
            fs::create_dir(&dir).unwrap();
            fs::write(dir.join("owner.lock"), marker).unwrap();
            fs::write(dir.join("0.rgba"), b"partial").unwrap();
            dir
        };
        let magic = b"PicTsumu render stores v1\n";
        let abandoned = create(".pictsumu-render-1-2-3.tmp", magic);
        let active = create(".pictsumu-render-1-2-4.tmp", magic);
        let unknown = create(".pictsumu-render-1-2-5.tmp", b"unknown");
        let lock = OpenOptions::new()
            .read(true)
            .write(true)
            .open(active.join("owner.lock"))
            .unwrap();
        lock.try_lock().unwrap();
        let output = Command::new(support::cli_path())
            .arg("__recover-work")
            .arg(&root)
            .output()
            .unwrap();
        assert!(
            output.status.success(),
            "{}",
            String::from_utf8_lossy(&output.stderr)
        );
        assert_eq!(
            String::from_utf8_lossy(&output.stdout).trim(),
            "RECOVERY 1 2 0"
        );
        assert!(!abandoned.exists());
        assert!(active.join("0.rgba").exists());
        assert!(unknown.join("0.rgba").exists());
        drop(lock);
    };
    let result = std::panic::catch_unwind(test);
    fs::remove_dir_all(&root).unwrap();
    if let Err(error) = result {
        std::panic::resume_unwind(error);
    }
}
