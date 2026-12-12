//! 長さ付き要求フレームと追跡付き出力の CLI 結合試験。

mod support;

use serde_json::json;
use std::{
    fs,
    io::Write,
    process::{Command, Output, Stdio},
    time::{SystemTime, UNIX_EPOCH},
};

/// 長さ付き要求を CLI に送り、出力追跡を指定して実行する。
fn execute_tracked(command: &str, payload: &[u8], track_output: bool) -> Output {
    let mut command_line = Command::new(support::cli_path());
    command_line.args(["--desktop-parent-pipe", "--desktop-request-stdin"]);
    if track_output {
        command_line.arg("--desktop-output-tracking");
    }
    #[cfg(windows)]
    command_line.arg("--desktop-control");
    let mut child = command_line
        .args([command, "-"])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .unwrap();
    let mut pipe = child.stdin.take().unwrap();
    pipe.write_all(&(payload.len() as u32).to_be_bytes())
        .unwrap();
    pipe.write_all(payload).unwrap();
    pipe.flush().unwrap();
    // Keep the pipe open: EOF means that the Desktop parent is gone.
    let result = child.wait_with_output().unwrap();
    drop(pipe);
    result
}

/// 追跡なしの長さ付き要求を CLI に送る。
fn execute(command: &str, payload: &[u8]) -> Output {
    execute_tracked(command, payload, false)
}

/// Test case: Invalid output record is reported and preserved.
#[test]
fn invalid_output_record_is_reported_and_preserved() {
    let root = std::env::temp_dir().join(format!("pictsumu-invalid-record-{}", std::process::id()));
    fs::create_dir(&root).unwrap();
    let record = root.join(".pictsumu-output-record-1-2-3.json");
    fs::write(&record, b"incomplete").unwrap();
    let result = Command::new(support::cli_path())
        .arg("__inspect-output-records")
        .arg(&root)
        .output()
        .unwrap();
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stderr).contains(record.to_str().unwrap()));
    assert_eq!(fs::read(record).unwrap(), b"incomplete");
    fs::remove_dir_all(root).unwrap();
}

/// Test case: Output inspection reports record without removal.
#[cfg(target_os = "linux")]
#[test]
fn output_inspection_reports_record_without_removal() {
    use std::os::unix::fs::PermissionsExt;
    let root = std::env::temp_dir().join(format!(
        "pictsumu-inspect-state-{}-{}",
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    fs::create_dir(&root).unwrap();
    fs::set_permissions(&root, fs::Permissions::from_mode(0o700)).unwrap();
    let stage = root.join(".pictsumu-output-1-2-3.tmp");
    drop(
        pictsumu_renderer_core::work::output_journal::OutputJournal::create(&root, &stage).unwrap(),
    );
    let record = root.join(".pictsumu-output-record-1-2-3.json");
    let result = Command::new(support::cli_path())
        .arg("__inspect-output-records")
        .arg(&root)
        .output()
        .unwrap();
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stderr).contains("Unrecovered temporary output:"));
    assert!(record.exists());
    fs::remove_dir_all(root).unwrap();
}

/// Test case: Windows recovery command reports invalid record without deleting it.
#[cfg(windows)]
#[test]
fn windows_recovery_command_reports_invalid_record_without_deleting_it() {
    let root = std::env::temp_dir().join(format!(
        "pictsumu-windows-invalid-recovery-{}",
        std::process::id()
    ));
    fs::create_dir(&root).unwrap();
    let record = root.join(".pictsumu-output-record-1-2-3.json");
    fs::write(&record, b"incomplete").unwrap();
    let result = Command::new(support::cli_path())
        .args(["--desktop-parent-pipe", "--desktop-control"])
        .arg("__recover-output-records")
        .arg(&root)
        .output()
        .unwrap();
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stderr).contains(record.to_str().unwrap()));
    assert!(String::from_utf8_lossy(&result.stdout).contains("OUTPUT_RECOVERY 0 0 0 1"));
    assert_eq!(fs::read(record).unwrap(), b"incomplete");
    fs::remove_dir_all(root).unwrap();
}

