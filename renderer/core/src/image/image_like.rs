//! 保存形式や座標変換に依存しない画像読出しの契約。

use std::io;

use super::rect::Rect;

/// 寸法取得と矩形領域の読出しができる画像。
///
/// 画素は R、G、B、A の順に各 1 バイト、アルファは非乗算とする。
pub trait ImageLike {
    /// この画像の座標系における幅と高さをピクセル単位で返す。
    fn dimensions(&self) -> (u64, u64);
    /// 元画像の色空間・HDR宣言についてロード時に得た警告を返す。
    /// メタデータを持たない画素画像は空スライスを返す。再検査は行わない。
    fn color_warnings(&self) -> &[&'static str] {
        &[]
    }

    /// 半開区間の矩形を、行順で隙間なく `output` へ読み出す。
    ///
    /// 範囲は空でなく画像内に収まり、バッファ長は正確に
    /// `range.width() * range.height() * 4` バイトでなければならない。
    /// キャッシュ更新のため可変参照を使い、エラー時は出力が部分的に
    /// 書き換わる場合がある。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()>;
}

impl<T: ImageLike + ?Sized> ImageLike for &mut T {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        (**self).dimensions()
    }
    /// 借用先の画像が保持する色警告を返す。
    fn color_warnings(&self) -> &[&'static str] {
        (**self).color_warnings()
    }
    /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        (**self).get_range(range, output)
    }
}
