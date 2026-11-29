//! 既知の未使用レンダラー作業領域だけを回収する試験。

use pictsumu_renderer_core::work::render_recovery::recover_render_stores;
use std::fs::{self, OpenOptions};

/// 指定名とマーカー内容のテスト用作業領域を作成する。
fn fixture(parent: &std::path::Path, name: &str, marker: &[u8]) -> std::path::PathBuf {
    let dir = parent.join(name);
    fs::create_dir(&dir).unwrap();
    fs::write(dir.join("owner.lock"), marker).unwrap();
    fs::write(dir.join("0.rgba"), b"partial pixels").unwrap();
    dir
}
/// Test case: Only known unlocked stores are recovered.
#[test]
fn only_known_unlocked_stores_are_recovered() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-recover-render-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let magic = b"PicTsumu render stores v1\n";
    let abandoned = fixture(&parent, ".pictsumu-render-1-2-3.tmp", magic);
    let active = fixture(&parent, ".pictsumu-render-1-2-4.tmp", magic);
    let foreign = fixture(&parent, ".pictsumu-render-1-2-5.tmp", b"foreign");
    let unknown = fixture(&parent, ".pictsumu-render-1-2-6.tmp", magic);
    fs::write(unknown.join("personal.txt"), b"keep").unwrap();
    let lock = OpenOptions::new()
        .read(true)
        .write(true)
        .open(active.join("owner.lock"))
        .unwrap();
    lock.try_lock().unwrap();
    let result = recover_render_stores(&parent).unwrap();
    assert_eq!((result.recovered, result.skipped, result.errors), (1, 3, 0));
    assert!(!abandoned.exists());
    assert!(active.join("0.rgba").exists());
    assert_eq!(fs::read(unknown.join("personal.txt")).unwrap(), b"keep");
    assert!(foreign.exists());
    drop(lock);
    let result = recover_render_stores(&parent).unwrap();
    assert_eq!((result.recovered, result.skipped, result.errors), (1, 2, 0));
    assert!(!active.exists());
    fs::remove_dir_all(parent).unwrap();
}
/// Test case: Symbolic linked store is not followed or removed.
#[cfg(unix)]
#[test]
fn symbolic_linked_store_is_not_followed_or_removed() {
    use std::os::unix::fs::symlink;
    let parent = std::env::temp_dir().join(format!("pictsumu-recover-link-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let outside = parent.join("keep");
    fs::write(&outside, b"untouched").unwrap();
    let dir = fixture(
        &parent,
        ".pictsumu-render-3-4-5.tmp",
        b"PicTsumu render stores v1\n",
    );
    fs::remove_file(dir.join("0.rgba")).unwrap();
    symlink(&outside, dir.join("0.rgba")).unwrap();
    let report = recover_render_stores(&parent).unwrap();
    assert_eq!((report.recovered, report.skipped, report.errors), (0, 1, 0));
    assert_eq!(fs::read(&outside).unwrap(), b"untouched");
    fs::remove_dir_all(parent).unwrap();
}
