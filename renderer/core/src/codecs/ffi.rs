//! 各コーデックの C ABI 宣言。
pub(super) mod png {
    //! PNGの行デコード・エンコード用C ABI。
    use crate::work::platform::NativeChar;
    extern "C" {
        /// 出力ハンドルを借用してネイティブエンコーダーを開始し、失敗時はNULLを返す。
        pub(in crate::codecs) fn pictsumu_png_encoder_start(
            output_fd: isize,
            width: u32,
            height: u32,
        ) -> *mut std::ffi::c_void;
        /// sRGB宣言付きのネイティブPNGエンコーダーを開始する。
        pub(in crate::codecs) fn pictsumu_png_encoder_start_srgb(
            output_fd: isize,
            width: u32,
            height: u32,
        ) -> *mut std::ffi::c_void;
        /// sRGB宣言と指定圧縮レベルでネイティブPNGエンコーダーを開始する。
        pub(in crate::codecs) fn pictsumu_png_encoder_start_compressed(
            output_fd: isize,
            width: u32,
            height: u32,
            compression: i32,
        ) -> *mut std::ffi::c_void;
        /// エンコードを確定してネイティブエンコーダーハンドルを消費する。
        pub(in crate::codecs) fn pictsumu_png_encoder_finish(writer: *mut std::ffi::c_void) -> i32;
        /// 未完成のエンコーダーを破棄してハンドルを解放する。
        pub(in crate::codecs) fn pictsumu_png_encoder_abort(writer: *mut std::ffi::c_void);
        /// 借用したRGBA行をネイティブエンコーダーへ渡し、状態コードを返す。
        pub(in crate::codecs) fn pictsumu_png_encoder_write_row(
            writer: *mut std::ffi::c_void,
            row: *const u8,
            length: usize,
        ) -> i32;
        /// ネイティブPNGデコーダーで入力を読み、RGBA行を同期コールバックへ渡す。
        pub(in crate::codecs) fn pictsumu_png_to_rows(
            input: isize,
            width: u32,
            height: u32,
            work_dir: *const NativeChar,
            temporary_budget: u64,
            cancel: Option<extern "C" fn(*mut std::ffi::c_void) -> i32>,
            context: *mut std::ffi::c_void,
            sink: extern "C" fn(*mut std::ffi::c_void, *const u8, usize) -> i32,
            sink_context: *mut std::ffi::c_void,
        ) -> i32;
    }
}
pub(super) mod jpeg {
    //! JPEGの行デコード・エンコード用C ABI。
    use crate::work::platform::NativeChar;
    use std::ffi::c_void;
    extern "C" {
        /// ネイティブJPEGデコーダーで入力を読み、RGBA行を同期コールバックへ渡す。
        pub(in crate::codecs) fn pictsumu_jpeg_to_rows(
            input: isize,
            budget: u64,
            row_budget: u64,
            width: u32,
            height: u32,
            work_dir: *const NativeChar,
            cancel: Option<extern "C" fn(*mut std::ffi::c_void) -> i32>,
            context: *mut std::ffi::c_void,
            sink: extern "C" fn(*mut std::ffi::c_void, *const u8, usize) -> i32,
            sink_context: *mut std::ffi::c_void,
        ) -> i32;
        /// 出力ハンドルを借用してネイティブエンコーダーを開始し、失敗時はNULLを返す。
        pub(in crate::codecs) fn pictsumu_jpeg_encoder_start(
            fd: isize,
            width: u32,
            height: u32,
            quality: i32,
            background: u32,
        ) -> *mut c_void;
        /// 借用したRGBA行をネイティブエンコーダーへ渡し、状態コードを返す。
        pub(in crate::codecs) fn pictsumu_jpeg_encoder_row(
            writer: *mut c_void,
            row: *const u8,
            len: usize,
        ) -> i32;
        /// エンコードを確定してネイティブエンコーダーハンドルを消費する。
        pub(in crate::codecs) fn pictsumu_jpeg_encoder_finish(writer: *mut c_void) -> i32;
        /// 未完成のエンコーダーを破棄してハンドルを解放する。
        pub(in crate::codecs) fn pictsumu_jpeg_encoder_abort(writer: *mut c_void);
    }
}
pub(super) mod webp {
    //! WebPの行デコード・エンコード用C ABI。
    use std::ffi::c_void;
    extern "C" {
        /// ネイティブWEBPデコーダーで入力を読み、RGBA行を同期コールバックへ渡す。
        pub(in crate::codecs) fn pictsumu_webp_to_rows(
            input: isize,
            width: u32,
            height: u32,
            cancel: Option<extern "C" fn(*mut std::ffi::c_void) -> i32>,
            context: *mut std::ffi::c_void,
            sink: extern "C" fn(*mut std::ffi::c_void, *const u8, usize) -> i32,
            sink_context: *mut std::ffi::c_void,
        ) -> i32;
        /// 出力ハンドルを借用してネイティブエンコーダーを開始し、失敗時はNULLを返す。
        pub(in crate::codecs) fn pictsumu_webp_encoder_start(
            fd: isize,
            width: u32,
            height: u32,
            quality: f32,
            lossless: i32,
            cancel: extern "C" fn(*mut c_void) -> i32,
            context: *mut c_void,
        ) -> *mut c_void;
        /// 借用したRGBA行をネイティブエンコーダーへ渡し、状態コードを返す。
        pub(in crate::codecs) fn pictsumu_webp_encoder_row(
            writer: *mut c_void,
            row: *const u8,
            len: usize,
        ) -> i32;
        /// エンコードを確定してネイティブエンコーダーハンドルを消費する。
        pub(in crate::codecs) fn pictsumu_webp_encoder_finish(writer: *mut c_void) -> i32;
        /// 未完成のエンコーダーを破棄してハンドルを解放する。
        pub(in crate::codecs) fn pictsumu_webp_encoder_abort(writer: *mut c_void);
    }
}
