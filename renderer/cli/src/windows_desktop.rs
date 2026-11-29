//! A private console isolates Desktop's Ctrl+C from other processes.
use std::{
    io::{self, Write},
    sync::atomic::{AtomicBool, Ordering},
};

type Handle = *mut std::ffi::c_void;
#[repr(C)]
#[derive(Default)]
struct FileTime {
    low: u32,
    high: u32,
}
#[repr(C)]
struct AllocConsoleOptions {
    mode: i32,
    use_show_window: i32,
    show_window: u16,
}
#[link(name = "kernel32")]
extern "system" {
    /// 指定された種別の Windows 標準ハンドルを返す。
    fn GetStdHandle(kind: u32) -> Handle;
    /// 指定した Windows 標準ハンドルを設定する。
    fn SetStdHandle(kind: u32, handle: Handle) -> i32;
    /// 現在のプロセスを Windows コンソールから切り離す。
    fn FreeConsole() -> i32;
    /// 現在のプロセスに Windows コンソールを割り当てる。
    fn AllocConsole() -> i32;
    /// ロード済みの Windows モジュールのハンドルを取得する。
    fn GetModuleHandleA(name: *const std::ffi::c_char) -> Handle;
    /// 指定モジュールのエクスポート関数のアドレスを取得する。
    fn GetProcAddress(module: Handle, name: *const std::ffi::c_char) -> *const std::ffi::c_void;
    /// 指定プロセスの Windows コンソールへ接続する。
    fn AttachConsole(pid: u32) -> i32;
    /// 接続中のコンソールウィンドウのハンドルを取得する。
    fn GetConsoleWindow() -> Handle;
    /// コンソール制御イベントのハンドラーを登録または解除する。
    fn SetConsoleCtrlHandler(
        handler: Option<unsafe extern "system" fn(u32) -> i32>,
        add: i32,
    ) -> i32;
    /// 指定グループへ Windows コンソール制御イベントを送る。
    fn GenerateConsoleCtrlEvent(event: u32, group: u32) -> i32;
    /// 指定したアクセス権で Windows プロセスハンドルを開く。
    fn OpenProcess(access: u32, inherit: i32, pid: u32) -> Handle;
    /// Windows プロセスの作成時刻と実行時間を取得する。
    fn GetProcessTimes(
        process: Handle,
        created: *mut FileTime,
        exited: *mut FileTime,
        kernel: *mut FileTime,
        user: *mut FileTime,
    ) -> i32;
    /// Windows ハンドルが通知状態になるまで指定時間待機する。
    fn WaitForSingleObject(handle: Handle, milliseconds: u32) -> u32;
    /// 所有する Windows ハンドルを閉じる。
    fn CloseHandle(handle: Handle) -> i32;
}
#[link(name = "user32")]
extern "system" {
    /// Windows ウィンドウの表示状態を変更する。
    fn ShowWindow(window: Handle, command: i32) -> i32;
}

static ENABLED: AtomicBool = AtomicBool::new(false);
const STD_HANDLES: [u32; 3] = [(-10i32) as u32, (-11i32) as u32, (-12i32) as u32];

/// Desktop制御用の専用コンソールを確保し、標準ハンドルを復元する。
fn allocate_private_console() -> io::Result<()> {
    const ALLOC_CONSOLE_MODE_NO_WINDOW: i32 = 2;
    const ALLOC_CONSOLE_RESULT_NEW_CONSOLE: i32 = 1;
    unsafe {
        let module = GetModuleHandleA(c"kernel32.dll".as_ptr());
        if !module.is_null() {
            let address = GetProcAddress(module, c"AllocConsoleWithOptions".as_ptr());
            if !address.is_null() {
                let allocate: unsafe extern "system" fn(
                    *const AllocConsoleOptions,
                    *mut i32,
                ) -> i32 = std::mem::transmute(address);
                let options = AllocConsoleOptions {
                    mode: ALLOC_CONSOLE_MODE_NO_WINDOW,
                    use_show_window: 0,
                    show_window: 0,
                };
                let mut result = 0;
                let status = allocate(&options, &mut result);
                if status < 0 {
                    return Err(io::Error::other(format!(
                        "AllocConsoleWithOptions failed: {status:#010x}"
                    )));
                }
                if result != ALLOC_CONSOLE_RESULT_NEW_CONSOLE {
                    return Err(io::Error::other("private console was not allocated"));
                }
                return Ok(());
            }
        }
        if AllocConsole() == 0 {
            return Err(io::Error::last_os_error());
        }
        let window = GetConsoleWindow();
        if !window.is_null() {
            ShowWindow(window, 0);
        }
    }
    Ok(())
}

/// Desktop制御用コンソールを準備する。
pub fn prepare() -> io::Result<()> {
    unsafe {
        let handles = STD_HANDLES.map(|kind| GetStdHandle(kind));
        // A GUI launch normally has no console; detaching also isolates a CLI launch.
        FreeConsole();
        allocate_private_console()?;
        for (kind, handle) in STD_HANDLES.into_iter().zip(handles) {
            if SetStdHandle(kind, handle) == 0 {
                return Err(io::Error::last_os_error());
            }
        }
    }
    ENABLED.store(true, Ordering::Release);
    Ok(())
}

/// 制御イベントを受付可能になったことを親へ通知する。
pub fn announce_ready() -> io::Result<()> {
    if ENABLED.load(Ordering::Acquire) {
        println!("CONTROL READY");
        io::stdout().flush()?;
    }
    Ok(())
}

/// 対象プロセスの識別情報を照合し、Desktopの中止制御イベントを送る。
pub fn cancel(pid: u32, started_ms: u64) -> io::Result<()> {
    struct Process(Handle);
    impl Drop for Process {
        /// 取得したWindowsプロセスハンドルを閉じる。
        fn drop(&mut self) {
            unsafe {
                CloseHandle(self.0);
            }
        }
    }
    unsafe {
        // Keep a handle open while attaching, and reject a recycled PID.
        let process = Process(OpenProcess(0x0010_0000 | 0x1000, 0, pid));
        if process.0.is_null() {
            return Err(io::Error::last_os_error());
        }
        let mut created = FileTime::default();
        let mut exited = FileTime::default();
        let mut kernel = FileTime::default();
        let mut user = FileTime::default();
        if GetProcessTimes(process.0, &mut created, &mut exited, &mut kernel, &mut user) == 0 {
            return Err(io::Error::last_os_error());
        }
        let windows_ms = ((created.high as u64) << 32 | created.low as u64) / 10_000;
        if windows_ms.checked_sub(11_644_473_600_000) != Some(started_ms) {
            return Err(io::Error::other("renderer process identity changed"));
        }
        FreeConsole();
        if AttachConsole(pid) == 0 {
            return Err(io::Error::last_os_error());
        }
        // Ignore Ctrl+C in this helper; only the isolated renderer console receives it.
        if SetConsoleCtrlHandler(None, 1) == 0 {
            return Err(io::Error::last_os_error());
        }
        if WaitForSingleObject(process.0, 0) != 258 {
            return Err(io::Error::other("renderer has already exited"));
        }
        if GenerateConsoleCtrlEvent(0, 0) == 0 {
            return Err(io::Error::last_os_error());
        }
    }
    Ok(())
}