/// Test case: Tracked render publishes image and clears record.
#[test]
fn tracked_render_publishes_image_and_clears_record() {
    let root = std::env::temp_dir().join(format!(
        "pictsumu-pipe-tracked-success-{}",
        std::process::id()
    ));
    fs::create_dir(&root).unwrap();
    let work = root.join("work");
    let dest = root.join("dest");
    fs::create_dir(&work).unwrap();
    fs::create_dir(&dest).unwrap();
    let output = dest.join("image.png");
    let request = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":work,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":2,"bottom":2,"color":"#FF008800"}]}).to_string();
    let result = execute_tracked("render", request.as_bytes(), true);
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(output.is_file());
    assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
    assert_eq!(fs::read_dir(&dest).unwrap().count(), 1);
    fs::remove_dir_all(root).unwrap();
}

/// Test case: Render and thumbnail accept the same framed requests.
#[test]
fn render_and_thumbnail_accept_the_same_framed_requests() {
    let root = std::env::temp_dir().join(format!(
        "pictsumu-pipe-request-{}-{}",
        std::process::id(),
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    fs::create_dir(&root).unwrap();
    let run = || {
        let output = root.join("render.png");
        let request = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":root,
            "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":2,"bottom":2,"color":"#FF008800"}]});
        let json5 = format!("// Desktop request\n{request}");
        let result = execute("render", json5.as_bytes());
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        assert!(output.is_file());
        let thumb = root.join("thumbnail.webp");
        let source =
            support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input.png");
        let request = json!({"inFile":source,"outFile":thumb,"maxWidth":2,"maxHeight":2});
        let result = execute("thumbnail", request.to_string().as_bytes());
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        assert!(String::from_utf8_lossy(&result.stdout).contains("RESULT "));
        assert!(thumb.is_file());
    };
    let result = std::panic::catch_unwind(run);
    fs::remove_dir_all(&root).unwrap();
    if let Err(error) = result {
        std::panic::resume_unwind(error);
    }
}

/// Test case: Truncated frames fail.
#[test]
fn truncated_frames_fail() {
    for (length, bytes) in [(5u32, b"{}".as_slice()), (1024 * 1024 + 1, b"".as_slice())] {
        let mut child = Command::new(support::cli_path())
            .args([
                "--desktop-parent-pipe",
                "--desktop-request-stdin",
                "render",
                "-",
            ])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        let mut input = child.stdin.take().unwrap();
        input.write_all(&length.to_be_bytes()).unwrap();
        input.write_all(bytes).unwrap();
        drop(input);
        let output = child.wait_with_output().unwrap();
        assert!(!output.status.success());
        assert!(String::from_utf8_lossy(&output.stderr).contains("cannot read Desktop request"));
    }
    let invalid_utf8 = execute("render", &[0xff]);
    assert!(!invalid_utf8.status.success());
    assert!(String::from_utf8_lossy(&invalid_utf8.stderr).contains("Render failed"));
}

/// Requests beyond both obsolete limits work on stdin and from a file.
#[test]
fn large_render_requests_from_pipe_and_file() {
    let root = std::env::temp_dir().join(format!("pictsumu-large-request-{}", std::process::id()));
    fs::create_dir(&root).unwrap();
    let run = || {
        let output = root.join("out.png");
        let request = json!({
            "version":1, "output":{"filePath":output,"format":"png"},
            "workDir":root,
            "drawCommands":vec![json!({"type":"rectFill","left":0,"top":0,"right":1,"bottom":1,"color":"#FF123456"}); 100001]
        }).to_string();
        assert!(request.len() > 1024 * 1024);
        let result = execute("render", request.as_bytes());
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        assert!(output.is_file());
        fs::remove_file(&output).unwrap();
        let path = root.join("request.json");
        fs::write(&path, request).unwrap();
        let result = Command::new(support::cli_path())
            .arg("render")
            .arg(&path)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        assert!(output.is_file());
    };
    let result = std::panic::catch_unwind(run);
    fs::remove_dir_all(&root).unwrap();
    if let Err(error) = result {
        std::panic::resume_unwind(error);
    }
}

