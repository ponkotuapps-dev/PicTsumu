//! 画像座標における整数ピクセルの矩形領域。

use super::GeometryError;
use crate::image::Size;

/// 対象画像の座標系で表す半開区間の矩形。
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Rect {
    /// 左端の X 座標。この座標を含む。
    pub left: i64,
    /// 上端の Y 座標。この座標を含む。
    pub top: i64,
    /// 右端の X 座標。この座標は含まない。
    pub right: i64,
    /// 下端の Y 座標。この座標は含まない。
    pub bottom: i64,
}

impl Rect {
    /// 空でない半開矩形を作成する。
    pub fn new(left: i64, top: i64, right: i64, bottom: i64) -> Result<Self, GeometryError> {
        if left >= right || top >= bottom {
            return Err(GeometryError::EmptyRectangle);
        }
        Ok(Self {
            left,
            top,
            right,
            bottom,
        })
    }

    /// 符号なし座標を、範囲を検査して矩形に変換する。
    pub fn from_u64(left: u64, top: u64, right: u64, bottom: u64) -> Result<Self, GeometryError> {
        Self::new(
            i64::try_from(left).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(top).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(right).map_err(|_| GeometryError::Overflow)?,
            i64::try_from(bottom).map_err(|_| GeometryError::Overflow)?,
        )
    }

    /// 空でなく、画像の境界内に収まることを確認する。
    pub(crate) fn validate(self, size: Size) -> Result<(), GeometryError> {
        if self.left >= self.right || self.top >= self.bottom {
            return Err(GeometryError::EmptyRectangle);
        }
        if self.left < 0
            || self.top < 0
            || self.right as u64 > size.width()
            || self.bottom as u64 > size.height()
        {
            return Err(GeometryError::OutOfBounds);
        }
        Ok(())
    }

    /// 横方向のピクセル数。端が逆転している場合は 0。
    pub fn width(self) -> u64 {
        (i128::from(self.right) - i128::from(self.left)).max(0) as u64
    }
    /// 縦方向のピクセル数。端が逆転している場合は 0。
    pub fn height(self) -> u64 {
        (i128::from(self.bottom) - i128::from(self.top)).max(0) as u64
    }
}

#[cfg(test)]
mod tests {
    //! 半開矩形の寸法計算と符号・座標境界の検証を確認する。
    use super::Rect;

    /// Test case: Unsigned constructor checks all coordinates.
    #[test]
    fn unsigned_constructor_checks_all_coordinates() {
        use super::GeometryError;
        let max = i64::MAX as u64;
        assert_eq!(Rect::from_u64(0, 0, max, max).unwrap().right, i64::MAX);
        for (l, t, r, b) in [
            (max + 1, 0, max, 1),
            (0, max + 1, 1, max),
            (0, 0, max + 1, 1),
            (0, 0, 1, max + 1),
        ] {
            assert_eq!(Rect::from_u64(l, t, r, b), Err(GeometryError::Overflow));
        }
        assert_eq!(
            Rect::from_u64(0, 0, 0, 1),
            Err(GeometryError::EmptyRectangle)
        );
        let negative = Rect::new(-5, -2, 3, 4).unwrap();
        assert_eq!((negative.width(), negative.height()), (8, 6));
    }

    /// Test case: Dimensions use exclusive edges and handle invalid order.
    #[test]
    fn dimensions_use_exclusive_edges_and_handle_invalid_order() {
        let rect = Rect {
            left: 2,
            top: 3,
            right: 7,
            bottom: 11,
        };
        assert_eq!((rect.width(), rect.height()), (5, 8));
        let reversed = Rect {
            left: i64::MAX,
            top: 5,
            right: 0,
            bottom: 4,
        };
        assert_eq!((reversed.width(), reversed.height()), (0, 0));
        let extreme = Rect {
            left: i64::MIN,
            top: i64::MIN,
            right: i64::MAX,
            bottom: i64::MAX,
        };
        assert_eq!((extreme.width(), extreme.height()), (u64::MAX, u64::MAX));
    }
}
