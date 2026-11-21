//! タイル画像の内部ストレージと元画像座標の寸法。

use std::fs::File;

/// 開いているタイル配置ファイルと元画像の寸法を保持する。
///
/// ファイルの削除は所有元の作業ディレクトリが担当する。この型自身の
/// drop はハンドルを閉じるが、独立してファイルを削除しない。
pub(super) struct ImageStore {
    /// 固定長で格納された RGBA タイルと元画像の幅・高さ。
    /// タイル配置された RGBA 画素を読むファイル。
    pub(super) file: File,
    /// 元画像の幅。
    pub(super) width: u64,
    /// 元画像の高さ。
    pub(super) height: u64,
}
