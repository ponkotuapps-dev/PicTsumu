//! Shared single-shot draw request validation and execution.
use crate::render::draw_request::{DrawCommand, DrawRequest};
use crate::{
    image::Argb,
    render::draw::{self, Bounds, Command},
    CancelToken,
};
use std::{
    io,
    path::{Path, PathBuf},
};

fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}
fn path(value: &str) -> io::Result<PathBuf> {
    if value.is_empty() || value.len() > 4096 || value.contains('\0') {
        return Err(invalid("invalid path"));
    }
    Ok(PathBuf::from(value))
}
fn color(value: &str) -> io::Result<Argb> {
    if value.len() != 9
        || !value.starts_with('#')
        || !value.as_bytes()[1..].iter().all(u8::is_ascii_hexdigit)
    {
        return Err(invalid("color must be #AARRGGBB"));
    }
    Ok(Argb(
        u32::from_str_radix(&value[1..], 16).map_err(|_| invalid("invalid color"))?,
    ))
}
/// Events are delivered synchronously on the rendering thread.
pub enum RenderEvent<'a> {
    Progress { row: u32, total: u32 },
    Warning(&'a str),
    Log(&'a str),
    Error(&'a str),
}

pub fn render_request(
    input: &Path,
    cancel: &CancelToken,
    mut event: impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    event(RenderEvent::Log("Render started"));
    let result = crate::codecs::diagnostics::capture(&mut event, |event| {
        super::request::read(input, cancel).and_then(|spec| render_spec(spec, cancel, false, event))
    });
    if let Err(error) = &result {
        let message = format!("Render failed: {error}");
        event(RenderEvent::Error(&message));
    }
    result
}

/// Render a bounded JSON5 request already received from a trusted caller's pipe.
pub fn render_request_bytes(
    input: &[u8],
    cancel: &CancelToken,
    event: impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    render_request_bytes_with_tracking(input, cancel, false, event)
}

/// パイプから受け取った描画要求で、出力 staging の追跡を選択する。
pub fn render_request_bytes_with_tracking(
    input: &[u8],
    cancel: &CancelToken,
    track_output: bool,
    mut event: impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    event(RenderEvent::Log("Render started"));
    let result = crate::codecs::diagnostics::capture(&mut event, |event| {
        super::request::parse(input, cancel)
            .and_then(|spec| render_spec(spec, cancel, track_output, event))
    });
    if let Err(error) = &result {
        let message = format!("Render failed: {error}");
        event(RenderEvent::Error(&message));
    }
    result
}

fn render_spec(
    spec: DrawRequest,
    cancel: &CancelToken,
    track_output: bool,
    event: &mut impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    if spec.version != 1 {
        return Err(invalid("unsupported draw request version"));
    }
    let quality = match &spec.output.quality {
        None => None,
        Some(serde_json::Value::Number(n)) => n.as_f64(),
        Some(serde_json::Value::String(s)) => s.parse::<f64>().ok(),
        _ => None,
    };
    if spec.output.quality.is_some() && quality.is_none() {
        return Err(invalid("invalid output quality"));
    }
    let format = match spec.output.format.as_str() {
        "png"
            if quality.is_none()
                && spec.output.background.is_none()
                && spec.output.compression_level.is_none_or(|v| v <= 9) =>
        {
            crate::codecs::OutputFormat::Png {
                compression_level: spec.output.compression_level,
            }
        }
        "jpeg" | "jpg" if spec.output.compression_level.is_none() => {
            let q = quality.unwrap_or(92.0);
            if !(1.0..=100.0).contains(&q) || q.fract() != 0.0 {
                return Err(invalid("JPEG quality must be an integer from 1 to 100"));
            }
            let color = match spec.output.background.as_deref() {
                Some(s) => color(s)?,
                None => Argb(0xffffffff),
            };
            if color.0 >> 24 != 255 {
                return Err(invalid("JPEG background must be opaque"));
            }
            crate::codecs::OutputFormat::Jpeg {
                quality: q as u8,
                background: [(color.0 >> 16) as u8, (color.0 >> 8) as u8, color.0 as u8],
            }
        }
        "webp" if spec.output.background.is_none() && spec.output.compression_level.is_none() => {
            let q = quality.unwrap_or(85.0);
            if !(0.0..=100.0).contains(&q) {
                return Err(invalid("WebP quality must be from 0 to 100"));
            }
            crate::codecs::OutputFormat::WebP {
                quality: q as f32,
                lossless: q >= 100.0,
            }
        }
        _ => return Err(invalid("unsupported output format or options")),
    };
    if spec.draw_commands.len() > 100_000 {
        return Err(invalid("too many draw commands"));
    }
    let commands: Vec<Command> = spec
        .draw_commands
        .into_iter()
        .enumerate()
        .map(|(index, command)| {
            if index.is_multiple_of(256) {
                cancel.check()?;
            }
            match command {
                DrawCommand::RectFill {
                    left,
                    top,
                    right,
                    bottom,
                    color: text,
                } => Ok(Command::Fill {
                    bounds: Bounds {
                        left,
                        top,
                        right,
                        bottom,
                    },
                    color: color(&text)?,
                }),
                DrawCommand::Text {
                    text,
                    left,
                    top,
                    right,
                    bottom,
                    alignment,
                    color: color_text,
                    font_size,
                    font_path,
                } => Ok(Command::Text {
                    text,
                    text_box: Bounds {
                        left,
                        top,
                        right,
                        bottom,
                    },
                    alignment: match alignment {
                        crate::render::draw_request::TextAlignment::Start => {
                            crate::render::text::Alignment::Start
                        }
                        crate::render::draw_request::TextAlignment::Center => {
                            crate::render::text::Alignment::Center
                        }
                        crate::render::draw_request::TextAlignment::End => {
                            crate::render::text::Alignment::End
                        }
                    },
                    color: color(&color_text)?,
                    font_size,
                    font_path: path(&font_path)?,
                }),
                DrawCommand::Image {
                    left,
                    top,
                    right,
                    bottom,
                    file_path,
                } => Ok(Command::Image {
                    bounds: Bounds {
                        left,
                        top,
                        right,
                        bottom,
                    },
                    path: path(&file_path)?,
                }),
                DrawCommand::RectStroke {
                    left,
                    top,
                    right,
                    bottom,
                    color: text,
                    stroke_top,
                    stroke_bottom,
                    stroke_left,
                    stroke_right,
                } => Ok(Command::Stroke {
                    bounds: Bounds {
                        left,
                        top,
                        right,
                        bottom,
                    },
                    color: color(&text)?,
                    top: stroke_top,
                    bottom: stroke_bottom,
                    left: stroke_left,
                    right: stroke_right,
                }),
            }
        })
        .collect::<io::Result<_>>()?;
    let output = path(&spec.output.file_path)?;
    let work_dir = path(&spec.work_dir)?;
    draw::render_events_with_tracking(
        &commands,
        &output,
        &work_dir,
        format,
        crate::render::resource_limits::MAX_SOURCE_INTERMEDIATE_BYTES,
        crate::render::resource_limits::MAX_ROW_BYTES,
        cancel,
        track_output,
        event,
    )
}
