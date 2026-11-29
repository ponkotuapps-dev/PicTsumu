//! Shared single-shot draw request validation and execution.
use crate::render::draw_request::{invalid, path, DrawRequest};
use crate::{
    render::draw::{self, Command},
    CancelToken,
};
use std::{io, path::Path};

/// Events are delivered synchronously on the rendering thread.
pub enum RenderEvent<'a> {
    Progress { row: u32, total: u32 },
    Warning(&'a str),
    Log(&'a str),
    Error(&'a str),
}

/// 要求ファイルを制限付きで読み込み、描画と診断イベントの配信を行う。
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

/// 版・形式・命令件数を検証し、型付き命令を生成して共通描画器へ渡す。
fn render_spec(
    spec: DrawRequest,
    cancel: &CancelToken,
    track_output: bool,
    event: &mut impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    if spec.version != 1 {
        return Err(invalid("unsupported draw request version"));
    }
    let format = spec.output.output_format()?;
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
            command.into_command()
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