/// Test case: Tracked render preserves or discards staging after process is killed.
#[test]
fn tracked_render_preserves_or_discards_staging_after_process_is_killed() {
    use std::io::{BufRead, BufReader};
    let root = std::env::temp_dir().join(format!("pictsumu-pipe-tracked-{}", std::process::id()));
    fs::create_dir(&root).unwrap();
    let work = root.join("work");
    let dest = root.join("dest");
    fs::create_dir(&work).unwrap();
    fs::create_dir(&dest).unwrap();
    #[cfg(target_os = "linux")]
    let anonymous_supported =
        pictsumu_renderer_core::work::anonymous_output::AnonymousOutput::create(&dest).is_ok();
    let output = dest.join("image.png");
    let request = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":work,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":500,"bottom":10000,"color":"#FF008800"}]}).to_string();
    let mut command = Command::new(support::cli_path());
    command.args([
        "--desktop-parent-pipe",
        "--desktop-request-stdin",
        "--desktop-output-tracking",
    ]);
    #[cfg(windows)]
    command.arg("--desktop-control");
    struct ChildGuard(std::process::Child);
    impl Drop for ChildGuard {
        /// 試験が所有する子プロセスを停止し、終了を回収する。
        fn drop(&mut self) {
            let _ = self.0.kill();
            let _ = self.0.wait();
        }
    }
    let mut child = ChildGuard(
        command
            .args(["render", "-"])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .unwrap(),
    );
    let mut input = child.0.stdin.take().unwrap();
    input
        .write_all(&(request.len() as u32).to_be_bytes())
        .unwrap();
    input.write_all(request.as_bytes()).unwrap();
    input.flush().unwrap();
    let mut stdout = BufReader::new(child.0.stdout.take().unwrap());
    let mut line = String::new();
    let mut saw_progress = false;
    while stdout.read_line(&mut line).unwrap() != 0 {
        if line.starts_with("PROGRESS ") {
            saw_progress = true;
            break;
        }
        line.clear();
    }
    let active_inspection = Command::new(support::cli_path())
        .arg("__inspect-output-records")
        .arg(&work)
        .output()
        .unwrap();
    assert!(active_inspection.status.success());
    let kill_result = child.0.kill();
    child.0.wait().unwrap();
    assert!(saw_progress, "tracked render did not start");
    kill_result.unwrap();
    let records: Vec<_> = fs::read_dir(&work)
        .unwrap()
        .map(|v| v.unwrap().path())
        .collect();
    #[cfg(target_os = "linux")]
    if anonymous_supported {
        assert!(
            records.is_empty(),
            "anonymous output unexpectedly created a journal"
        );
    }
    #[cfg(target_os = "linux")]
    if records.is_empty() {
        assert!(!output.exists());
        assert_eq!(fs::read_dir(&dest).unwrap().count(), 0);
        fs::remove_dir_all(root).unwrap();
        return;
    }
    assert_eq!(records.len(), 1);
    let record: serde_json::Value = serde_json::from_str(
        fs::read_to_string(&records[0])
            .unwrap()
            .lines()
            .last()
            .unwrap(),
    )
    .unwrap();
    let stage = std::path::Path::new(record["staging"].as_str().unwrap());
    #[cfg(target_os = "linux")]
    {
        use std::os::unix::fs::MetadataExt;
        let metadata = fs::metadata(stage).unwrap();
        assert_eq!(record["identity"]["device"].as_u64(), Some(metadata.dev()));
        assert_eq!(record["identity"]["inode"].as_u64(), Some(metadata.ino()));
    }
    assert!(stage.join("output.tmp").exists());
    let marker = fs::read_to_string(stage.join("owner.lock")).unwrap();
    assert!(marker.contains(record["token"].as_str().unwrap()));
    assert!(!output.exists());
    let inspection = Command::new(support::cli_path())
        .arg("__inspect-output-records")
        .arg(&work)
        .output()
        .unwrap();
    assert!(!inspection.status.success());
    assert!(String::from_utf8_lossy(&inspection.stderr).contains(stage.to_str().unwrap()));
    assert!(stage.join("output.tmp").exists());
    assert!(records[0].exists());
    #[cfg(windows)]
    {
        let existing = dest.join("existing.png");
        fs::write(&existing, b"completed image").unwrap();
        let unrelated = dest.join("unrelated");
        fs::write(&unrelated, b"keep").unwrap();
        let recovery = Command::new(support::cli_path())
            .args(["--desktop-parent-pipe", "--desktop-control"])
            .arg("__recover-output-records")
            .arg(&work)
            .output()
            .unwrap();
        assert!(
            recovery.status.success(),
            "{}",
            String::from_utf8_lossy(&recovery.stderr)
        );
        assert!(String::from_utf8_lossy(&recovery.stdout).contains("OUTPUT_RECOVERY 1 0 0 0"));
        assert!(!stage.exists());
        assert!(!records[0].exists());
        assert!(!output.exists());
        assert_eq!(fs::read(existing).unwrap(), b"completed image");
        assert_eq!(fs::read(unrelated).unwrap(), b"keep");
    }
    fs::remove_dir_all(root).unwrap();
}
