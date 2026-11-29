//! Bounded FreeType glyph rasterization for one line of positioned text.
use crate::CancelToken;
use std::{io, path::Path};

const MAX_GLYPH_BYTES: usize = 32 * 1024 * 1024;
const MAX_TEXT_CHARS: usize = 10_000;

/// 文字の実描画範囲と配置矩形の揃え方。
#[derive(Clone, Copy, Debug)]
pub enum Alignment {
    Start,
    Center,
    End,
}
impl Alignment {
    /// 左右の境界から文字揃えの基準位置を選択する。
    fn anchor(self, left: f64, right: f64) -> f64 {
        match self {
            Self::Start => left,
            Self::Center => (left + right) / 2.0,
            Self::End => right,
        }
    }
}
struct Glyph {
    left: i64,
    top: i64,
    width: usize,
    height: usize,
    pixels: Vec<u8>,
}
#[derive(Clone, Copy, Debug, serde::Serialize, PartialEq, Eq)]
pub struct TextBounds {
    pub left: i64,
    pub top: i64,
    pub right: i64,
    pub bottom: i64,
}

pub struct TextRaster {
    glyphs: Vec<Glyph>,
    pub right: f64,
    pub bottom: f64,
    pub bytes: usize,
    pub bounds: TextBounds,
    clip: Option<TextBounds>,
}
/// 不正な入力を示すエラーを生成する。
fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}
impl TextRaster {
    /// 文字列・フォント・位置・揃えからグリフラスタを構築する。
    pub fn new(
        text: &str,
        path: &Path,
        size: f64,
        x: f64,
        y: f64,
        alignment: Alignment,
        cancel: &CancelToken,
    ) -> io::Result<Self> {
        if text.is_empty()
            || text.chars().count() > MAX_TEXT_CHARS
            || text.chars().any(|c| c.is_control())
        {
            return Err(invalid("text must be a nonempty single line"));
        }
        if !size.is_finite()
            || !(1.0 / 64.0..=4096.0).contains(&size)
            || !x.is_finite()
            || !y.is_finite()
            || x.abs() > 2_147_483_647.0
            || y.abs() > 2_147_483_647.0
        {
            return Err(invalid("invalid text position or font size"));
        }
        let font = crate::font::Font::open(path, size)?;
        Self::with_font(text, &font, x, y, alignment, cancel)
    }
    /// 開いたフォントを使い、文字ラスタの配置と保持量を計算する。
    fn with_font(
        text: &str,
        font: &crate::font::Font,
        x: f64,
        y: f64,
        alignment: Alignment,
        cancel: &CancelToken,
    ) -> io::Result<Self> {
        let mut glyphs = Vec::new();
        let mut total = 0usize;
        let mut pen = 0i64;
        let mut previous = 0;
        for ch in text.chars() {
            if cancel.is_cancelled() {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let raw = font.glyph(ch, previous, MAX_GLYPH_BYTES - total)?;
            total += raw.pixels.len();
            pen = pen
                .checked_add(raw.kern)
                .ok_or_else(|| invalid("text width overflow"))?;
            glyphs.push(Glyph {
                left: (pen as f64 / 64.0).round() as i64 + i64::from(raw.left),
                top: -i64::from(raw.top),
                width: raw.width,
                height: raw.height,
                pixels: raw.pixels,
            });
            pen = pen
                .checked_add(raw.advance)
                .ok_or_else(|| invalid("text width overflow"))?;
            previous = raw.index;
        }
        // Anchor the rendered glyph bounds rather than the pen origin, which includes side bearings.
        let ink_left = glyphs
            .iter()
            .filter(|g| g.width > 0 && g.height > 0)
            .map(|g| g.left)
            .min()
            .unwrap_or(0);
        let ink_right = glyphs
            .iter()
            .filter(|g| g.width > 0 && g.height > 0)
            .map(|g| g.left + g.width as i64)
            .max()
            .unwrap_or(0);
        let anchor = alignment.anchor(ink_left as f64, ink_right as f64);
        let origin_x = (x - anchor).round() as i64;
        let baseline = y.round() as i64;
        let mut right = 0i64;
        let mut bottom = 0i64;
        let mut bounds: Option<TextBounds> = None;
        for glyph in &mut glyphs {
            glyph.left = glyph
                .left
                .checked_add(origin_x)
                .ok_or_else(|| invalid("text coordinate overflow"))?;
            glyph.top = glyph
                .top
                .checked_add(baseline)
                .ok_or_else(|| invalid("text coordinate overflow"))?;
            if glyph.width != 0 && glyph.height != 0 {
                let glyph_right = glyph
                    .left
                    .checked_add(glyph.width as i64)
                    .ok_or_else(|| invalid("text coordinate overflow"))?;
                let glyph_bottom = glyph
                    .top
                    .checked_add(glyph.height as i64)
                    .ok_or_else(|| invalid("text coordinate overflow"))?;
                bounds = Some(match bounds {
                    None => TextBounds {
                        left: glyph.left,
                        top: glyph.top,
                        right: glyph_right,
                        bottom: glyph_bottom,
                    },
                    Some(b) => TextBounds {
                        left: b.left.min(glyph.left),
                        top: b.top.min(glyph.top),
                        right: b.right.max(glyph_right),
                        bottom: b.bottom.max(glyph_bottom),
                    },
                });
                right = right.max(
                    glyph
                        .left
                        .checked_add(glyph.width as i64)
                        .ok_or_else(|| invalid("text coordinate overflow"))?,
                );
                bottom = bottom.max(
                    glyph
                        .top
                        .checked_add(glyph.height as i64)
                        .ok_or_else(|| invalid("text coordinate overflow"))?,
                );
            }
        }
        Ok(Self {
            glyphs,
            right: right as f64,
            bottom: bottom as f64,
            bytes: total,
            clip: None,
            bounds: bounds.unwrap_or(TextBounds {
                left: 0,
                top: 0,
                right: 0,
                bottom: 0,
            }),
        })
    }
    /// Lay out text within a half-open box, clipping any overflow.
    pub fn in_box(
        text: &str,
        path: &Path,
        size: f64,
        area: super::draw::Bounds,
        alignment: Alignment,
        cancel: &CancelToken,
    ) -> io::Result<Self> {
        if ![area.left, area.top, area.right, area.bottom]
            .iter()
            .all(|v| v.is_finite() && v.abs() <= 2_147_483_647.0)
            || area.right <= area.left
            || area.bottom <= area.top
        {
            return Err(invalid("invalid text box"));
        }
        let font_path = path.to_str().ok_or_else(|| invalid("invalid font path"))?;
        let (metrics, ranges) = super::text_bounds::measure(
            text,
            font_path,
            size,
            Some((area.right - area.left).floor() as u64),
            cancel,
        )?;
        let font = crate::font::Font::open(path, size)?;
        let clip = TextBounds {
            left: area.left.round() as i64,
            top: area.top.round() as i64,
            right: area.right.round() as i64,
            bottom: area.bottom.round() as i64,
        };
        let x = alignment.anchor(area.left, area.right);
        let baseline = area.top - metrics.bounds.top as f64;
        let mut glyphs = Vec::new();
        let mut bytes = 0usize;
        let mut union: Option<TextBounds> = None;
        for (index, range) in ranges.into_iter().enumerate() {
            cancel.check()?;
            let line = Self::with_font(
                &text[range],
                &font,
                x,
                baseline + index as f64 * metrics.line_height as f64,
                alignment,
                cancel,
            )?;
            bytes = bytes
                .checked_add(line.bytes)
                .filter(|n| *n <= MAX_GLYPH_BYTES)
                .ok_or_else(|| invalid("total glyph memory limit exceeded"))?;
            if line.bounds.right > line.bounds.left && line.bounds.bottom > line.bounds.top {
                let b = TextBounds {
                    left: line.bounds.left.max(clip.left),
                    top: line.bounds.top.max(clip.top),
                    right: line.bounds.right.min(clip.right),
                    bottom: line.bounds.bottom.min(clip.bottom),
                };
                if b.right > b.left && b.bottom > b.top {
                    union = Some(match union {
                        None => b,
                        Some(old) => TextBounds {
                            left: old.left.min(b.left),
                            top: old.top.min(b.top),
                            right: old.right.max(b.right),
                            bottom: old.bottom.max(b.bottom),
                        },
                    });
                }
            }
            glyphs.extend(line.glyphs);
        }
        let bounds = union.unwrap_or(TextBounds {
            left: 0,
            top: 0,
            right: 0,
            bottom: 0,
        });
        Ok(Self {
            glyphs,
            right: bounds.right.max(0) as f64,
            bottom: bounds.bottom.max(0) as f64,
            bytes,
            bounds,
            clip: Some(clip),
        })
    }
    /// 対象行に重なる文字画素を指定色で合成する。
    pub fn blend_row(
        &self,
        y: u32,
        row: &mut [u8],
        color: [u8; 4],
        cancel: &CancelToken,
    ) -> io::Result<()> {
        if let Some(clip) = self.clip {
            if i64::from(y) < clip.top || i64::from(y) >= clip.bottom {
                return Ok(());
            }
        }
        let output_width = row.len() / 4;
        for glyph in &self.glyphs {
            if cancel.is_cancelled() {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let gy = i64::from(y) - glyph.top;
            if gy < 0 || gy >= glyph.height as i64 {
                continue;
            }
            let left = glyph.left.max(0).max(self.clip.map_or(0, |b| b.left));
            let right = (glyph.left + glyph.width as i64)
                .min(output_width as i64)
                .min(self.clip.map_or(i64::MAX, |b| b.right));
            for px in left..right {
                let coverage = glyph.pixels[gy as usize * glyph.width + (px - glyph.left) as usize];
                let mut src = color;
                src[3] = ((u16::from(src[3]) * u16::from(coverage) + 127) / 255) as u8;
                crate::render::over(&mut row[px as usize * 4..px as usize * 4 + 4], src);
            }
        }
        Ok(())
    }
}
