//! Renderer for externally positioned draw commands; this does not do layout.
use crate::{
    image::Argb,
    image::{load_any_image, LoadedImage},
    render::over,
    CancelToken,
};
use std::{
    fs::File,
    io,
    path::{Path, PathBuf},
};

#[derive(Clone, Copy, Debug)]
pub struct Bounds {
    pub left: f64,
    pub top: f64,
    pub right: f64,
    pub bottom: f64,
}
#[derive(Clone, Debug)]
pub enum Command {
    Fill {
        bounds: Bounds,
        color: Argb,
    },
    Stroke {
        bounds: Bounds,
        color: Argb,
        top: f64,
        bottom: f64,
        left: f64,
        right: f64,
    },
    Image {
        bounds: Bounds,
        path: PathBuf,
    },
    Text {
        text: String,
        text_box: Bounds,
        alignment: crate::render::text::Alignment,
        color: Argb,
        font_size: f64,
        font_path: PathBuf,
    },
}
impl Command {
    /// 文字以外の命令の矩形を返す。文字は実ラスタから描画範囲を求める。
    fn bounds(&self) -> Option<Bounds> {
        match self {
            Self::Fill { bounds, .. }
            | Self::Stroke { bounds, .. }
            | Self::Image { bounds, .. } => Some(*bounds),
            Self::Text { .. } => None,
        }
    }
}

/// 不正な入力を示すエラーを生成する。
fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}
/// 中止済みなら Interrupted エラーを返す。
fn cancelled(token: &CancelToken) -> io::Result<()> {
    if token.is_cancelled() {
        Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
    } else {
        Ok(())
    }
}

/// Maximal right/bottom, rounded as Kotlin roundToInt for nonnegative values.
pub fn output_size(commands: &[Command]) -> io::Result<(u32, u32)> {
    let prepared = prepare_text(commands, &CancelToken::new())?;
    output_size_with_text(commands, &prepared, &CancelToken::new())
}

/// 文字命令をラスタ化し、全グリフの保持量と中止条件を検査する。
fn prepare_text(
    commands: &[Command],
    cancel: &CancelToken,
) -> io::Result<Vec<Option<crate::render::text::TextRaster>>> {
    let mut total = 0usize;
    commands
        .iter()
        .enumerate()
        .map(|(index, command)| {
            if index.is_multiple_of(256) {
                cancelled(cancel)?;
            }
            if let Command::Text {
                text,
                text_box,
                alignment,
                font_size,
                font_path,
                ..
            } = command
            {
                let raster = crate::render::text::TextRaster::in_box(
                    text, font_path, *font_size, *text_box, *alignment, cancel,
                )?;
                total = total
                    .checked_add(raster.bytes)
                    .filter(|n| *n <= 32 * 1024 * 1024)
                    .ok_or_else(|| invalid("total glyph memory limit exceeded"))?;
                Ok(Some(raster))
            } else {
                Ok(None)
            }
        })
        .collect()
}

/// 矩形と文字の実描画範囲から出力寸法を計算し、実装上限を検証する。
fn output_size_with_text(
    commands: &[Command],
    text: &[Option<crate::render::text::TextRaster>],
    cancel: &CancelToken,
) -> io::Result<(u32, u32)> {
    let (mut right, mut bottom) = (0.0_f64, 0.0_f64);
    for (index, (command, raster)) in commands.iter().zip(text).enumerate() {
        if index.is_multiple_of(256) {
            cancelled(cancel)?;
        }
        if let Some(raster) = raster {
            right = right.max(raster.right);
            bottom = bottom.max(raster.bottom);
            continue;
        }
        let b = command
            .bounds()
            .ok_or_else(|| invalid("missing text raster"))?;
        if let Command::Stroke {
            top,
            bottom,
            left,
            right,
            ..
        } = command
        {
            if ![*top, *bottom, *left, *right]
                .iter()
                .all(|v| v.is_finite() && *v >= 0.0)
            {
                return Err(invalid("invalid stroke width"));
            }
        }
        if ![b.left, b.top, b.right, b.bottom]
            .iter()
            .all(|v| v.is_finite())
            || b.right <= b.left
            || b.bottom <= b.top
        {
            return Err(invalid("invalid draw bounds"));
        }
        if !(b.right - b.left).is_finite() || !(b.bottom - b.top).is_finite() {
            return Err(invalid("draw bounds overflow"));
        }
        right = right.max(b.right);
        bottom = bottom.max(b.bottom);
    }
    let (width, height) = ((right + 0.5).floor(), (bottom + 0.5).floor());
    if width < 1.0 || height < 1.0 || width > 1_048_576.0 || height > 0x7fff_ffff_u32 as f64 {
        return Err(invalid("invalid output dimensions"));
    }
    Ok((width as u32, height as u32))
}

