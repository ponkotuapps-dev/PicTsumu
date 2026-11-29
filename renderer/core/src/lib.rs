//! CLI と Android JNI で共有する画像描画・コーデック・作業領域管理。

pub mod codecs;
mod font;
pub mod image;
pub mod render;
pub mod work;
pub use crate::work::cancel::CancelToken;

#[cfg(test)]
mod webp_link_tests {
    //! libwebp のデコード・エンコード両シンボルのリンクを検証する。
    extern "C" {
        /// リンクされた libwebp デコーダーのバージョンを取得する。
        fn WebPGetDecoderVersion() -> i32;
        /// リンクされた libwebp エンコーダーのバージョンを取得する。
        fn WebPGetEncoderVersion() -> i32;
    }

    /// Test case: WebP encoder and decoder are linked.
    #[test]
    fn webp_encoder_and_decoder_are_linked() {
        assert!(unsafe { WebPGetDecoderVersion() } > 0);
        assert!(unsafe { WebPGetEncoderVersion() } > 0);
    }
}
