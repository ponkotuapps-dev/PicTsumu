//! Bounded ICC multi-process curve-set decoding and evaluation.
use super::icc_mpe::{f32be, u16be, u32be};
use crate::CancelToken;
use std::io;

pub(super) struct CurveSet<'a>(Vec<Curve<'a>>);
struct Curve<'a>(Vec<Segment<'a>>);
struct Segment<'a> {
    end: f32,
    kind: Kind<'a>,
}
/// ICC 区分曲線を構成する数式または標本補間。
enum Kind<'a> {
    Formula(u16, [f32; 5]),
    Sampled {
        start: f32,
        end: f32,
        first: f32,
        values: &'a [u8],
    },
}

impl<'a> CurveSet<'a> {
    /// ICC の曲線集合または区分曲線の構造と要素範囲を検証して構築する。
    pub(super) fn parse(data: &'a [u8], cancel: Option<&CancelToken>) -> io::Result<Option<Self>> {
        let Some(channels) = u16be(data, 8).map(usize::from) else {
            return Ok(None);
        };
        if data.get(..8) != Some(b"cvst\0\0\0\0")
            || !(1..=16).contains(&channels)
            || u16be(data, 10).map(usize::from) != Some(channels)
            || data.len() < 12 + 8 * channels
        {
            return Ok(None);
        }
        let table_end = 12 + 8 * channels;
        let mut curves = Vec::new();
        if curves.try_reserve_exact(channels).is_err() {
            return Ok(None);
        }
        for i in 0..channels {
            super::inspect::check_cancel(cancel)?;
            let start = u32be(data, 12 + 8 * i).unwrap() as usize;
            let len = u32be(data, 16 + 8 * i).unwrap() as usize;
            let Some(end) = start.checked_add(len) else {
                return Ok(None);
            };
            if start < table_end || end > data.len() {
                return Ok(None);
            }
            let Some(curve) = Curve::parse(&data[start..end], cancel)? else {
                return Ok(None);
            };
            curves.push(curve);
        }
        Ok(Some(Self(curves)))
    }
    /// 各チャンネルに対応する曲線を適用し、無効な評価なら None を返す。
    pub(super) fn apply(&self, values: &mut [f32; 16]) -> Option<()> {
        for (curve, value) in self.0.iter().zip(values.iter_mut()) {
            *value = curve.sample(*value)?;
        }
        Some(())
    }
    /// 入力値に対応する曲線または区間を評価し、無効な結果なら None を返す。
    #[cfg(test)]
    fn sample(&self, input: [f32; 3]) -> Option<[f32; 3]> {
        let mut values = [0.0; 16];
        values[..3].copy_from_slice(&input);
        self.apply(&mut values)?;
        values[..3].try_into().ok()
    }
}
impl<'a> Curve<'a> {
    /// ICC の曲線集合または区分曲線の構造と要素範囲を検証して構築する。
    fn parse(data: &'a [u8], cancel: Option<&CancelToken>) -> io::Result<Option<Self>> {
        let parsed = (|| {
            if data.get(..8)? != b"curf\0\0\0\0" || u16be(data, 10)? != 0 {
                return None;
            }
            let count = u16be(data, 8)? as usize;
            if !(1..=256).contains(&count) {
                return None;
            }
            let mut end = 12usize.checked_add((count - 1).checked_mul(4)?)?;
            if end > data.len() {
                return None;
            }
            let mut segments: Vec<Segment<'a>> = Vec::new();
            segments.try_reserve_exact(count).ok()?;
            for i in 0..count {
                super::inspect::check_cancel(cancel).ok()?;
                let start = if i == 0 {
                    f32::NEG_INFINITY
                } else {
                    f32be(data, 12 + 4 * (i - 1))?
                };
                let stop = if i == count - 1 {
                    f32::INFINITY
                } else {
                    f32be(data, 12 + 4 * i)?
                };
                if start > stop {
                    return None;
                }
                let sig = data.get(end..end.checked_add(8)?)?;
                end += 8;
                let kind = if sig == b"parf\0\0\0\0" {
                    let ty = u16be(data, end)?;
                    if u16be(data, end + 2)? != 0 || ty > 2 {
                        return None;
                    }
                    end += 4;
                    let mut params = [0.0; 5];
                    for p in params.iter_mut().take(if ty == 0 { 4 } else { 5 }) {
                        *p = f32be(data, end)?;
                        end += 4;
                    }
                    Kind::Formula(ty, params)
                } else if sig == b"samf\0\0\0\0" && i > 0 && i + 1 < count {
                    let n = u32be(data, end)? as usize;
                    end += 4;
                    if n == 0 {
                        return None;
                    }
                    let bytes = n.checked_mul(4)?;
                    let values = data.get(end..end.checked_add(bytes)?)?;
                    for (j, chunk) in values.as_chunks::<4>().0.iter().enumerate() {
                        if j % 256 == 0 {
                            super::inspect::check_cancel(cancel).ok()?;
                        }
                        if !f32::from_bits(u32::from_be_bytes(*chunk)).is_finite() {
                            return None;
                        }
                    }
                    end += bytes;
                    // Equal breakpoints make intervening segments empty. ICC
                    // selects the first segment containing the boundary.
                    let first = segments
                        .iter()
                        .find(|segment| start <= segment.end)?
                        .sample(start)?;
                    Kind::Sampled {
                        start,
                        end: stop,
                        first,
                        values,
                    }
                } else {
                    return None;
                };
                segments.push(Segment { end: stop, kind });
            }
            Some(Self(segments))
        })();
        super::inspect::check_cancel(cancel)?;
        Ok(parsed)
    }
    /// 入力値に対応する曲線または区間を評価し、無効な結果なら None を返す。
    fn sample(&self, value: f32) -> Option<f32> {
        self.0.iter().find(|s| value <= s.end)?.sample(value)
    }
}
impl Segment<'_> {
    /// 区間内の入力値を評価する。
    fn sample(&self, x: f32) -> Option<f32> {
        self.kind.sample(x)
    }
}

