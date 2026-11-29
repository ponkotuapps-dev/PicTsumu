//! C ABI entry points for the shared renderer; JNI belongs to the Android application.

#[cfg(unix)]
use pictsumu_renderer_core::work::cancel_registry;

use std::{
    ffi::{c_char, CStr},
    path::Path,
};

/// 共通の描画イベントを同期 C コールバックへ変換する。
/// UTF-16 の文字列はコールバックの呼出し中だけ有効。
#[cfg(unix)]
fn emit_event(
    item: pictsumu_renderer_core::render::execute::RenderEvent<'_>,
    event: Option<extern "C" fn(u32, u32, u32, *const u16, usize, *mut std::ffi::c_void)>,
    context: *mut std::ffi::c_void,
) {
    use pictsumu_renderer_core::render::execute::RenderEvent;
    if let Some(callback) = event {
        match item {
            RenderEvent::Progress { row, total } => {
                callback(0, row, total, std::ptr::null(), 0, context)
            }
            RenderEvent::Warning(text) | RenderEvent::Log(text) | RenderEvent::Error(text) => {
                let kind = match item {
                    RenderEvent::Warning(_) => 1,
                    RenderEvent::Log(_) => 2,
                    _ => 3,
                };
                let utf16: Vec<u16> = text.encode_utf16().collect();
                callback(kind, 0, 0, utf16.as_ptr(), utf16.len(), context);
            }
        }
    }
}

/// Recover abandoned renderer stores in a directory; active and unrecognized stores are preserved.
///
/// # Safety
/// `directory` must point to a valid NUL-terminated path for the duration of this call.
#[cfg(unix)]
#[no_mangle]
pub unsafe extern "C" fn pictsumu_android_recover_work(directory: *const c_char) -> i32 {
    use std::os::unix::ffi::OsStrExt;
    if directory.is_null() {
        return 2;
    }
    std::panic::catch_unwind(|| {
        let path = std::ffi::OsStr::from_bytes(CStr::from_ptr(directory).to_bytes());
        match pictsumu_renderer_core::work::render_recovery::recover_render_stores(Path::new(path))
        {
            Ok(report) if report.errors == 0 => 0,
            _ => 1,
        }
    })
    .unwrap_or(3)
}

/// Create a process-local, single-use cancellation handle; zero means unavailable.
#[cfg(unix)]
#[no_mangle]
pub extern "C" fn pictsumu_android_cancel_create() -> u64 {
    cancel_registry::create()
}
/// Return 0 if cancellation was accepted, 1 for invalid handle, 2 if already finished.
#[cfg(unix)]
#[no_mangle]
pub extern "C" fn pictsumu_android_cancel_request(id: u64) -> i32 {
    cancel_registry::cancel(id)
}
/// Return 0 on release, 1 for invalid handle, 2 while the operation is running.
#[cfg(unix)]
#[no_mangle]
pub extern "C" fn pictsumu_android_cancel_release(id: u64) -> i32 {
    cancel_registry::release(id)
}

/// Run the same bounded request as the desktop CLI using a single-use handle.
/// Event callbacks run synchronously on the calling thread. Text is UTF-16 and
/// borrowed only for the duration of the callback. Kinds: 0 progress, 1 warning,
/// 2 log, 3 error.
///
/// # Safety
/// `request` is a valid NUL-terminated path; callback context remains valid until return.
#[cfg(unix)]
#[no_mangle]
pub unsafe extern "C" fn pictsumu_android_render(
    request: *const c_char,
    handle: u64,
    event: Option<extern "C" fn(u32, u32, u32, *const u16, usize, *mut std::ffi::c_void)>,
    context: *mut std::ffi::c_void,
) -> i32 {
    use std::os::unix::ffi::OsStrExt;
    if request.is_null() {
        return 2;
    }
    std::panic::catch_unwind(|| {
        let Some(running) = cancel_registry::begin(handle) else {
            return 5;
        };
        let path = std::ffi::OsStr::from_bytes(CStr::from_ptr(request).to_bytes());
        match pictsumu_renderer_core::render::execute::render_request(
            Path::new(path),
            &running.token,
            |item| emit_event(item, event, context),
        ) {
            Ok(()) => 0,
            Err(error)
                if error.kind() == std::io::ErrorKind::Interrupted
                    && running.token.is_cancelled() =>
            {
                4
            }
            Err(_) => 1,
        }
    })
    .unwrap_or(3)
}

