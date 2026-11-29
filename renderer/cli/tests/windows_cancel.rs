//! Windows コンソール制御イベントと Desktop 制御による中止・回収の試験。

#![cfg(windows)]

mod support;

use pictsumu_renderer_core::codecs::PngEncoder;
use serde_json::json;
use std::{
    fs,
    io::{BufRead, BufReader, Write},
    os::windows::{io::AsRawHandle, process::CommandExt},
    process::{Command, Stdio},
    sync::{mpsc, Mutex},
    time::{Duration, Instant},
};

#[link(name = "kernel32")]
extern "system" {
    /// 現在のコンソールの入力コードページを取得する。
    fn GetConsoleCP() -> u32;
    /// 指定された種別の Windows 標準ハンドルを返す。
    fn GetStdHandle(kind: u32) -> *mut std::ffi::c_void;
    /// 指定コンソールハンドルのモードを取得する。
    fn GetConsoleMode(handle: *mut std::ffi::c_void, mode: *mut u32) -> i32;
    /// 指定した Windows 標準ハンドルを設定する。
    fn SetStdHandle(kind: u32, handle: *mut std::ffi::c_void) -> i32;
    /// 現在のプロセスに Windows コンソールを割り当てる。
    fn AllocConsole() -> i32;
    /// 現在のプロセスを Windows コンソールから切り離す。
    fn FreeConsole() -> i32;
    /// 指定プロセスの Windows コンソールへ接続する。
    fn AttachConsole(process_id: u32) -> i32;
    /// コンソール制御イベントのハンドラーを登録または解除する。
    fn SetConsoleCtrlHandler(
        handler: Option<unsafe extern "system" fn(u32) -> i32>,
        add: i32,
    ) -> i32;
    /// 指定グループへ Windows コンソール制御イベントを送る。
    fn GenerateConsoleCtrlEvent(event: u32, process_group_id: u32) -> i32;
    /// Windows プロセスの作成時刻と実行時間を取得する。
    fn GetProcessTimes(
        process: *mut std::ffi::c_void,
        created: *mut u64,
        exited: *mut u64,
        kernel: *mut u64,
        user: *mut u64,
    ) -> i32;
}
const CREATE_NEW_PROCESS_GROUP: u32 = 0x0000_0200;
const CREATE_NEW_CONSOLE: u32 = 0x0000_0010;
const CTRL_C_EVENT: u32 = 0;
const CTRL_BREAK_EVENT: u32 = 1;
const ATTACH_PARENT_PROCESS: u32 = u32::MAX;

const STD_HANDLES: [u32; 3] = [(-10i32) as u32, (-11i32) as u32, (-12i32) as u32];

// Only directories created by this test receive this guard. In particular,
// timeouts and failed assertions must not leave large unfinished outputs.
struct TestDirectory(std::path::PathBuf);

impl Drop for TestDirectory {
    /// 試験専用の作業ディレクトリを回収する。
    fn drop(&mut self) {
        if self.0.exists() {
            match fs::remove_dir_all(&self.0) {
                Ok(()) => trace(&format!("removed work directory={}", self.0.display())),
                Err(error) => trace(&format!("cannot remove {}: {error}", self.0.display())),
            }
        }
    }
}

struct ChildConsole {
    handles: [Option<*mut std::ffi::c_void>; 3],
}

impl ChildConsole {
    /// 現在の標準ハンドルを取得して終了時に復元できるよう保存する。
    unsafe fn capture() -> Self {
        let handles = STD_HANDLES.map(|kind| {
            let handle = GetStdHandle(kind);
            let mut mode = 0;
            // Console handles become invalid after FreeConsole. Only preserve
            // redirected handles; reattaching creates fresh console handles.
            (GetConsoleMode(handle, &mut mode) == 0).then_some(handle)
        });
        Self { handles }
    }
}