/// 小数の半開区間を画素中心で整数化し、出力範囲内にクリップする。
fn interval(start: f64, end: f64, limit: u32) -> (u32, u32) {
    let clip = |v: f64| (v - 0.5).ceil().clamp(0.0, f64::from(limit)) as u32;
    (clip(start), clip(end))
}

/// Render ordered fill/image commands into PNG, one row at a time.
/// Input files must remain unchanged during the call. Source raw stores and
/// JPEG coefficient spools share `source_disk_budget`; output staging, codec
/// internals, caches and process memory are outside these partial limits.
#[cfg(any(unix, windows))]
pub fn render_png(
    commands: &[Command],
    output: &Path,
    work_parent: &Path,
    source_disk_budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
    mut progress: impl FnMut(u32, u32),
) -> io::Result<()> {
    render_png_events(
        commands,
        output,
        work_parent,
        source_disk_budget,
        row_budget,
        cancel,
        |event| {
            if let crate::render::execute::RenderEvent::Progress { row, total } = event {
                progress(row, total);
            }
        },
    )
}

/// Like `render_png`, with warnings and progress delivered on the calling thread.
#[cfg(any(unix, windows))]
pub fn render_png_events(
    commands: &[Command],
    output: &Path,
    work_parent: &Path,
    source_disk_budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
    event: impl FnMut(crate::render::execute::RenderEvent<'_>),
) -> io::Result<()> {
    render_events(
        commands,
        output,
        work_parent,
        crate::codecs::OutputFormat::Png {
            compression_level: None,
        },
        source_disk_budget,
        row_budget,
        cancel,
        event,
    )
}

/// 各形式に共通の行描画と原子的な出力確定。
#[cfg(any(unix, windows))]
#[allow(clippy::too_many_arguments)] // Output, resource limits and callbacks are independent rendering inputs.
pub fn render_events(
    commands: &[Command],
    output: &Path,
    work_parent: &Path,
    format: crate::codecs::OutputFormat,
    source_disk_budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
    event: impl FnMut(crate::render::execute::RenderEvent<'_>),
) -> io::Result<()> {
    render_events_with_tracking(
        commands,
        output,
        work_parent,
        format,
        source_disk_budget,
        row_budget,
        cancel,
        false,
        event,
    )
}

/// 必要な場合に出力 staging の記録を作業領域へ残して描画する。
#[cfg(any(unix, windows))]
#[allow(clippy::too_many_arguments)]
pub fn render_events_with_tracking(
    commands: &[Command],
    output: &Path,
    work_parent: &Path,
    format: crate::codecs::OutputFormat,
    source_disk_budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
    track_output: bool,
    mut event: impl FnMut(crate::render::execute::RenderEvent<'_>),
) -> io::Result<()> {
    let text = prepare_text(commands, cancel)?;
    let (width, height) = output_size_with_text(commands, &text, cancel)?;
    let bytes = u64::from(width) * 4;
    if bytes > row_budget {
        return Err(invalid("output row exceeds budget"));
    }
    let mut row = Vec::new();
    row.try_reserve_exact(bytes as usize)
        .map_err(|_| io::Error::other("cannot allocate output row"))?;
    row.resize(bytes as usize, 0);
    let mut active: Vec<Option<(LoadedImage, u64)>> = (0..commands.len()).map(|_| None).collect();
    let mut used = 0_u64;
    cancelled(cancel)?;
    let write = |file: &File| {
        let mut encoder = crate::codecs::ImageEncoder::new(file, width, height, format, cancel)?;
        for y in 0..height {
            cancelled(cancel)?;
            for (i, command) in commands.iter().enumerate() {
                if i.is_multiple_of(256) {
                    cancelled(cancel)?;
                }
                let Some(b) = command.bounds() else { continue };
                let (top, bottom) = interval(b.top, b.bottom, height);
                if y < top || y >= bottom {
                    if let Some((_, size)) = active[i].take() {
                        used -= size;
                    }
                }
            }
            row.fill(0);
            for (i, command) in commands.iter().enumerate() {
                if i.is_multiple_of(256) {
                    cancelled(cancel)?;
                }
                if let Command::Text { color, .. } = command {
                    text[i].as_ref().expect("prepared text").blend_row(
                        y,
                        &mut row,
                        color.rgba(),
                        cancel,
                    )?;
                    continue;
                }
                let b = command.bounds().expect("bounded command");
                let (top, bottom) = interval(b.top, b.bottom, height);
                let (left, right) = interval(b.left, b.right, width);
                if y < top || y >= bottom || left >= right {
                    continue;
                }
                match command {
                    Command::Text { .. } => unreachable!("handled above"),
                    Command::Fill { color, .. } => {
                        if color.0 >> 24 == 0 {
                            continue;
                        }
                        let color = color.rgba();
                        for x in left..right {
                            if x.is_multiple_of(4096) {
                                cancelled(cancel)?;
                            }
                            over(&mut row[x as usize * 4..x as usize * 4 + 4], color);
                        }
                    }
                    Command::Stroke {
                        color,
                        top,
                        bottom,
                        left: stroke_left,
                        right: stroke_right,
                        ..
                    } => {
                        if color.0 >> 24 == 0 {
                            continue;
                        }
                        let color = color.rgba();
                        let cy = f64::from(y) + 0.5;
                        let horizontal = cy < b.top + top || cy >= b.bottom - bottom;
                        for x in left..right {
                            if x.is_multiple_of(4096) {
                                cancelled(cancel)?;
                            }
                            let cx = f64::from(x) + 0.5;
                            if horizontal
                                || cx < b.left + stroke_left
                                || cx >= b.right - stroke_right
                            {
                                over(&mut row[x as usize * 4..x as usize * 4 + 4], color);
                            }
                        }
                    }
                    Command::Image { path, .. } => {
                        if active[i].is_none() {
                            let remaining = source_disk_budget
                                .checked_sub(used)
                                .ok_or_else(|| invalid("source disk budget exceeded"))?;
                            let input = File::open(path)?;
                            for warning in crate::codecs::color_warnings(&input, Some(cancel))? {
                                event(crate::render::execute::RenderEvent::Warning(warning));
                                cancelled(cancel)?;
                            }
                            let image = load_any_image(
                                &input,
                                work_parent,
                                remaining,
                                row_budget,
                                Some(cancel),
                            )?;
                            let (w, h) = image.dimensions();
                            let size = crate::image::storage_bytes(w, h)?;
                            used = used
                                .checked_add(size)
                                .filter(|n| *n <= source_disk_budget)
                                .ok_or_else(|| invalid("source disk budget exceeded"))?;
                            active[i] = Some((image, size));
                        }
                        let image = &mut active[i].as_mut().expect("loaded image").0;
                        for x in left..right {
                            if x % 1024 == 0 {
                                cancelled(cancel)?;
                            }
                            let pixel = crate::image::sample_region(
                                image,
                                (b.left, b.top, b.right, b.bottom),
                                u64::from(x),
                                u64::from(y),
                                Some(cancel),
                            )?;
                            over(&mut row[x as usize * 4..x as usize * 4 + 4], pixel);
                        }
                    }
                }
            }
            encoder.write_row(&row)?;
            event(crate::render::execute::RenderEvent::Progress {
                row: y + 1,
                total: height,
            });
        }
        encoder.finish()
    };
    if track_output {
        crate::work::write_atomic_cancelable_tracked(output, work_parent, cancel, write)
    } else {
        crate::work::write_atomic_cancelable(output, cancel, write)
    }
}
