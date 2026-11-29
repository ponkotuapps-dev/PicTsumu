//! WebP のネイティブ処理を同一プロセス内で直列化する。
use crate::CancelToken;
use std::{
    io,
    sync::{Mutex, MutexGuard, TryLockError},
    time::Duration,
};

pub(crate) static WEBP: Mutex<()> = Mutex::new(());
/// WebP の全画像バッファを同時利用しないよう共有ロックを中止可能な形で取得する。
pub(crate) fn lock(cancel: Option<&CancelToken>) -> io::Result<MutexGuard<'static, ()>> {
    loop {
        if cancel.is_some_and(CancelToken::is_cancelled) {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        match WEBP.try_lock() {
            Ok(guard) => return Ok(guard),
            Err(TryLockError::Poisoned(err)) => return Ok(err.into_inner()),
            Err(TryLockError::WouldBlock) => std::thread::sleep(Duration::from_millis(10)),
        }
    }
}
