//! Desktop の親パイプ切断による中止・未完成出力の回収を検証する。

mod support;

use serde_json::json;
use std::{
    fs,
    io::{BufRead, BufReader, Write},
    path::PathBuf,
    process::{Child, Command, Stdio},
    sync::mpsc,
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

struct Cleanup(PathBuf);
impl Drop for Cleanup {
    /// 試験が所有する子プロセスを停止し、終了を回収する。
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}
struct ChildGuard(Child);
impl Drop for ChildGuard {
    /// 保持している資源を解放し、所有する未完成データを必要に応じて回収する。
    fn drop(&mut self) {
        let _ = self.0.kill();
        let _ = self.0.wait();
    }
}

/// Test case: Parent pipe closure cancels render and removes partial output.
#[test]
fn parent_pipe_closure_cancels_render_and_removes_partial_output() {
    run(false);
}

/// Test case: Parent pipe closure cancels framed render without request file.
#[test]
fn parent_pipe_closure_cancels_framed_render_without_request_file() {
    run(true);
}

/// フレーム要求の有無を切り替えて親パイプ切断時の中止を確認する。
fn run(framed: bool) {
    let parent = support::manifest_dir().join("../../test-reports");
    fs::create_dir_all(&parent).unwrap();
    let root = parent.join(format!(
        "desktop-pipe-{}-{}",
        std::process::id(),
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    ));
    fs::create_dir(&root).unwrap();
    let _cleanup = Cleanup(root.clone());
    let root = root.canonicalize().unwrap();
    println!(
        "work directory: {}; starting bounded render",
        root.display()
    );
    let output = root.join("output.png");
    let request = root.join("request.json");
    let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":root,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":2048,"bottom":8192,"color":"#FF008800"}]});
    let payload = serde_json::to_vec(&spec).unwrap();
    if !framed {
        fs::write(&request, &payload).unwrap();
    }
    let mut command = Command::new(support::cli_path());
    command.arg("--desktop-parent-pipe");
    if framed {
        command.arg("--desktop-request-stdin");
    }
    #[cfg(windows)]
    command.arg("--desktop-control");
    let mut child = ChildGuard(
        command
            .arg("render")
            .arg(if framed {
                std::path::Path::new("-")
            } else {
                &request
            })
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .unwrap(),
    );
    let mut input = child.0.stdin.take().unwrap();
    if framed {
        input
            .write_all(&(payload.len() as u32).to_be_bytes())
            .unwrap();
        input.write_all(&payload).unwrap();
        input.flush().unwrap();
    }
    let reader = BufReader::new(child.0.stdout.take().unwrap());
    let (tx, rx) = mpsc::sync_channel(1);
    let reader_thread = std::thread::spawn(move || {
        let mut sent = false;
        for line in reader.lines().map_while(Result::ok) {
            if !sent && line.starts_with("PROGRESS ") {
                let _ = tx.send(line);
                sent = true;
            }
        }
    });
    let first = rx
        .recv_timeout(Duration::from_secs(30))
        .expect("render did not report progress");
    println!("progress: {first}; closing parent pipe");
    drop(input);
    let deadline = Instant::now() + Duration::from_secs(15);
    let status = loop {
        if let Some(status) = child.0.try_wait().unwrap() {
            break status;
        }
        assert!(
            Instant::now() < deadline,
            "renderer did not stop after parent pipe closed"
        );
        std::thread::sleep(Duration::from_millis(10));
    };
    reader_thread.join().unwrap();
    assert_eq!(
        status.code(),
        Some(4),
        "renderer did not report cancellation"
    );
    assert!(!output.exists(), "partial image was published");
    if framed {
        assert!(!request.exists(), "framed request created a file");
    }
    assert!(fs::read_dir(&root).unwrap().all(|entry| !entry
        .unwrap()
        .file_name()
        .to_string_lossy()
        .starts_with(".pictsumu-")));
    println!("renderer stopped; output not published and temporary files removed");
}
