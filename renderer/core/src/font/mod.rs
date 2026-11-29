//! FreeType フォントとグリフビットマップの所有権。
use std::{
    ffi::c_void,
    fs::File,
    io::{self, Read},
    path::Path,
    ptr::NonNull,
};
const MAX_FONT_BYTES: u64 = 32 * 1024 * 1024;
/// 不正な入力を示すエラーを生成する。
fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}
#[repr(C)]
struct RawGlyph {
    pixels: *const u8,
    width: i32,
    height: i32,
    pitch: i32,
    left: i32,
    top: i32,
    pixel_mode: i32,
    num_grays: i32,
    advance: i64,
    index: u32,
}
extern "C" {
    /// 借用中のフォントバイト列と文字サイズからネイティブフォントを開く。
    fn pictsumu_font_open(bytes: *const u8, len: usize, size_26_6: i64) -> *mut c_void;
    /// ネイティブフォントハンドルを解放する。
    fn pictsumu_font_close(font: *mut c_void);
    /// ネイティブフォントの行高を返す。
    fn pictsumu_font_line_height(font: *mut c_void) -> i64;
    /// 文字のグリフ画像とメトリクスを取得する C API。
    fn pictsumu_font_glyph(
        font: *mut c_void,
        cp: u32,
        prev: u32,
        glyph: *mut RawGlyph,
        kerning: *mut i64,
    ) -> i32;
}
pub(crate) struct Font {
    handle: NonNull<c_void>,
    _bytes: Vec<u8>,
}
impl Drop for Font {
    /// ネイティブフォントを閉じる。
    fn drop(&mut self) {
        unsafe {
            pictsumu_font_close(self.handle.as_ptr());
        }
    }
}
pub(crate) struct RasterGlyph {
    pub(crate) left: i32,
    pub(crate) top: i32,
    pub(crate) width: usize,
    pub(crate) height: usize,
    pub(crate) pixels: Vec<u8>,
    pub(crate) advance: i64,
    pub(crate) index: u32,
    pub(crate) kern: i64,
}
impl Font {
    /// 上限付きでフォントを読み込み、指定サイズで初期化する。
    pub(crate) fn open(path: &Path, size: f64) -> io::Result<Self> {
        let mut bytes = Vec::new();
        File::open(path)?
            .take(MAX_FONT_BYTES + 1)
            .read_to_end(&mut bytes)?;
        if bytes.len() as u64 > MAX_FONT_BYTES {
            return Err(invalid("font exceeds size limit"));
        }
        let handle = NonNull::new(unsafe {
            pictsumu_font_open(bytes.as_ptr(), bytes.len(), (size * 64.0).round() as i64)
        })
        .ok_or_else(|| invalid("cannot open font"))?;
        Ok(Font {
            handle,
            _bytes: bytes,
        })
    }
    /// フォントの行高を取得し、有効な画素単位に変換する。
    pub(crate) fn line_height(&self) -> io::Result<u64> {
        let height = unsafe { pictsumu_font_line_height(self.handle.as_ptr()) };
        if height < 0 {
            return Err(invalid("invalid font line height"));
        }
        Ok(((height + 32) / 64).max(1) as u64)
    }
    /// 文字のグリフ・カーニング・メトリクスを取得し、画素予算を検査する。
    pub(crate) fn glyph(
        &self,
        ch: char,
        previous: u32,
        remaining: usize,
    ) -> io::Result<RasterGlyph> {
        let mut raw = RawGlyph {
            pixels: std::ptr::null(),
            width: 0,
            height: 0,
            pitch: 0,
            left: 0,
            top: 0,
            pixel_mode: 0,
            num_grays: 0,
            advance: 0,
            index: 0,
        };
        let mut kern = 0;
        if unsafe {
            pictsumu_font_glyph(
                self.handle.as_ptr(),
                ch as u32,
                previous,
                &mut raw,
                &mut kern,
            )
        } == 0
        {
            return Err(invalid("cannot rasterize glyph"));
        }
        if raw.index == 0 {
            return Err(invalid("font does not contain a requested character"));
        }
        let width = raw.width as usize;
        let height = raw.height as usize;
        let len = width
            .checked_mul(height)
            .ok_or_else(|| invalid("glyph size overflow"))?;
        if len > remaining {
            return Err(invalid("glyph memory limit exceeded"));
        }
        let mut pixels = vec![0; len];
        if len != 0 {
            let packed_width = match raw.pixel_mode {
                1 => width.div_ceil(8), // FT_PIXEL_MODE_MONO
                2 => width,             // FT_PIXEL_MODE_GRAY
                _ => return Err(invalid("unsupported glyph bitmap")),
            };
            if raw.pixels.is_null() || (raw.pitch.unsigned_abs() as usize) < packed_width {
                return Err(invalid("invalid glyph bitmap"));
            }
            for row in 0..height {
                // FreeType's signed pitch is the offset for moving down one row.
                let offset = (row as isize)
                    .checked_mul(raw.pitch as isize)
                    .ok_or_else(|| invalid("glyph offset overflow"))?;
                let source =
                    unsafe { std::slice::from_raw_parts(raw.pixels.offset(offset), packed_width) };
                for col in 0..width {
                    pixels[row * width + col] = if raw.pixel_mode == 1 {
                        if source[col / 8] & (0x80 >> (col % 8)) != 0 {
                            255
                        } else {
                            0
                        }
                    } else if raw.num_grays > 1 {
                        ((u32::from(source[col]) * 255) / (raw.num_grays - 1) as u32).min(255) as u8
                    } else {
                        return Err(invalid("invalid glyph gray levels"));
                    };
                }
            }
        }
        Ok(RasterGlyph {
            left: raw.left,
            top: raw.top,
            width,
            height,
            pixels,
            advance: raw.advance,
            index: raw.index,
            kern,
        })
    }
}
