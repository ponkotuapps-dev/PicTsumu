//! Process-local one-shot cancellation handles; not Binder identities.
use crate::CancelToken;
use std::{
    collections::BTreeMap,
    sync::{Mutex, OnceLock},
};

const MAX_HANDLES: usize = 64;
struct Entry {
    token: CancelToken,
    used: bool,
    running: bool,
}
struct Registry {
    next: u64,
    entries: BTreeMap<u64, Entry>,
}
/// プロセス内の中止ハンドル登録表を取得する。
fn registry() -> &'static Mutex<Registry> {
    static REGISTRY: OnceLock<Mutex<Registry>> = OnceLock::new();
    REGISTRY.get_or_init(|| {
        Mutex::new(Registry {
            next: 1,
            entries: BTreeMap::new(),
        })
    })
}
/// 未使用の単発中止ハンドルを登録し、登録不能なら0を返す。
pub fn create() -> u64 {
    let mut state = registry().lock().unwrap_or_else(|e| e.into_inner());
    if state.entries.len() >= MAX_HANDLES || state.next > i64::MAX as u64 {
        return 0;
    }
    let id = state.next;
    state.next += 1;
    state.entries.insert(
        id,
        Entry {
            token: CancelToken::new(),
            used: false,
            running: false,
        },
    );
    id
}
/// 0 accepted, 1 invalid handle, 2 already finished or output published.
pub fn cancel(id: u64) -> i32 {
    let state = registry().lock().unwrap_or_else(|e| e.into_inner());
    let Some(entry) = state.entries.get(&id) else {
        return 1;
    };
    if entry.used && !entry.running {
        return 2;
    }
    if entry.token.cancel() {
        0
    } else {
        2
    }
}
/// 0 released, 1 invalid handle, 2 currently in use.
pub fn release(id: u64) -> i32 {
    let mut state = registry().lock().unwrap_or_else(|e| e.into_inner());
    match state.entries.get(&id) {
        None => 1,
        Some(entry) if entry.running => 2,
        Some(_) => {
            state.entries.remove(&id);
            0
        }
    }
}
pub struct Running {
    id: u64,
    pub token: CancelToken,
}
/// 未開始のハンドルを実行中に変更し、処理用トークンを取得する。
pub fn begin(id: u64) -> Option<Running> {
    let mut state = registry().lock().unwrap_or_else(|e| e.into_inner());
    let entry = state.entries.get_mut(&id)?;
    if entry.used {
        return None;
    }
    entry.used = true;
    entry.running = true;
    Some(Running {
        id,
        token: entry.token.clone(),
    })
}
impl Drop for Running {
    /// 実行中ハンドルを終了状態へ変更する。
    fn drop(&mut self) {
        let mut state = registry().lock().unwrap_or_else(|e| e.into_inner());
        if let Some(entry) = state.entries.get_mut(&self.id) {
            entry.running = false;
        }
    }
}

#[cfg(test)]
mod tests {
    //! 単発ハンドルの状態遷移・容量と同時中止を検証する。
    use super::*;
    /// 登録表を使うテストが互いに干渉しないよう直列化する。
    fn serial() -> std::sync::MutexGuard<'static, ()> {
        static LOCK: Mutex<()> = Mutex::new(());
        LOCK.lock().unwrap_or_else(|e| e.into_inner())
    }
    /// Test case: Handles are single use and cannot be released while running.
    #[test]
    fn handles_are_single_use_and_cannot_be_released_while_running() {
        let _serial = serial();
        let id = create();
        assert_ne!(id, 0);
        let running = begin(id).unwrap();
        assert!(begin(id).is_none());
        assert_eq!(release(id), 2);
        assert_eq!(cancel(id), 0);
        assert!(running.token.is_cancelled());
        drop(running);
        assert_eq!(cancel(id), 2);
        assert_eq!(release(id), 0);
        assert_eq!(cancel(id), 1);
        assert!(begin(id).is_none());
        assert_eq!(release(id), 1);
    }
    /// Test case: Pre cancel and never reused ids.
    #[test]
    fn pre_cancel_and_never_reused_ids() {
        let _serial = serial();
        let first = create();
        assert_eq!(cancel(first), 0);
        let running = begin(first).unwrap();
        assert!(running.token.is_cancelled());
        drop(running);
        assert_eq!(release(first), 0);
        let next = create();
        assert!(next > first);
        assert_eq!(release(next), 0);
    }
    /// Test case: Registry capacity and concurrent cancel are bounded.
    #[test]
    fn registry_capacity_and_concurrent_cancel_are_bounded() {
        let _serial = serial();
        let ids: Vec<_> = (0..MAX_HANDLES).map(|_| create()).collect();
        assert!(ids.iter().all(|id| *id != 0));
        assert_eq!(create(), 0);
        let running = begin(ids[0]).unwrap();
        let threads: Vec<_> = (0..8)
            .map(|_| {
                let id = ids[0];
                std::thread::spawn(move || {
                    assert_eq!(release(id), 2);
                    assert_eq!(cancel(id), 0);
                })
            })
            .collect();
        for thread in threads {
            thread.join().unwrap();
        }
        assert!(running.token.is_cancelled());
        drop(running);
        for id in ids {
            assert_eq!(release(id), 0);
        }
        let id = create();
        assert_ne!(id, 0);
        assert_eq!(release(id), 0);
    }
}
