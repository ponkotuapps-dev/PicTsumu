//! 整数アフィン変換による半開矩形の座標変換と逆変換。

use super::{GeometryError, Rect};

/// Map boundaries, not pixel indices. The linear part is a signed permutation;
/// translation uses i128 so every u64 image boundary can be represented exactly.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub(super) struct Affine {
    pub(super) a: i8,
    pub(super) b: i8,
    pub(super) c: i8,
    pub(super) d: i8,
    pub(super) tx: i128,
    pub(super) ty: i128,
}
impl Affine {
    /// 整数アフィン行列で座標点を変換する。
    fn point(self, x: i128, y: i128) -> (i128, i128) {
        (
            i128::from(self.a) * x + i128::from(self.b) * y + self.tx,
            i128::from(self.c) * x + i128::from(self.d) * y + self.ty,
        )
    }
    /// 直交アフィン変換の逆行列を求める。
    pub(super) fn inverse(self) -> Self {
        let a = self.a;
        let b = self.c;
        let c = self.b;
        let d = self.d;
        Self {
            a,
            b,
            c,
            d,
            tx: -(i128::from(a) * self.tx + i128::from(b) * self.ty),
            ty: -(i128::from(c) * self.tx + i128::from(d) * self.ty),
        }
    }
    /// 半開矩形の四隅を変換して外接矩形を返し、座標範囲を検査する。
    pub(super) fn rectangle(self, rect: Rect) -> Result<Rect, GeometryError> {
        let points = [
            (rect.left, rect.top),
            (rect.right, rect.top),
            (rect.left, rect.bottom),
            (rect.right, rect.bottom),
        ]
        .map(|(x, y)| self.point(i128::from(x), i128::from(y)));
        let x0 = points.iter().map(|p| p.0).min().unwrap();
        let x1 = points.iter().map(|p| p.0).max().unwrap();
        let y0 = points.iter().map(|p| p.1).min().unwrap();
        let y1 = points.iter().map(|p| p.1).max().unwrap();
        Rect::new(
            i64::try_from(x0).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(y0).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(x1).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(y1).map_err(|_| GeometryError::Overflow)?,
        )
    }
}
