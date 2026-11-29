//! One-shot cooperative cancellation with an atomic output-publication gate.
use std::{
    io,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc, Mutex,
    },
};

#[derive(Clone, Default)]
pub struct CancelToken(Arc<Inner>);
#[derive(Default)]
struct Inner {
    cancelled: AtomicBool,
    published: Mutex<bool>,
}

impl CancelToken {
    /// 未中止・未公開の新しい処理用トークンを作成する。
    pub fn new() -> Self {
        Self::default()
    }
    /// Returns false if the output was already published.
    pub fn cancel(&self) -> bool {
        let published = self.0.published.lock().unwrap_or_else(|e| e.into_inner());
        if *published {
            return false;
        }
        self.0.cancelled.store(true, Ordering::Release);
        true
    }
    /// 中止済みなら Interrupted エラーを返す。
    pub(crate) fn check(&self) -> io::Result<()> {
        if self.is_cancelled() {
            Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
        } else {
            Ok(())
        }
    }
    /// 共有された中止フラグの状態を取得する。
    pub fn is_cancelled(&self) -> bool {
        self.0.cancelled.load(Ordering::Acquire)
    }
    /// 中止と競合しないよう公開処理を一度だけ実行し、成功を記録する。
    pub(crate) fn publish(&self, action: impl FnOnce() -> io::Result<()>) -> io::Result<()> {
        let mut published = self.0.published.lock().unwrap_or_else(|e| e.into_inner());
        if *published {
            return Err(io::Error::new(
                io::ErrorKind::AlreadyExists,
                "cancellation token already published",
            ));
        }
        if self.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        action()?;
        *published = true;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    //! 出力公開と中止の競合時に片方だけ成立することを検証する。
    use super::*;
    use std::sync::Barrier;

    /// Test case: Cancelled token never publishes.
    #[test]
    fn cancelled_token_never_publishes() {
        let token = CancelToken::new();
        assert!(token.cancel());
        let result = token.publish(|| panic!("cancelled output must not be published"));
        assert_eq!(result.unwrap_err().kind(), io::ErrorKind::Interrupted);
    }

    /// Test case: Publication and cancel have one winner.
    #[test]
    fn publication_and_cancel_have_one_winner() {
        let token = CancelToken::new();
        let rendezvous = Arc::new(Barrier::new(2));
        let publish_token = token.clone();
        let publish_barrier = Arc::clone(&rendezvous);
        let publisher = std::thread::spawn(move || {
            publish_token.publish(|| {
                publish_barrier.wait();
                publish_barrier.wait();
                Ok(())
            })
        });
        rendezvous.wait();
        let cancel_token = token.clone();
        let canceller = std::thread::spawn(move || cancel_token.cancel());
        rendezvous.wait();
        assert!(publisher.join().unwrap().is_ok());
        assert!(!canceller.join().unwrap());
        assert!(!token.is_cancelled());
        assert_eq!(
            token
                .publish(|| panic!("token must not publish twice"))
                .unwrap_err()
                .kind(),
            io::ErrorKind::AlreadyExists
        );
    }
}
