//! PNG の行単位の出力。
use super::ffi::png::*;
use super::raw_handle;
use std::{fs::File, io};

/// Incremental RGBA PNG output. Rows outside each image are transparent.
/// The encoder borrows the already-open destination for its lifetime.
#[cfg(any(unix, windows))]
pub struct PngEncoder<'a> {
    writer: Option<std::ptr::NonNull<std::ffi::c_void>>,
    width: u32,
    _output: std::marker::PhantomData<&'a File>,
}
#[cfg(any(unix, windows))]
impl<'a> PngEncoder<'a> {
    /// 標準設定で PNG 行エンコーダーを開始する。
    pub fn new(output: &'a File, width: u32, height: u32) -> io::Result<Self> {
        let writer = unsafe { pictsumu_png_encoder_start(raw_handle(output), width, height) };
        Self::from_raw(writer, width)
    }
    /// Use only when the RGBA samples are known to be sRGB.
    pub fn new_srgb(output: &'a File, width: u32, height: u32) -> io::Result<Self> {
        let writer = unsafe { pictsumu_png_encoder_start_srgb(raw_handle(output), width, height) };
        Self::from_raw(writer, width)
    }
    /// 無劣化 PNG の圧縮レベルを 0〜9 で指定する。
    pub fn new_srgb_compressed(
        output: &'a File,
        width: u32,
        height: u32,
        level: u8,
    ) -> io::Result<Self> {
        if level > 9 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid PNG compression level",
            ));
        }
        let writer = unsafe {
            pictsumu_png_encoder_start_compressed(
                raw_handle(output),
                width,
                height,
                i32::from(level),
            )
        };
        Self::from_raw(writer, width)
    }
    /// ネイティブエンコーダーの非NULLポインタを所有するラッパーへ変換する。
    fn from_raw(writer: *mut std::ffi::c_void, width: u32) -> io::Result<Self> {
        Ok(Self {
            writer: Some(
                std::ptr::NonNull::new(writer)
                    .ok_or_else(|| io::Error::other("cannot create PNG stack encoder"))?,
            ),
            width,
            _output: std::marker::PhantomData,
        })
    }
    /// Write one full RGBA row; data length must match the output width.
    pub fn write_row(&mut self, row: &[u8]) -> io::Result<()> {
        let expected = (self.width as usize)
            .checked_mul(4)
            .ok_or_else(|| io::Error::other("row size overflow"))?;
        if row.len() != expected {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "wrong row length",
            ));
        }
        let writer = self.writer.expect("encoder already finished");
        if unsafe { pictsumu_png_encoder_write_row(writer.as_ptr(), row.as_ptr(), row.len()) } == 0
        {
            Ok(())
        } else {
            Err(io::Error::other("cannot write PNG output row"))
        }
    }
    /// PNG エンコードを確定し、ネイティブハンドルを消費する。
    pub fn finish(mut self) -> io::Result<()> {
        let writer = self.writer.take().expect("encoder already finished");
        if unsafe { pictsumu_png_encoder_finish(writer.as_ptr()) } == 0 {
            Ok(())
        } else {
            Err(io::Error::other("cannot finish PNG stack"))
        }
    }
}
#[cfg(any(unix, windows))]
impl Drop for PngEncoder<'_> {
    /// 未確定の PNG エンコーダーを中止して解放する。
    fn drop(&mut self) {
        if let Some(writer) = self.writer.take() {
            unsafe { pictsumu_png_encoder_abort(writer.as_ptr()) }
        }
    }
}
