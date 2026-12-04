//! サムネイル要求・結果と JSON5 読込み。
use crate::CancelToken;
use serde::{Deserialize, Serialize};
use std::{io, path::Path};

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ThumbnailRequest {
    pub in_file: String,
    pub out_file: String,
    #[serde(default = "thumbnail_max_edge")]
    pub max_width: u32,
    #[serde(default = "thumbnail_max_edge")]
    pub max_height: u32,
    /// 省略時は既定の1,500,000画素を適用する。
    #[serde(default)]
    pub max_pixels: Option<u64>,
}
/// GPUテクスチャ寸法を考慮したサムネイルの絶対上限。
pub(super) const MAX_THUMBNAIL_EDGE: u32 = 4096;

/// 寸法指定のない要求の既定値。
fn thumbnail_max_edge() -> u32 {
    MAX_THUMBNAIL_EDGE
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ThumbnailResult {
    pub source_width: u64,
    pub source_height: u64,
    pub thumbnail_width: u32,
    pub thumbnail_height: u32,
}
/// サムネイル要求を制限付きで読み込み、入力検証と生成を行う。
pub fn generate_request(
    path: &Path,
    cancel: &CancelToken,
    event: impl FnMut(super::execute::RenderEvent<'_>),
) -> io::Result<ThumbnailResult> {
    let request: ThumbnailRequest = super::request::read(path, cancel)?;
    super::thumbnail::generate(&request, cancel, event)
}

/// Generate a thumbnail from a bounded JSON5 request received over a pipe.
pub fn generate_request_bytes(
    bytes: &[u8],
    cancel: &CancelToken,
    event: impl FnMut(super::execute::RenderEvent<'_>),
) -> io::Result<ThumbnailResult> {
    let request: ThumbnailRequest = super::request::parse(bytes, cancel)?;
    super::thumbnail::generate(&request, cancel, event)
}