impl Drop for ChildConsole {
    /// 試験で変更したコンソールと標準ハンドルを可能な範囲で復元する。
    fn drop(&mut self) {
        unsafe {
            SetConsoleCtrlHandler(None, 0);
            FreeConsole();
            // A parent without a console is valid in CI; restoration is best effort.
            AttachConsole(ATTACH_PARENT_PROCESS);
            // AttachConsole may replace process standard handles. Restore the
            // redirected handles that belonged to the test runner.
            for (kind, handle) in STD_HANDLES.into_iter().zip(self.handles) {
                if let Some(handle) = handle {
                    SetStdHandle(kind, handle);
                }
            }
        }
    }
}

// Optional persistent trace survives console detachment and test failure.
/// 試験の到達段階をログに記録する。
fn trace(message: &str) {
    if let Some(path) = std::env::var_os("PICTSUMU_CANCEL_TRACE") {
        if let Ok(mut file) = fs::OpenOptions::new().create(true).append(true).open(path) {
            let _ = writeln!(file, "{message}");
            let _ = file.flush();
        }
    }
}

/// 指定の制御イベントを使う試験を到達ログ付きで実行する。
fn traced_control_event(event: u32) {
    trace(&format!("start event={event}"));
    let result = std::panic::catch_unwind(|| control_event_cancels(event));
    match result {
        Ok(()) => trace(&format!("success event={event}")),
        Err(payload) => {
            let reason = payload
                .downcast_ref::<String>()
                .map(String::as_str)
                .or_else(|| payload.downcast_ref::<&str>().copied())
                .unwrap_or("non-string panic");
            trace(&format!("failure event={event}: {reason}"));
            std::panic::resume_unwind(payload);
        }
    }
}

/// Test case: Control break cancels render and thumbnail without publishing.
#[test]
fn control_break_cancels_render_and_thumbnail_without_publishing() {
    traced_control_event(CTRL_BREAK_EVENT);
}

/// Test case: Control c cancels render and thumbnail without publishing.
#[test]
fn control_c_cancels_render_and_thumbnail_without_publishing() {
    traced_control_event(CTRL_C_EVENT);
}

/// Test case: Desktop control cancels render without publishing.
#[test]
fn desktop_control_cancels_render_without_publishing() {
    let dir = std::env::temp_dir().join(format!("pictsumu-desktop-control-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let _cleanup = TestDirectory(dir.clone());
    let output = dir.join("output.png");
    let request = dir.join("request.json");
    let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":2048,"bottom":8192,"color":"#FF008800"}]});
    fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
    let cli = support::cli_path();
    let mut child = Command::new(&cli)
        .args(["--desktop-control", "render"])
        .arg(&request)
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .unwrap();
    let drainer = wait_for_progress(&mut child, Duration::from_secs(30))
        .unwrap_or_else(|error| panic!("desktop render did not report progress: {error}"));
    let (mut created, mut exited, mut kernel, mut user) = (0u64, 0u64, 0u64, 0u64);
    assert_ne!(
        unsafe {
            GetProcessTimes(
                child.as_raw_handle(),
                &mut created,
                &mut exited,
                &mut kernel,
                &mut user,
            )
        },
        0
    );
    let started_ms = created / 10_000 - 11_644_473_600_000;
    let wrong_identity = Command::new(&cli)
        .args([
            "__desktop-cancel",
            &child.id().to_string(),
            &(started_ms + 1).to_string(),
        ])
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::piped())
        .output()
        .unwrap();
    assert!(
        !wrong_identity.status.success(),
        "reused process identity was accepted"
    );
    assert!(
        child.try_wait().unwrap().is_none(),
        "wrong identity stopped renderer"
    );
    let helper = Command::new(&cli)
        .args([
            "__desktop-cancel",
            &child.id().to_string(),
            &started_ms.to_string(),
        ])
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::piped())
        .output()
        .unwrap();
    if !helper.status.success() {
        let _ = child.kill();
        let _ = child.wait();
        let _ = drainer.join();
        panic!(
            "cancel helper failed: {}",
            String::from_utf8_lossy(&helper.stderr)
        );
    }
    let deadline = Instant::now() + Duration::from_secs(15);
    let status = loop {
        if let Some(status) = child.try_wait().unwrap() {
            break status;
        }
        if Instant::now() >= deadline {
            let _ = child.kill();
            let _ = child.wait();
            let _ = drainer.join();
            panic!("desktop render did not stop after cancellation");
        }
        std::thread::sleep(Duration::from_millis(10));
    };
    drainer.join().unwrap();
    assert_eq!(
        status.code(),
        Some(4),
        "desktop render did not report cancellation"
    );
    assert!(!output.exists(), "desktop render published partial output");
    assert!(
        fs::read_dir(&dir).unwrap().all(|entry| !entry
            .unwrap()
            .file_name()
            .to_string_lossy()
            .starts_with(".pictsumu-")),
        "desktop render left temporary files after cancellation"
    );
}

