//! Convert process signals to the same one-shot cancellation used by JNI.
use pictsumu_renderer_core::{work::cancel_registry, CancelToken};
use std::{
    io::{self, Read},
    sync::atomic::{AtomicBool, Ordering},
};

static PARENT_PIPE: AtomicBool = AtomicBool::new(false);

/// 親の標準入力パイプ切断を中止通知として扱う設定を有効にする。
pub fn enable_parent_pipe() {
    PARENT_PIPE.store(true, Ordering::Release);
}

pub struct SignalCancel {
    id: u64,
    running: Option<cancel_registry::Running>,
}

impl SignalCancel {
    /// OSシグナルを中止トークンに伝えるための監視を開始する。
    pub fn new() -> io::Result<Self> {
        let id = cancel_registry::create();
        if id == 0 {
            return Err(io::Error::other("cannot create cancellation handle"));
        }
        let running = match cancel_registry::begin(id) {
            Some(running) => running,
            None => {
                cancel_registry::release(id);
                return Err(io::Error::other("cannot start cancellation handle"));
            }
        };
        if let Err(error) = ctrlc::set_handler(move || {
            cancel_registry::cancel(id);
        }) {
            drop(running);
            cancel_registry::release(id);
            return Err(io::Error::other(format!(
                "cannot register signal handler: {error}"
            )));
        }
        if PARENT_PIPE.load(Ordering::Acquire) {
            if let Err(error) = std::thread::Builder::new()
                .name("desktop-parent-pipe".into())
                .spawn(move || {
                    let mut input = io::stdin().lock();
                    let mut buffer = [0u8; 64];
                    loop {
                        match input.read(&mut buffer) {
                            Ok(0) => break,
                            Ok(_) => continue,
                            Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                            Err(_) => break,
                        }
                    }
                    cancel_registry::cancel(id);
                })
            {
                drop(running);
                cancel_registry::release(id);
                return Err(error);
            }
        }
        #[cfg(windows)]
        if let Err(error) = crate::windows_desktop::announce_ready() {
            drop(running);
            cancel_registry::release(id);
            return Err(error);
        }
        Ok(Self {
            id,
            running: Some(running),
        })
    }

    /// 処理全体で共有する中止トークンを借用する。
    pub fn token(&self) -> &CancelToken {
        &self
            .running
            .as_ref()
            .expect("running cancellation handle")
            .token
    }
}

impl Drop for SignalCancel {
    /// 実行中ハンドルを終了状態にして登録を解放する。監視スレッドはプロセス終了まで生存し得る。
    fn drop(&mut self) {
        drop(self.running.take());
        let _ = cancel_registry::release(self.id);
    }
}
