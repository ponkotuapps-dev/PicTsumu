//! ベンチマーク専用の有界RGBA画像と作業領域。
use pictsumu_renderer_core::image::{ImageLike, Rect};
use std::{
    fs, io,
    path::PathBuf,
    time::{SystemTime, UNIX_EPOCH},
};

/// 試験専用の連続メモリ画像の上限。
pub const MEMORY_INPUT_BUDGET: u64 = 64 * 1024 * 1024;

/// 計測専用のディレクトリを所有し、終了時に回収する。
pub struct WorkDir(pub PathBuf);
impl WorkDir {
    /// 既存の内容を変更せず、指定されたファイルシステム上に作業領域を作る。
    pub fn new(label: &str) -> Self {
        let parent = std::env::var_os("PICTSUMU_BENCH_WORK_DIR")
            .map(PathBuf::from)
            .unwrap_or_else(std::env::temp_dir);
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let path = parent.join(format!(
            "pictsumu-{}-bench-{}-{nonce}",
            label.to_ascii_lowercase(),
            std::process::id()
        ));
        fs::create_dir(&path).expect("create benchmark work directory");
        eprintln!("{label} benchmark work: {}", path.display());
        Self(path)
    }
}
impl Drop for WorkDir {
    /// 所有する計測専用ディレクトリを回収する。
    fn drop(&mut self) {
        if let Err(error) = fs::remove_dir_all(&self.0) {
            eprintln!("Cannot remove benchmark work {}: {error}", self.0.display());
        }
    }
}

/// タイル入力コストと比較するための、試験専用の連続メモリ画像。
/// 製品の巨大画像デコード経路には使用しない。
pub struct MemoryImage {
    width: u64,
    height: u64,
    pixels: Vec<u8>,
}
impl MemoryImage {
    /// 指定された寸法と連続RGBA8バッファで試験画像を作る。64 MiBを上限とする。
    pub fn new(width: u64, height: u64, pixels: Vec<u8>) -> Self {
        assert_eq!(
            width.checked_mul(height).and_then(|n| n.checked_mul(4)),
            Some(pixels.len() as u64)
        );
        assert!(width > 0 && height > 0 && pixels.len() as u64 <= MEMORY_INPUT_BUDGET);
        Self {
            width,
            height,
            pixels,
        }
    }
}
impl ImageLike for MemoryImage {
    /// メモリ上の画像の寸法を返す。
    fn dimensions(&self) -> (u64, u64) {
        (self.width, self.height)
    }

    /// 指定された半開矩形を、元画像の RGBA 順のままコピーする。
    fn get_range(&mut self, rect: Rect, output: &mut [u8]) -> io::Result<()> {
        if rect.left < 0
            || rect.top < 0
            || rect.left >= rect.right
            || rect.top >= rect.bottom
            || rect.right as u64 > self.width
            || rect.bottom as u64 > self.height
            || rect
                .width()
                .checked_mul(rect.height())
                .and_then(|n| n.checked_mul(4))
                != Some(output.len() as u64)
        {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid memory image region",
            ));
        }
        let row_bytes = rect.width() as usize * 4;
        for (y, dest) in output.chunks_exact_mut(row_bytes).enumerate() {
            let start = ((rect.top as usize + y) * self.width as usize + rect.left as usize) * 4;
            dest.copy_from_slice(&self.pixels[start..start + row_bytes]);
        }
        Ok(())
    }
}
