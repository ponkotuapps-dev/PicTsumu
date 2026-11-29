//! 呼出しスレッドごとにコーデックの診断を保持する。
use std::{
    cell::RefCell,
    ffi::{c_char, CStr},
};

#[derive(Default)]
struct Messages {
    lines: Vec<String>,
    truncated: bool,
}

thread_local! {
    static CAPTURES: RefCell<Vec<Messages>> = const { RefCell::new(Vec::new()) };
}

/// C コーデックから呼ばれる。メッセージは呼出し中だけ有効。
#[no_mangle]
extern "C" fn pictsumu_codec_diagnostic(message: *const c_char) {
    if message.is_null() {
        return;
    }
    // FFI 境界を panic が越えないようにする。
    let _ = std::panic::catch_unwind(|| {
        CAPTURES.with(|captures| {
            if let Ok(mut captures) = captures.try_borrow_mut() {
                if let Some(messages) = captures.last_mut() {
                    if messages.lines.len() < 64 {
                        let message = unsafe { CStr::from_ptr(message) }.to_string_lossy();
                        let mut chars = message.chars();
                        let line = chars.by_ref().take(1024).collect();
                        messages.truncated |= chars.next().is_some();
                        messages.lines.push(line);
                    } else {
                        messages.truncated = true;
                    }
                }
            }
        });
    });
}

struct Capture;
impl Drop for Capture {
    /// 入れ子の診断捕捉を終了して直前の捕捉領域に戻す。
    fn drop(&mut self) {
        CAPTURES.with(|captures| {
            captures.borrow_mut().pop();
        });
    }
}

/// 診断は最大64件を保持し、処理完了時にログとして通知する。
pub(crate) fn capture<T, E: FnMut(crate::render::execute::RenderEvent<'_>)>(
    event: &mut E,
    operation: impl FnOnce(&mut E) -> T,
) -> T {
    CAPTURES.with(|captures| captures.borrow_mut().push(Messages::default()));
    let _guard = Capture;
    let result = operation(event);
    let messages =
        CAPTURES.with(|captures| std::mem::take(captures.borrow_mut().last_mut().unwrap()));
    for message in messages.lines {
        event(crate::render::execute::RenderEvent::Log(&message));
    }
    if messages.truncated {
        event(crate::render::execute::RenderEvent::Log(
            "Codec diagnostics truncated",
        ));
    }
    result
}

#[cfg(all(test, any(unix, windows)))]
mod tests {
    //! コーデック診断の捕捉・容量制限・スレッド分離を検証する。
    use super::*;
    use crate::codecs::{
        ffi::{jpeg::pictsumu_jpeg_to_rows, png::pictsumu_png_to_rows},
        raw_handle,
    };
    use crate::render::execute::RenderEvent;
    use std::{fs::File, io::Write, ptr};

    /// テスト用のデコード行を破棄するコールバック。
    extern "C" fn discard(_: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
        0
    }

    /// Test case: Native decoders report errors to current capture.
    #[test]
    fn native_decoders_report_errors_to_current_capture() {
        let dir =
            std::env::temp_dir().join(format!("pictsumu-codec-diagnostics-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("invalid-input");
        let mut file = File::create(&path).unwrap();
        file.write_all(b"not an image").unwrap();
        drop(file);
        let file = File::open(&path).unwrap();
        let mut messages = Vec::new();
        let mut event = |event: RenderEvent<'_>| {
            if let RenderEvent::Log(message) = event {
                messages.push(message.to_owned())
            }
        };
        capture(&mut event, |_| {
            let code = unsafe {
                pictsumu_png_to_rows(
                    raw_handle(&file),
                    1,
                    1,
                    ptr::null(),
                    1024,
                    None,
                    ptr::null_mut(),
                    discard,
                    ptr::null_mut(),
                )
            };
            assert_ne!(code, 0);
        });
        capture(&mut event, |_| {
            let code = unsafe {
                pictsumu_jpeg_to_rows(
                    raw_handle(&file),
                    1024,
                    1024,
                    1,
                    1,
                    ptr::null(),
                    None,
                    ptr::null_mut(),
                    discard,
                    ptr::null_mut(),
                )
            };
            assert_ne!(code, 0);
        });
        assert_eq!(messages.len(), 2, "{messages:?}");
        assert!(messages[0].contains("PNG"), "{messages:?}");
        assert!(messages[1].contains("JPEG"), "{messages:?}");
        drop(file);
        std::fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: Excessive diagnostics report truncation.
    #[test]
    fn excessive_diagnostics_report_truncation() {
        let mut messages = Vec::new();
        capture(
            &mut |event| {
                if let RenderEvent::Log(s) = event {
                    messages.push(s.to_owned())
                }
            },
            |_| {
                let long = std::ffi::CString::new("x".repeat(1025)).unwrap();
                for _ in 0..65 {
                    pictsumu_codec_diagnostic(long.as_ptr());
                }
            },
        );
        assert_eq!(messages.len(), 65);
        assert_eq!(messages[0].len(), 1024);
        assert_eq!(messages.last().unwrap(), "Codec diagnostics truncated");
    }

    /// Test case: Captures are thread local and nested.
    #[test]
    fn captures_are_thread_local_and_nested() {
        /// テスト用の診断文字列を C ABI の入口に送る。
        fn emit(text: &str) {
            let message = std::ffi::CString::new(text).unwrap();
            pictsumu_codec_diagnostic(message.as_ptr());
        }
        let thread = std::thread::spawn(|| {
            let mut messages = Vec::new();
            capture(
                &mut |event| {
                    if let RenderEvent::Log(s) = event {
                        messages.push(s.to_owned())
                    }
                },
                |_| emit("other"),
            );
            messages
        });
        let mut outer = Vec::new();
        let mut inner = Vec::new();
        capture(
            &mut |event| {
                if let RenderEvent::Log(s) = event {
                    outer.push(s.to_owned())
                }
            },
            |_| {
                emit("first");
                capture(
                    &mut |event| {
                        if let RenderEvent::Log(s) = event {
                            inner.push(s.to_owned())
                        }
                    },
                    |_| emit("inner"),
                );
                emit("last");
            },
        );
        assert_eq!(outer, ["first", "last"]);
        assert_eq!(inner, ["inner"]);
        assert_eq!(thread.join().unwrap(), ["other"]);
    }
}