impl Kind<'_> {
    /// 数式または標本補間を評価し、有限の出力値だけを返す。
    fn sample(&self, x: f32) -> Option<f32> {
        let y = match self {
            Kind::Formula(ty, p) => match ty {
                0 => {
                    let v = p[1] * x + p[2];
                    if p[0] == 1.0 {
                        v + p[3]
                    } else if v < 0.0 {
                        p[3]
                    } else {
                        v.powf(p[0]) + p[3]
                    }
                }
                1 => {
                    let v = p[2] * x.powf(p[0]) + p[3];
                    if v <= 0.0 {
                        p[4]
                    } else {
                        p[1] * v.log10() + p[4]
                    }
                }
                2 => p[0] * p[1].powf(p[2] * x + p[3]) + p[4],
                _ => return None,
            },
            Kind::Sampled {
                start,
                end,
                first,
                values,
            } => {
                let n = values.len() / 4;
                let pos = ((x - start) / (end - start) * n as f32).clamp(0.0, n as f32);
                let idx = (pos as usize).min(n - 1);
                let a = if idx == 0 {
                    *first
                } else {
                    f32be(values, (idx - 1) * 4)?
                };
                let b = f32be(values, idx * 4)?;
                a + (b - a) * (pos - idx as f32)
            }
        };
        y.is_finite().then_some(y)
    }
}

