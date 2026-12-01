//! render・thumbnail共通の進捗通知の間引き。
use super::execute::RenderEvent;
use std::time::{Duration, Instant};

/// 同一処理の進捗コールバックの最小間隔。
const INTERVAL: Duration = Duration::from_secs(1);

/// ループ内の最初の進捗は直ちに通知し、以降は前回の通知から1秒以上経過した場合だけ通知する。
/// 完了・エラー・中止は進捗とは別経路で返す。
#[derive(Default)]
pub(super) struct ProgressThrottle {
    last: Option<Instant>,
}

impl ProgressThrottle {
    /// 完了行数を必要な場合だけ呼出し元へ通知する。単調時計を使用する。
    pub(super) fn report(&mut self, row: u32, total: u32, event: &mut impl FnMut(RenderEvent<'_>)) {
        if self.should_report(Instant::now()) {
            event(RenderEvent::Progress { row, total });
        }
    }

    /// 行処理終了後、間引きとは無関係に後処理開始を通知する。
    /// row == total はエンコード完了や出力確定ではなく、後処理中を意味する。
    pub(super) fn finish_rows(&self, total: u32, event: &mut impl FnMut(RenderEvent<'_>)) {
        event(RenderEvent::Progress { row: total, total });
    }

    /// 通知時だけ前回時刻を更新し、抑制された行では更新しない。
    fn should_report(&mut self, now: Instant) -> bool {
        if self
            .last
            .is_some_and(|last| now.duration_since(last) < INTERVAL)
        {
            return false;
        }
        self.last = Some(now);
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 初回・1秒境界・抑制時の時刻非更新を待機なしで確認する。
    #[test]
    fn progress_is_spaced_from_previous_delivered_callback() {
        let start = Instant::now();
        let mut progress = ProgressThrottle::default();
        assert!(progress.should_report(start));
        assert!(!progress.should_report(start));
        assert!(!progress.should_report(start + Duration::from_millis(999)));
        assert!(progress.should_report(start + INTERVAL));
        assert!(!progress.should_report(start + Duration::from_millis(1999)));
        assert!(progress.should_report(start + INTERVAL * 2));
        assert!(ProgressThrottle::default().should_report(start));
    }
}