/// 子プロセスの進捗通知を時間上限付きで待機する。
fn wait_for_progress(
    child: &mut std::process::Child,
    timeout: Duration,
) -> Result<std::thread::JoinHandle<()>, String> {
    let mut lines = BufReader::new(child.stdout.take().ok_or("stdout not piped")?);
    let (progress_tx, progress_rx) = mpsc::sync_channel(1);
    let drainer = std::thread::spawn(move || {
        let mut line = String::new();
        let mut notified = false;
        loop {
            line.clear();
            match lines.read_line(&mut line) {
                Ok(0) | Err(_) => break,
                Ok(_) if !notified && line.starts_with("PROGRESS ") => {
                    let _ = progress_tx.send(());
                    notified = true;
                }
                Ok(_) => {}
            }
        }
    });
    if let Err(error) = progress_rx.recv_timeout(timeout) {
        let _ = child.kill();
        let _ = child.wait();
        let _ = drainer.join();
        return Err(error.to_string());
    }
    Ok(drainer)
}

/// Test case: Silent child for timeout test.
#[test]
#[ignore = "child process used only by progress timeout test"]
fn silent_child_for_timeout_test() {
    std::thread::sleep(Duration::from_secs(60));
}

/// Test case: Temporary directory is removed after panic.
#[test]
fn temporary_directory_is_removed_after_panic() {
    let path = std::env::temp_dir().join(format!("pictsumu-test-cleanup-{}", std::process::id()));
    fs::create_dir(&path).unwrap();
    let result = std::panic::catch_unwind(|| {
        let _guard = TestDirectory(path.clone());
        fs::write(path.join("partial"), b"incomplete").unwrap();
        panic!("simulated test failure");
    });
    assert!(result.is_err());
    assert!(!path.exists());
}

/// Test case: Silent child is stopped when progress times out.
#[test]
fn silent_child_is_stopped_when_progress_times_out() {
    let mut child = Command::new(std::env::current_exe().unwrap())
        .args([
            "--exact",
            "silent_child_for_timeout_test",
            "--ignored",
            "--nocapture",
        ])
        .stdout(Stdio::piped())
        .spawn()
        .unwrap();
    let error = wait_for_progress(&mut child, Duration::from_millis(500)).unwrap_err();
    assert!(
        error.contains("timed out"),
        "unexpected progress error: {error}"
    );
    assert!(child.try_wait().unwrap().is_some());
}

