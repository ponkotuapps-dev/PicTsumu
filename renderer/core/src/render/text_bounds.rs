//! Text ink bounds relative to start alignment and the first baseline.
use super::text::{Alignment, TextBounds, TextRaster};
use crate::CancelToken;
use serde::{Deserialize, Serialize};
use std::{io, path::Path};
use unicode_segmentation::UnicodeSegmentation;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Request {
    text: String,
    font: String,
    font_size: f64,
    max_width: Option<u64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TextBoundsResult {
    #[serde(flatten)]
    pub bounds: TextBounds,
    pub line_height: u64,
    pub last_base_line: u64,
    pub line_starts: Vec<i32>,
    pub line_ends: Vec<i64>,
}

/// 不正な入力を示すエラーを生成する。
fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}

struct Glyph {
    left: i64,
    top: i64,
    width: i64,
    height: i64,
    advance: i64,
    kern: i64,
    grapheme_end: bool,
    byte_end: usize,
}

/// Measure LTR text with optional grapheme-cluster soft wrapping.
/// Coordinates use the first baseline as y=0 and the line's ink start as x=0.
pub fn measure_request(path: &Path, cancel: &CancelToken) -> io::Result<TextBoundsResult> {
    let request: Request = super::request::read(path, cancel)?;
    Ok(measure(
        &request.text,
        &request.font,
        request.font_size,
        request.max_width,
        cancel,
    )?
    .0)
}

