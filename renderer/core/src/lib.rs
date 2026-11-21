pub mod codecs;
mod font;
pub mod image;
pub mod render;
pub mod work;
pub use crate::work::cancel::CancelToken;

#[cfg(test)]
mod webp_link_tests {
    extern "C" {
        fn WebPGetDecoderVersion() -> i32;
        fn WebPGetEncoderVersion() -> i32;
    }

    #[test]
    fn webp_encoder_and_decoder_are_linked() {
        assert!(unsafe { WebPGetDecoderVersion() } > 0);
        assert!(unsafe { WebPGetEncoderVersion() } > 0);
    }
}