/// 指定された Windows 制御イベントで描画とサムネイルを中止する試験を実行する。
fn control_event_cancels(event: u32) {
    // Console attachment and the CTRL+C ignore setting are process-wide.
    static CONSOLE_LOCK: Mutex<()> = Mutex::new(());
    let _serial = CONSOLE_LOCK
        .lock()
        .unwrap_or_else(|error| error.into_inner());
    // A new process group allows targeting the child without interrupting the test runner.
    // A CI runner may not have a console; allocate one for the child to inherit.
    unsafe {
        if event == CTRL_BREAK_EVENT && GetConsoleCP() == 0 {
            assert_ne!(
                AllocConsole(),
                0,
                "cannot allocate console: {}",
                std::io::Error::last_os_error()
            );
        }
    }
    let dir = std::env::temp_dir().join(format!("pictsumu-control-{event}-{}", std::process::id()));
    trace(&format!("work directory={}", dir.display()));
    fs::create_dir(&dir).unwrap();
    let _cleanup = TestDirectory(dir.clone());
    let input = dir.join("input.png");
    let cli = support::cli_path();
    let file = fs::File::create(&input).unwrap();
    let mut encoder = PngEncoder::new_srgb(&file, 2048, 2048).unwrap();
    let row = vec![128; 2048 * 4];
    for _ in 0..2048 {
        encoder.write_row(&row).unwrap();
    }
    encoder.finish().unwrap();
    drop(file);

    for command in ["render", "thumbnail"] {
        trace(&format!("{command}: starting child"));
        let output = dir.join(format!("{command}.png"));
        let request = dir.join(format!("{command}.json"));
        let spec = if command == "render" {
            json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":2048,"bottom":50000,"color":"#FFFF0000"}]})
        } else {
            json!({"inFile":input,"outFile":output,"maxWidth":2048,"maxHeight":2048})
        };
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let mut child = Command::new(&cli)
            .arg(command)
            .arg(&request)
            .creation_flags(if event == CTRL_C_EVENT {
                CREATE_NEW_CONSOLE
            } else {
                CREATE_NEW_PROCESS_GROUP
            })
            // The parent may have detached from its console. Do not inherit
            // an invalid standard input handle when spawning the next child.
            .stdin(Stdio::null())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        let drainer = wait_for_progress(&mut child, Duration::from_secs(30))
            .unwrap_or_else(|error| panic!("{command} did not report progress: {error}"));
        trace(&format!("{command}: progress observed"));
        // CTRL_C_EVENT cannot target a nonzero process group. Put the child
        // in its own console, attach this test process, and ignore Ctrl+C here.
        let attached = if event == CTRL_C_EVENT {
            unsafe {
                let guard = ChildConsole::capture();
                FreeConsole();
                if AttachConsole(child.id()) == 0 {
                    let error = std::io::Error::last_os_error();
                    let _ = child.kill();
                    let _ = child.wait();
                    panic!("cannot attach child console: {error}");
                }
                if SetConsoleCtrlHandler(None, 1) == 0 {
                    let error = std::io::Error::last_os_error();
                    let _ = child.kill();
                    let _ = child.wait();
                    panic!("cannot ignore CTRL_C_EVENT in test process: {error}");
                }
                Some(guard)
            }
        } else {
            None
        };
        trace(&format!("{command}: console prepared"));
        if unsafe {
            GenerateConsoleCtrlEvent(event, if event == CTRL_C_EVENT { 0 } else { child.id() })
        } == 0
        {
            let error = std::io::Error::last_os_error();
            let _ = child.kill();
            let _ = child.wait();
            panic!("cannot send console event {event}: {error}");
        }
        trace(&format!("{command}: event sent"));
        let deadline = Instant::now() + Duration::from_secs(30);
        let status = loop {
            if let Some(status) = child.try_wait().unwrap() {
                break status;
            }
            if Instant::now() >= deadline {
                let _ = child.kill();
                let _ = child.wait();
                panic!("{command} did not stop after console event {event}");
            }
            std::thread::sleep(Duration::from_millis(10));
        };
        drop(attached);
        drainer.join().unwrap();
        trace(&format!("{command}: child exited status={status}"));
        assert_eq!(
            status.code(),
            Some(4),
            "{command} did not report cancellation"
        );
        assert!(!output.exists(), "{command} published partial output");
        fs::remove_file(request).unwrap();
        assert_eq!(
            fs::read_dir(&dir).unwrap().count(),
            1,
            "temporary files remain after {command}"
        );
    }
    fs::remove_dir_all(dir).unwrap();
}