#[cfg(test)]
mod tests {
    //! 数式・標本曲線の評価、等しい区間境界と無効値を検証する。
    use super::*;
    /// テスト用バイト列に16ビット big-endian 整数を追加する。
    fn u16write(b: &mut Vec<u8>, n: u16) {
        b.extend(n.to_be_bytes());
    }
    /// テスト用バイト列に32ビット big-endian 整数を追加する。
    fn u32write(b: &mut Vec<u8>, n: u32) {
        b.extend(n.to_be_bytes());
    }
    /// テスト用バイト列に32ビット浮動小数点値を big-endian で追加する。
    fn float(b: &mut Vec<u8>, n: f32) {
        u32write(b, n.to_bits());
    }
    /// テスト用の数式曲線セグメントを組み立てる。
    fn formula(b: &mut Vec<u8>, ty: u16, p: &[f32]) {
        b.extend(b"parf\0\0\0\0");
        u16write(b, ty);
        u16write(b, 0);
        for &v in p {
            float(b, v);
        }
    }
    /// テスト用の曲線集合タグを組み立てる。
    fn curve_set(curve: &[u8]) -> Vec<u8> {
        let mut b = b"cvst\0\0\0\0".to_vec();
        u16write(&mut b, 3);
        u16write(&mut b, 3);
        for _ in 0..3 {
            u32write(&mut b, 36);
            u32write(&mut b, curve.len() as u32);
        }
        b.extend(curve);
        b
    }
    /// 指定セグメント数のテスト用曲線ヘッダーを生成する。
    fn curve_header(n: u16) -> Vec<u8> {
        let mut b = b"curf\0\0\0\0".to_vec();
        u16write(&mut b, n);
        u16write(&mut b, 0);
        b
    }
    /// Test case: Formula types and invalid values.
    #[test]
    fn formula_types_and_invalid_values() {
        for (ty, params, x, expected) in [
            (0, vec![1., 2., 0.5, 0.25], 0.25, 1.25),
            (1, vec![1., 2., 1., 1., 0.5], 9., 2.5),
            (2, vec![2., 2., 1., 0., 0.5], 2., 8.5),
        ] {
            let mut c = curve_header(1);
            formula(&mut c, ty, &params);
            let b = curve_set(&c);
            let curves = CurveSet::parse(&b, None).unwrap().unwrap();
            assert!((curves.sample([x; 3]).unwrap()[0] - expected).abs() < 0.00001);
        }
        let mut c = curve_header(1);
        formula(&mut c, 0, &[1., f32::NAN, 0., 0.]);
        assert!(CurveSet::parse(&curve_set(&c), None).unwrap().is_none());
    }
    /// Test case: Equal sampled breakpoints use first segment at boundary.
    #[test]
    fn equal_sampled_breakpoints_use_first_segment_at_boundary() {
        let mut c = curve_header(4);
        for value in [0.25, 0.25, 0.75] {
            float(&mut c, value);
        }
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        c.extend(b"samf\0\0\0\0");
        u32write(&mut c, 1);
        float(&mut c, 10.);
        c.extend(b"samf\0\0\0\0");
        u32write(&mut c, 2);
        float(&mut c, 0.5);
        float(&mut c, 0.75);
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        let b = curve_set(&c);
        let curve = CurveSet::parse(&b, None).unwrap().unwrap();
        for x in [0., 0.25, 0.375, 0.5, 0.625, 0.75, 1.] {
            assert!((curve.sample([x; 3]).unwrap()[0] - x).abs() < 0.00001);
        }
    }

    /// Test case: Equal breakpoints are allowed for formula segments.
    #[test]
    fn equal_breakpoints_are_allowed_for_formula_segments() {
        let mut c = curve_header(3);
        float(&mut c, 0.5);
        float(&mut c, 0.5);
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        formula(&mut c, 0, &[1., 1., 10., 0.]);
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        let b = curve_set(&c);
        let curve = CurveSet::parse(&b, None).unwrap().unwrap();
        for x in [0., 0.5, 0.5001, 1.] {
            assert_eq!(curve.sample([x; 3]).unwrap(), [x; 3]);
        }
        let mut invalid = b;
        invalid[52..56].copy_from_slice(&0.4f32.to_bits().to_be_bytes());
        assert!(CurveSet::parse(&invalid, None).unwrap().is_none());
    }

    /// Test case: Sampled segments interpolate and use previous endpoint.
    #[test]
    fn sampled_segments_interpolate_and_use_previous_endpoint() {
        let mut c = curve_header(3);
        float(&mut c, 0.25);
        float(&mut c, 0.75);
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        c.extend(b"samf\0\0\0\0");
        u32write(&mut c, 2);
        float(&mut c, 0.5);
        float(&mut c, 0.75);
        formula(&mut c, 0, &[1., 1., 0., 0.]);
        let b = curve_set(&c);
        let curve = CurveSet::parse(&b, None).unwrap().unwrap();
        for x in [0., 0.25, 0.375, 0.5, 0.625, 0.75, 1.] {
            assert!((curve.sample([x; 3]).unwrap()[0] - x).abs() < 0.00001);
        }
        let mut invalid = b.clone();
        invalid[48..52].copy_from_slice(&f32::NAN.to_bits().to_be_bytes());
        assert!(CurveSet::parse(&invalid, None).unwrap().is_none());
        let token = CancelToken::new();
        token.cancel();
        assert_eq!(
            CurveSet::parse(&b, Some(&token)).err().unwrap().kind(),
            io::ErrorKind::Interrupted
        );
        for size in 0..b.len() {
            assert!(CurveSet::parse(&b[..size], None).unwrap().is_none());
        }
    }
}