/// Generate a thumbnail; result is delivered exactly once after successful publication.
///
/// # Safety
/// `request` must be null or point to a valid NUL-terminated path for the duration
/// of this synchronous call. The callback functions and `context` must remain
/// valid whenever invoked; callback text pointers are valid only during the call.
#[cfg(unix)]
#[no_mangle]
pub unsafe extern "C" fn pictsumu_android_thumbnail(
    request: *const c_char,
    handle: u64,
    event: Option<extern "C" fn(u32, u32, u32, *const u16, usize, *mut std::ffi::c_void)>,
    result: Option<extern "C" fn(u64, u64, u32, u32, *mut std::ffi::c_void)>,
    context: *mut std::ffi::c_void,
) -> i32 {
    use std::os::unix::ffi::OsStrExt;
    if request.is_null() || result.is_none() {
        return 2;
    }
    std::panic::catch_unwind(|| {
        let Some(running) = cancel_registry::begin(handle) else {
            return 5;
        };
        let path = std::ffi::OsStr::from_bytes(CStr::from_ptr(request).to_bytes());
        match pictsumu_renderer_core::render::thumbnail::generate_request(
            Path::new(path),
            &running.token,
            |item| emit_event(item, event, context),
        ) {
            Ok(info) => {
                result.unwrap()(
                    info.source_width,
                    info.source_height,
                    info.thumbnail_width,
                    info.thumbnail_height,
                    context,
                );
                0
            }
            Err(error)
                if error.kind() == std::io::ErrorKind::Interrupted
                    && running.token.is_cancelled() =>
            {
                4
            }
            Err(error) => {
                if let Some(callback) = event {
                    let text: Vec<u16> = error.to_string().encode_utf16().collect();
                    callback(3, 0, 0, text.as_ptr(), text.len(), context);
                }
                1
            }
        }
    })
    .unwrap_or(3)
}

/// Measure text using the same JSON5 request and core implementation as the CLI.
/// The result callback is invoked once on success, synchronously.
///
/// # Safety
/// `request` must point to a valid NUL-terminated UTF-8 path. Callbacks and
/// `context` must remain valid throughout the call.
#[cfg(unix)]
#[no_mangle]
pub unsafe extern "C" fn pictsumu_android_text_bounds(
    request: *const c_char,
    handle: u64,
    event: Option<extern "C" fn(u32, u32, u32, *const u16, usize, *mut std::ffi::c_void)>,
    result: Option<
        extern "C" fn(
            i64,
            i64,
            i64,
            i64,
            u64,
            u64,
            *const i32,
            *const i64,
            usize,
            *mut std::ffi::c_void,
        ),
    >,
    context: *mut std::ffi::c_void,
) -> i32 {
    use std::os::unix::ffi::OsStrExt;
    if request.is_null() || result.is_none() {
        return 2;
    }
    std::panic::catch_unwind(|| {
        let Some(running) = cancel_registry::begin(handle) else {
            return 5;
        };
        let path = std::ffi::OsStr::from_bytes(CStr::from_ptr(request).to_bytes());
        match pictsumu_renderer_core::render::text_bounds::measure_request(
            Path::new(path),
            &running.token,
        ) {
            Ok(bounds) => {
                result.unwrap()(
                    bounds.bounds.left,
                    bounds.bounds.top,
                    bounds.bounds.right,
                    bounds.bounds.bottom,
                    bounds.line_height,
                    bounds.last_base_line,
                    bounds.line_starts.as_ptr(),
                    bounds.line_ends.as_ptr(),
                    bounds.line_starts.len(),
                    context,
                );
                0
            }
            Err(error)
                if error.kind() == std::io::ErrorKind::Interrupted
                    && running.token.is_cancelled() =>
            {
                4
            }
            Err(error) => {
                if let Some(callback) = event {
                    let text: Vec<u16> = error.to_string().encode_utf16().collect();
                    callback(3, 0, 0, text.as_ptr(), text.len(), context);
                }
                1
            }
        }
    })
    .unwrap_or(3)
}

#[cfg(all(test, unix))]
mod tests {
    //! Rust C ABI と JNI の境界へ送るイベントの形式を検証する。
    use super::*;
    use pictsumu_renderer_core::render::execute::RenderEvent;

    /// 進捗・警告・ログ・エラーの種別番号とUTF-16文字列を確認する。
    #[test]
    fn event_adapter_preserves_kinds_and_utf16() {
        type Entry = (u32, u32, u32, Vec<u16>);
        /// 同期コールバック中だけ有効な文字列を所有するテスト用バッファにコピーする。
        extern "C" fn record(
            kind: u32,
            row: u32,
            total: u32,
            text: *const u16,
            len: usize,
            context: *mut std::ffi::c_void,
        ) {
            let entries = unsafe { &mut *(context as *mut Vec<Entry>) };
            let text = if len == 0 {
                Vec::new()
            } else {
                unsafe { std::slice::from_raw_parts(text, len) }.to_vec()
            };
            entries.push((kind, row, total, text));
        }
        let mut entries: Vec<Entry> = Vec::new();
        let context = (&mut entries as *mut Vec<Entry>).cast();
        emit_event(
            RenderEvent::Progress { row: 2, total: 10 },
            Some(record),
            context,
        );
        emit_event(RenderEvent::Warning("警告😀"), Some(record), context);
        emit_event(RenderEvent::Log("ログ"), Some(record), context);
        emit_event(RenderEvent::Error("失敗"), Some(record), context);
        emit_event(RenderEvent::Log("ignored"), None, context);
        assert_eq!(
            entries,
            vec![
                (0, 2, 10, vec![]),
                (1, 0, 0, "警告😀".encode_utf16().collect()),
                (2, 0, 0, "ログ".encode_utf16().collect()),
                (3, 0, 0, "失敗".encode_utf16().collect())
            ]
        );
    }
}