/// 文字境界と折返し位置を計算し、各行の UTF-8 バイト範囲も返す。
pub(super) fn measure(
    text: &str,
    font_path: &str,
    font_size: f64,
    max_width: Option<u64>,
    cancel: &CancelToken,
) -> io::Result<(TextBoundsResult, Vec<std::ops::Range<usize>>)> {
    if font_path.is_empty() || font_path.len() > 4096 || font_path.contains('\0') {
        return Err(invalid("invalid font path"));
    }
    if text.is_empty() || text.chars().count() > 10_000 || text.chars().any(char::is_control) {
        return Err(invalid("text must be a nonempty single line"));
    }
    if !font_size.is_finite() || !(1.0 / 64.0..=4096.0).contains(&font_size) {
        return Err(invalid("invalid font size"));
    }
    cancel.check()?;
    let font = crate::font::Font::open(Path::new(font_path), font_size)?;
    let line_height = font.line_height()?;
    if max_width.is_none() {
        let bounds = TextRaster::new(
            text,
            Path::new(font_path),
            font_size,
            0.0,
            0.0,
            Alignment::Start,
            cancel,
        )?
        .bounds;
        cancel.check()?;
        return Ok((
            TextBoundsResult {
                bounds,
                line_height,
                last_base_line: 0,
                line_starts: vec![0],
                line_ends: vec![bounds.right],
            },
            std::iter::once(0..text.len()).collect(),
        ));
    }
    let max_width = max_width.unwrap();
    let mut glyphs = Vec::new();
    let mut previous = 0;
    let mut glyph_bytes = 0usize;
    for (cluster_offset, cluster) in text.grapheme_indices(true) {
        for (relative, ch) in cluster.char_indices() {
            cancel.check()?;
            let raw = font.glyph(ch, previous, 32 * 1024 * 1024 - glyph_bytes)?;
            glyph_bytes += raw.pixels.len();
            glyphs.push(Glyph {
                left: i64::from(raw.left),
                top: -i64::from(raw.top),
                width: raw.width as i64,
                height: raw.height as i64,
                advance: raw.advance,
                kern: raw.kern,
                grapheme_end: relative + ch.len_utf8() == cluster.len(),
                byte_end: cluster_offset + relative + ch.len_utf8(),
            });
            previous = raw.index;
        }
    }
    let mut start = 0usize;
    let mut lines = 0u64;
    let mut union: Option<TextBounds> = None;
    let mut line_starts = Vec::new();
    let mut line_ends = Vec::new();
    let mut ranges = Vec::new();
    while start < glyphs.len() {
        cancel.check()?;
        let mut pen = 0i64;
        let mut ink_left = i64::MAX;
        let mut ink_right = i64::MIN;
        let mut end = start;
        let mut last_boundary = start;
        while end < glyphs.len() {
            let g = &glyphs[end];
            let positioned = pen
                .checked_add(if end == start { 0 } else { g.kern })
                .ok_or_else(|| invalid("text width overflow"))?;
            let x = (positioned as f64 / 64.0).round() as i64 + g.left;
            let next_left = if g.width > 0 && g.height > 0 {
                ink_left.min(x)
            } else {
                ink_left
            };
            let next_right = if g.width > 0 && g.height > 0 {
                ink_right.max(x + g.width)
            } else {
                ink_right
            };
            let next_pen = positioned
                .checked_add(g.advance)
                .ok_or_else(|| invalid("text width overflow"))?;
            let width = ((next_pen.max(0) + 63) / 64).max(if next_right == i64::MIN {
                0
            } else {
                next_right.max(0) - next_left.min(0)
            }) as u64;
            if width > max_width && last_boundary > start {
                end = last_boundary;
                break;
            }
            pen = next_pen;
            ink_left = next_left;
            ink_right = next_right;
            end += 1;
            if g.grapheme_end {
                last_boundary = end;
                if width > max_width {
                    break;
                }
            }
        }

        // At least one complete grapheme belongs to each line, even if too wide.
        if end == start {
            return Err(invalid("cannot wrap text"));
        }
        let mut pen = 0i64;
        let mut local: Option<TextBounds> = None;
        for (index, g) in glyphs[start..end].iter().enumerate() {
            cancel.check()?;
            pen = pen
                .checked_add(if index == 0 { 0 } else { g.kern })
                .ok_or_else(|| invalid("text width overflow"))?;
            let x = (pen as f64 / 64.0).round() as i64 + g.left;
            if g.width > 0 && g.height > 0 {
                let b = TextBounds {
                    left: x,
                    top: g.top,
                    right: x + g.width,
                    bottom: g.top + g.height,
                };
                local = Some(match local {
                    None => b,
                    Some(old) => TextBounds {
                        left: old.left.min(b.left),
                        top: old.top.min(b.top),
                        right: old.right.max(b.right),
                        bottom: old.bottom.max(b.bottom),
                    },
                });
            }
            pen = pen
                .checked_add(g.advance)
                .ok_or_else(|| invalid("text width overflow"))?;
        }
        ranges.push(
            if start == 0 {
                0
            } else {
                glyphs[start - 1].byte_end
            }..glyphs[end - 1].byte_end,
        );
        line_starts.push(0);
        line_ends.push(local.as_ref().map_or(0, |b| b.right - b.left));
        if let Some(mut b) = local {
            b.right -= b.left;
            b.left = 0;
            let baseline = i64::try_from(
                lines
                    .checked_mul(line_height)
                    .ok_or_else(|| invalid("text height overflow"))?,
            )
            .map_err(|_| invalid("text height overflow"))?;
            b.top = b
                .top
                .checked_add(baseline)
                .ok_or_else(|| invalid("text height overflow"))?;
            b.bottom = b
                .bottom
                .checked_add(baseline)
                .ok_or_else(|| invalid("text height overflow"))?;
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
        lines += 1;
        start = end;
    }
    cancel.check()?;
    Ok((
        TextBoundsResult {
            bounds: union.unwrap_or(TextBounds {
                left: 0,
                top: 0,
                right: 0,
                bottom: 0,
            }),
            line_height,
            line_starts,
            line_ends,
            last_base_line: (lines - 1)
                .checked_mul(line_height)
                .ok_or_else(|| invalid("text height overflow"))?,
        },
        ranges,
    ))
}
