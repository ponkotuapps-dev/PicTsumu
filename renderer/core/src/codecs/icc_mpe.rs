//! Bounded recognition of simple ICC D2B multi-process-element transforms.

use crate::CancelToken;
use std::io;

/// 指定オフセットからビッグエンディアンの16ビット整数を境界検査付きで取得する。
pub(super) fn u16be(data: &[u8], offset: usize) -> Option<u16> {
    Some(u16::from_be_bytes(
        data.get(offset..offset.checked_add(2)?)?.try_into().ok()?,
    ))
}

/// 指定オフセットからビッグエンディアンの32ビット整数を境界検査付きで取得する。
pub(super) fn u32be(data: &[u8], offset: usize) -> Option<u32> {
    Some(u32::from_be_bytes(
        data.get(offset..offset.checked_add(4)?)?.try_into().ok()?,
    ))
}

/// 指定オフセットから有限値のビッグエンディアン浮動小数点数を取得する。
pub(super) fn f32be(data: &[u8], offset: usize) -> Option<f32> {
    let value = f32::from_bits(u32be(data, offset)?);
    value.is_finite().then_some(value)
}

/// A bounded floating-point MPE CLUT.
struct Clut<'a> {
    dimensions: [usize; 16],
    inputs: usize,
    outputs: usize,
    values: &'a [u8],
}

/// D2B パイプライン内の個別の色変換要素。
enum Element<'a> {
    Clut(Clut<'a>),
    Matrix {
        inputs: usize,
        outputs: usize,
        values: Vec<f32>,
    },
    Curve(super::icc_mpe_curve::CurveSet<'a>),
}

impl<'a> Element<'a> {
    /// 宣言済みの入出力チャンネル数に従い、対応する処理要素を解析する。
    fn parse(
        element: &'a [u8],
        inputs: usize,
        outputs: usize,
        cancel: Option<&CancelToken>,
    ) -> io::Result<Option<Self>> {
        if element.get(..8) == Some(b"clut\0\0\0\0") {
            let Some(clut) = Clut::parse_element(element, cancel)? else {
                return Ok(None);
            };
            Ok(Some(Self::Clut(clut)))
        } else if element.get(..8) == Some(b"cvst\0\0\0\0") {
            let Some(curves) = super::icc_mpe_curve::CurveSet::parse(element, cancel)? else {
                return Ok(None);
            };
            Ok(Some(Self::Curve(curves)))
        } else if element.get(..8) == Some(b"matf\0\0\0\0") {
            let count = outputs * (inputs + 1);
            if element.len() != 12 + count * 4 {
                return Ok(None);
            }
            let mut values = Vec::new();
            if values.try_reserve_exact(count).is_err() {
                return Ok(None);
            }
            for i in 0..count {
                let Some(number) = f32be(element, 12 + 4 * i) else {
                    return Ok(None);
                };
                values.push(number);
            }
            Ok(Some(Self::Matrix {
                inputs,
                outputs,
                values,
            }))
        } else {
            Ok(None)
        }
    }

    /// 形式固有の変換を1段適用し、最大16チャンネルの値を更新する。
    fn apply(&self, value: &mut [f32; 16], cancel: Option<&CancelToken>) -> Option<()> {
        match self {
            Self::Clut(clut) => {
                *value = clut.sample_channels(value, cancel)?;
            }
            Self::Curve(curves) => curves.apply(value)?,
            Self::Matrix {
                inputs,
                outputs,
                values,
            } => {
                let mut out = [0.0; 16];
                for row in 0..*outputs {
                    out[row] = values[inputs * outputs + row];
                    for col in 0..*inputs {
                        out[row] += values[row * inputs + col] * value[col];
                    }
                }
                *value = out;
            }
        }
        Some(())
    }
}

struct Pipeline<'a> {
    elements: Vec<Element<'a>>,
}

impl<'a> Pipeline<'a> {
    /// D2B の処理要素表と各要素の接続・チャンネル数・総量を検証する。
    fn parse(data: &'a [u8], cancel: Option<&CancelToken>) -> io::Result<Option<Self>> {
        super::inspect::check_cancel(cancel)?;
        let header = (|| {
            if data.get(..8)? != b"mpet\0\0\0\0" || u16be(data, 8)? != 3 || u16be(data, 10)? != 3 {
                return None;
            }
            let count = usize::try_from(u32be(data, 12)?).ok()?;
            if !(1..=50).contains(&count) {
                return None;
            }
            let end = 16usize.checked_add(count.checked_mul(8)?)?;
            if end > data.len() {
                return None;
            }
            Some((count, end))
        })();
        let Some((count, table_end)) = header else {
            return Ok(None);
        };
        let mut elements = Vec::new();
        if elements.try_reserve_exact(count).is_err() {
            return Ok(None);
        }
        let mut total = 0usize;
        let mut channels = 3usize;
        for index in 0..count {
            super::inspect::check_cancel(cancel)?;
            let entry = 16 + index * 8;
            let start = u32be(data, entry).unwrap() as usize;
            let size = u32be(data, entry + 4).unwrap() as usize;
            let Some(end) = start.checked_add(size) else {
                return Ok(None);
            };
            total = match total.checked_add(size) {
                Some(n) if n <= 4 * 1024 * 1024 => n,
                _ => return Ok(None),
            };
            if start < table_end || end > data.len() {
                return Ok(None);
            }
            let element = &data[start..end];
            let Some(inputs) = u16be(element, 8).map(usize::from) else {
                return Ok(None);
            };
            let Some(outputs) = u16be(element, 10).map(usize::from) else {
                return Ok(None);
            };
            if inputs != channels || !(1..=16).contains(&outputs) {
                return Ok(None);
            }
            channels = outputs;
            let Some(parsed) = Element::parse(element, inputs, outputs, cancel)? else {
                return Ok(None);
            };
            elements.push(parsed);
        }
        super::inspect::check_cancel(cancel)?;
        if channels != 3 {
            return Ok(None);
        }
        Ok(Some(Self { elements }))
    }

    /// 処理パイプラインを RGB 入力で評価し、3チャンネルの結果を返す。
    fn sample(&self, input: [f32; 3], cancel: Option<&CancelToken>) -> Option<[f32; 3]> {
        let mut value = [0.0; 16];
        value[..3].copy_from_slice(&input);
        for element in &self.elements {
            element.apply(&mut value, cancel)?;
            if value.iter().any(|v| !v.is_finite()) {
                return None;
            }
        }
        value[..3].try_into().ok()
    }
}

/// Convert floating-point PCSLAB to D50 XYZ without clipping.
fn lab_to_xyz([l, a, b]: [f32; 3]) -> [f32; 3] {
    let fy = (l + 16.0) / 116.0;
    let f = |v: f32| {
        let delta = 6.0 / 29.0;
        if v > delta {
            v * v * v
        } else {
            3.0 * delta * delta * (v - 4.0 / 29.0)
        }
    };
    [
        0.9642 * f(fy + a / 500.0),
        f(fy),
        0.8249 * f(fy - b / 200.0),
    ]
}

/// Compare supported 3→3 MPE pipelines for all three intents in D50 PCS.
pub(super) fn matches_srgb(data: &[u8], cancel: Option<&CancelToken>) -> io::Result<bool> {
    super::inspect::check_cancel(cancel)?;
    if !super::icc::valid_tag_table(data, cancel)
        || data.get(36..40) != Some(b"acsp")
        || data.get(16..20) != Some(b"RGB ")
        || !matches!(data.get(20..24), Some(b"XYZ " | b"Lab "))
        || data.get(8) != Some(&4)
        || !matches!(
            data.get(12..16),
            Some(b"scnr" | b"mntr" | b"prtr" | b"spac")
        )
    {
        super::inspect::check_cancel(cancel)?;
        return Ok(false);
    }
    let count = u32be(data, 128).unwrap() as usize;
    let mut transforms = [None; 3];
    for entry in data[132..132 + count * 12].as_chunks::<12>().0 {
        let start = u32::from_be_bytes(entry[4..8].try_into().unwrap()) as usize;
        let size = u32::from_be_bytes(entry[8..12].try_into().unwrap()) as usize;
        let tag = &data[start..start + size];
        if &entry[..4] == b"cicp" && tag != b"cicp\0\0\0\0\x01\x0d\x00\x01" {
            return Ok(false);
        }
        let index = match &entry[..4] {
            b"D2B0" => Some(0),
            b"D2B1" => Some(1),
            b"D2B2" => Some(2),
            _ => None,
        };
        if let Some(index) = index {
            transforms[index] = Some(tag);
        }
    }
    // For intents without D2B, ICC precedence falls back to A2B for that
    // intent, then A2B0, then matrix/TRC. Compare only the intents that
    // actually use those lower-priority transforms.
    if transforms.iter().any(Option::is_none) {
        if transforms.iter().all(Option::is_none) {
            return Ok(false);
        }
        let has_a2b = data[132..132 + count * 12]
            .as_chunks::<12>()
            .0
            .iter()
            .any(|entry| matches!(&entry[..4], b"A2B0" | b"A2B1" | b"A2B2"));
        if !has_a2b && !matches!(data.get(12..16), Some(b"scnr" | b"mntr")) {
            return Ok(false);
        }
        let mut fallback = Vec::new();
        if fallback.try_reserve_exact(data.len()).is_err() {
            return Ok(false);
        }
        fallback.extend_from_slice(data);
        let mut kept = 0usize;
        for index in 0..count {
            super::inspect::check_cancel(cancel)?;
            let src = 132 + 12 * index;
            if matches!(&data[src..src + 4], b"D2B0" | b"D2B1" | b"D2B2" | b"D2B3") {
                continue;
            }
            let dest = 132 + 12 * kept;
            fallback[dest..dest + 12].copy_from_slice(&data[src..src + 12]);
            kept += 1;
        }
        fallback[128..132].copy_from_slice(&(kept as u32).to_be_bytes());
        let fallback_matches = if has_a2b {
            super::icc_lut::matches_srgb_intents(
                &fallback,
                cancel,
                transforms.map(|v| v.is_none()),
            )?
        } else {
            super::icc::is_srgb_cancelable(&fallback, cancel)?
        };
        if !fallback_matches {
            return Ok(false);
        }
    }
    for tag in transforms.into_iter().flatten() {
        let Some(pipeline) = Pipeline::parse(tag, cancel)? else {
            return Ok(false);
        };
        for group in 0..4 {
            for step in 0..16 {
                super::inspect::check_cancel(cancel)?;
                let value = step as f32 / 15.0;
                let rgb = match group {
                    0 => [value, 0.0, 0.0],
                    1 => [0.0, value, 0.0],
                    2 => [0.0, 0.0, value],
                    _ => [value; 3],
                };
                let Some(pcs) = pipeline.sample(rgb, cancel) else {
                    super::inspect::check_cancel(cancel)?;
                    return Ok(false);
                };
                let xyz = if data.get(20..24) == Some(b"Lab ") {
                    lab_to_xyz(pcs)
                } else {
                    pcs
                };
                let linear = [
                    3.133_856 * xyz[0] - 1.6168667 * xyz[1] - 0.4906146 * xyz[2],
                    -0.9787684 * xyz[0] + 1.9161415 * xyz[1] + 0.0334540 * xyz[2],
                    0.0719453 * xyz[0] - 0.2289914 * xyz[1] + 1.4052427 * xyz[2],
                ];
                let actual = linear.map(|v| {
                    if v <= 0.0031308 {
                        v * 12.92
                    } else {
                        1.055 * v.powf(1.0 / 2.4) - 0.055
                    }
                });
                if actual
                    .iter()
                    .zip(rgb)
                    .any(|(a, b)| !a.is_finite() || (a - b).abs() > 2.0 / 255.0)
                {
                    return Ok(false);
                }
            }
        }
    }
    Ok(true)
}

impl<'a> Clut<'a> {
    /// 浮動小数点 CLUT の次元・格子・値データ範囲を検査して構築する。
    fn parse_element(element: &'a [u8], cancel: Option<&CancelToken>) -> io::Result<Option<Self>> {
        super::inspect::check_cancel(cancel)?;
        let parsed = (|| {
            if element.get(..8)? != b"clut\0\0\0\0" {
                return None;
            }
            let inputs = u16be(element, 8)? as usize;
            let outputs = u16be(element, 10)? as usize;
            if !(1..=16).contains(&inputs) || !(1..=16).contains(&outputs) {
                return None;
            }
            let grid = element.get(12..28)?;
            if grid[..inputs].iter().any(|&n| n < 2) || grid[inputs..].iter().any(|&n| n != 0) {
                return None;
            }
            let mut dimensions = [0usize; 16];
            for i in 0..inputs {
                dimensions[i] = grid[i] as usize;
            }
            let count = dimensions[..inputs]
                .iter()
                .try_fold(outputs, |n, &d| n.checked_mul(d))?;
            let bytes = count.checked_mul(4)?;
            if bytes > 4 * 1024 * 1024 || element.len() != 28usize.checked_add(bytes)? {
                return None;
            }
            Some(Self {
                dimensions,
                inputs,
                outputs,
                values: &element[28..],
            })
        })();
        if let Some(ref clut) = parsed {
            for (i, bytes) in clut.values.as_chunks::<4>().0.iter().enumerate() {
                if i % 256 == 0 {
                    super::inspect::check_cancel(cancel)?;
                }
                if f32be(bytes, 0).is_none() {
                    return Ok(None);
                }
            }
        }
        super::inspect::check_cancel(cancel)?;
        Ok(parsed)
    }

    /// CLUT で最大16チャンネルの入力を補間する。
    fn sample_channels(
        &self,
        input: &[f32; 16],
        cancel: Option<&CancelToken>,
    ) -> Option<[f32; 16]> {
        self.sample_channels_observed(input, cancel, || {})
    }

    /// 観測フック付きで CLUT を補間し、訪問数と中止を検査する。
    fn sample_channels_observed(
        &self,
        input: &[f32; 16],
        cancel: Option<&CancelToken>,
        mut on_visit: impl FnMut(),
    ) -> Option<[f32; 16]> {
        let mut low = [0usize; 16];
        let mut high = [0usize; 16];
        let mut fraction = [0f32; 16];
        for i in 0..self.inputs {
            if !input[i].is_finite() {
                return None;
            }
            let position = input[i].clamp(0.0, 1.0) * (self.dimensions[i] - 1) as f32;
            low[i] = position.floor() as usize;
            high[i] = (low[i] + 1).min(self.dimensions[i] - 1);
            fraction[i] = position - low[i] as f32;
        }
        let mut point = low;
        let out = self.interpolate(0, &mut point, &high, &fraction, cancel, &mut on_visit)?;
        out[..self.outputs]
            .iter()
            .all(|v| v.is_finite())
            .then_some(out)
    }

    /// 指定格子点から CLUT の出力値を境界検査付きで読み取る。
    fn node(&self, point: &[usize; 16]) -> Option<[f32; 16]> {
        let mut index = 0usize;
        for (position, dimension) in point[..self.inputs].iter().zip(&self.dimensions) {
            index = index.checked_mul(*dimension)?.checked_add(*position)?;
        }
        index = index.checked_mul(self.outputs)?;
        let mut out = [0.0; 16];
        for (channel, value) in out.iter_mut().take(self.outputs).enumerate() {
            *value = f32be(self.values, (index + channel).checked_mul(4)?)?;
        }
        Some(out)
    }

    // Little CMS interpolates the last three dimensions tetrahedrally, then
    // linearly combines pairs for each remaining dimension.
    /// 各次元の補間位置を用いて格子値を再帰的に評価する。
    fn interpolate(
        &self,
        axis: usize,
        point: &mut [usize; 16],
        high: &[usize; 16],
        f: &[f32; 16],
        cancel: Option<&CancelToken>,
        on_visit: &mut impl FnMut(),
    ) -> Option<[f32; 16]> {
        on_visit();
        if cancel.is_some_and(CancelToken::is_cancelled) {
            return None;
        }
        let remaining = self.inputs - axis;
        if remaining != 3 && remaining > 0 {
            // At a grid node the upper branch has zero weight. Avoid
            // exponential work for constant or endpoint channels.
            if f[axis] == 0.0 {
                return self.interpolate(axis + 1, point, high, f, cancel, on_visit);
            }
            let a = self.interpolate(axis + 1, point, high, f, cancel, on_visit)?;
            let previous = point[axis];
            point[axis] = high[axis];
            let b = self.interpolate(axis + 1, point, high, f, cancel, on_visit)?;
            point[axis] = previous;
            let mut out = [0.0; 16];
            for i in 0..self.outputs {
                out[i] = a[i] + f[axis] * (b[i] - a[i]);
            }
            return Some(out);
        }
        if remaining == 0 {
            return self.node(point);
        }
        let mut axes = [axis, axis + 1, axis + 2];
        axes.sort_by(|&a, &b| f[b].total_cmp(&f[a]));
        let original = *point;
        let mut previous = self.node(point)?;
        let mut out = previous;
        for index in axes {
            if f[index] == 0.0 {
                break;
            }
            point[index] = high[index];
            let next = self.node(point)?;
            for i in 0..self.outputs {
                out[i] += f[index] * (next[i] - previous[i]);
            }
            previous = next;
        }
        // Restore the low coordinates for the caller's other branches.
        point[axis..axis + 3].copy_from_slice(&original[axis..axis + 3]);
        Some(out)
    }
}

#[cfg(test)]
mod tests {
    //! D2B の CLUT 補間・行列・曲線・描画意図の比較と中止を検証する。
    use super::*;

    /// 相対測色意図のテスト用 D2B タグを取得する。
    fn relative_tag() -> &'static [u8] {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b.icc");
        let count = u32be(profile, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&at| &profile[at..at + 4] == b"D2B1")
            .unwrap();
        let start = u32be(profile, entry + 4).unwrap() as usize;
        let size = u32be(profile, entry + 8).unwrap() as usize;
        &profile[start..start + size]
    }

    /// Test case: Multi dimensional CLUT matches Little CMS oracle.
    #[test]
    fn multi_dimensional_clut_matches_little_cms_oracle() {
        let oracle: serde_json::Value = serde_json::from_str(include_str!(
            "../../../../tests/fixtures/icc/clut-lcms-oracle.json"
        ))
        .unwrap();
        for case in oracle["cases"].as_array().unwrap() {
            let n = case["dimensions"].as_u64().unwrap() as usize;
            let mut data = b"clut\0\0\0\0".to_vec();
            data.extend((n as u16).to_be_bytes());
            data.extend(3u16.to_be_bytes());
            for i in 0..16 {
                data.push(if i < n { 2 } else { 0 });
            }
            for i in 0..(1usize << n) * 3 {
                let value = ((i * 37 + 13) % 101) as f32 / 100.0;
                data.extend(value.to_bits().to_be_bytes());
            }
            let clut = Clut::parse_element(&data, None).unwrap().unwrap();
            let mut input = [0.; 16];
            for (i, v) in case["input"].as_array().unwrap().iter().enumerate() {
                input[i] = v.as_f64().unwrap() as f32;
            }
            let actual = clut.sample_channels(&input, None).unwrap();
            for (i, expected) in case["expected"].as_array().unwrap().iter().enumerate() {
                let expected = expected.as_f64().unwrap() as f32;
                assert!(
                    (actual[i] - expected).abs() < 0.00001,
                    "dim={n} channel={i} input={input:?}: {} != {expected}",
                    actual[i]
                );
            }
        }
    }

    /// Test case: Five to fifteen dimensions match independent polynomials.
    #[test]
    fn five_to_fifteen_dimensions_match_independent_polynomials() {
        for dimensions in 5..=15 {
            let mut data = b"clut\0\0\0\0".to_vec();
            data.extend((dimensions as u16).to_be_bytes());
            data.extend(2u16.to_be_bytes());
            for i in 0..16 {
                data.push(if i < dimensions { 2 } else { 0 });
            }
            for node in 0..(1usize << dimensions) {
                let first = ((node >> (dimensions - 1)) & 1) as f32;
                let last = (node & 1) as f32;
                let last_three = if node & 7 == 7 { 1.0f32 } else { 0.0 };
                data.extend((first * last).to_bits().to_be_bytes());
                data.extend(last_three.to_bits().to_be_bytes());
            }
            let clut = Clut::parse_element(&data, None).unwrap().unwrap();
            let mut input = [0.37; 16];
            input[dimensions - 3] = 0.2;
            input[dimensions - 2] = 0.5;
            input[dimensions - 1] = 0.8;
            let result = clut.sample_channels(&input, None).unwrap();
            // Linear interpolation of x0*xlast; tetrahedral interpolation of
            // the last-three-corner product is min(0.2, 0.5, 0.8).
            assert!(
                (result[0] - 0.37 * 0.8).abs() < 1e-5,
                "dimensions={dimensions}"
            );
            assert!((result[1] - 0.2).abs() < 1e-5, "dimensions={dimensions}");
        }
    }

    /// Test case: High dimensional CLUT can be interrupted during interpolation.
    #[test]
    fn high_dimensional_clut_can_be_interrupted_during_interpolation() {
        let mut data = b"clut\0\0\0\0".to_vec();
        data.extend(16u16.to_be_bytes());
        data.extend(15u16.to_be_bytes());
        data.extend([2u8; 16]);
        for node in 0..(1usize << 16) {
            for channel in 0..15 {
                let value = if channel == 0 {
                    ((node >> 15) & 1) as f32 * (node & 1) as f32
                } else {
                    0.25f32
                };
                data.extend(value.to_bits().to_be_bytes());
            }
        }
        let clut = Clut::parse_element(&data, None).unwrap().unwrap();
        let start = std::time::Instant::now();
        let output = clut.sample_channels(&[0.5; 16], None).unwrap();
        assert!(output[..15].iter().all(|&value| value == 0.25));
        let mut endpoint_visits = 0usize;
        let endpoint = clut
            .sample_channels_observed(&[0.; 16], None, || endpoint_visits += 1)
            .unwrap();
        assert_eq!(endpoint[0], 0.0);
        assert!(endpoint[1..15].iter().all(|&value| value == 0.25));
        assert!(
            endpoint_visits <= 16,
            "grid-node traversal visited {endpoint_visits} branches"
        );
        eprintln!("16-dimensional endpoint visits={endpoint_visits}");
        eprintln!(
            "16-dimensional 15-output interpolation: {:?}, table bytes={}",
            start.elapsed(),
            data.len()
        );
        let token = CancelToken::new();
        let mut visits = 0usize;
        let result = clut.sample_channels_observed(&[0.5; 16], Some(&token), || {
            visits += 1;
            if visits == 257 {
                token.cancel();
            }
        });
        assert!(result.is_none());
        assert_eq!(visits, 257);
        assert!(token.is_cancelled());
    }

    /// Test case: One and two dimensional CLUT interpolation.
    #[test]
    fn one_and_two_dimensional_clut_interpolation() {
        for (channels, nodes, expected) in [
            (1u16, vec![0f32, 1.], 0.5),
            (2u16, vec![0f32, 0., 0., 1.], 0.25),
        ] {
            let mut data = b"clut\0\0\0\0".to_vec();
            data.extend(channels.to_be_bytes());
            data.extend(1u16.to_be_bytes());
            for i in 0..16 {
                data.push(if i < channels as usize { 2 } else { 0 });
            }
            for x in nodes {
                data.extend(x.to_bits().to_be_bytes());
            }
            let clut = Clut::parse_element(&data, None).unwrap().unwrap();
            let output = clut.sample_channels(&[0.5; 16], None).unwrap();
            assert!((output[0] - expected).abs() < 1e-6);
        }
    }

    /// Test case: Four dimensional CLUT uses linear and tetrahedral interpolation.
    #[test]
    fn four_dimensional_clut_uses_linear_and_tetrahedral_interpolation() {
        let profile =
            include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-four-clut.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
        let count = u32be(profile, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &profile[i..i + 4] == b"D2B1")
            .unwrap();
        let tag = u32be(profile, entry + 4).unwrap() as usize;
        let offset = tag + u32be(profile, tag + 32).unwrap() as usize;
        let size = u32be(profile, tag + 36).unwrap() as usize;
        let mut changed = profile.to_vec();
        for index in [1, 3, 5, 7] {
            let at = offset + 28 + (index * 4 + 3) * 4;
            changed[at..at + 4].fill(0);
        }
        let clut = Clut::parse_element(&changed[offset..offset + size], None)
            .unwrap()
            .unwrap();
        let mut input = [0.0; 16];
        input[0] = 0.5;
        input[3] = 0.5;
        let out = clut.sample_channels(&input, None).unwrap();
        assert!((out[3] - 0.25).abs() < 1e-6);
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
    }

    /// Test case: Four channel intermediate stages and invalid connections.
    #[test]
    fn four_channel_intermediate_stages_and_invalid_connections() {
        let profile =
            include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-four-channel.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
        let count = u32be(profile, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &profile[i..i + 4] == b"D2B1")
            .unwrap();
        let tag = u32be(profile, entry + 4).unwrap() as usize;
        let matrix = tag + u32be(profile, tag + 16).unwrap() as usize;
        let mut changed = profile.to_vec();
        // Fourth output no longer carries red; downstream matrix depends on it.
        changed[matrix + 48..matrix + 52].copy_from_slice(&0f32.to_bits().to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
        let mut disconnected = profile.to_vec();
        disconnected[matrix + 10..matrix + 12].copy_from_slice(&5u16.to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&disconnected, None).unwrap());
        let mut too_many = profile.to_vec();
        too_many[matrix + 10..matrix + 12].copy_from_slice(&17u16.to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&too_many, None).unwrap());
    }

    /// Test case: D2B equal sampled breakpoints are recognized.
    #[test]
    fn d2b_equal_sampled_breakpoints_are_recognized() {
        let profile =
            include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-equal-sampled.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
    }

    /// Test case: D2B equal formula breakpoints are recognized.
    #[test]
    fn d2b_equal_formula_breakpoints_are_recognized() {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-equal.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
    }

    /// Test case: Fallback checks only used intent.
    #[test]
    fn fallback_checks_only_used_intent() {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-mixed.icc");
        let count = u32be(profile, 128).unwrap() as usize;
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &profile[i..i + 4] == b"A2B1")
            .unwrap();
        let tag = u32be(profile, entry + 4).unwrap() as usize;
        let inputs = u16be(profile, tag + 48).unwrap() as usize;
        let start = tag + 52 + 3 * inputs * 2;
        let end = start + 33usize.pow(3) * 3 * 2;
        let mut wrong = profile.to_vec();
        wrong[start..end].fill(0);
        assert!(!super::super::icc::is_srgb_cancelable(&wrong, None).unwrap());
    }

    /// Test case: Floating Lab PCS is recognized and changed profile is rejected.
    #[test]
    fn floating_lab_pcs_is_recognized_and_changed_profile_is_rejected() {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-lab.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
        let count = u32be(profile, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &profile[i..i + 4] == b"D2B1")
            .unwrap();
        let tag = u32be(profile, entry + 4).unwrap() as usize;
        let clut = tag + u32be(profile, tag + 16).unwrap() as usize;
        let size = u32be(profile, tag + 20).unwrap() as usize;
        let mut changed = profile.to_vec();
        changed[clut + 28..clut + size].fill(0);
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
        let black = lab_to_xyz([0.0, 0.0, 0.0]);
        assert!(black.iter().all(|x| x.abs() < 1e-7));
        let white = lab_to_xyz([100.0, 0.0, 0.0]);
        assert!(
            (white[0] - 0.9642).abs() < 1e-6
                && (white[1] - 1.0).abs() < 1e-6
                && (white[2] - 0.8249).abs() < 1e-6
        );
    }

    /// Test case: Segmented curve and CLUT profile is recognized.
    #[test]
    fn segmented_curve_and_clut_profile_is_recognized() {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-curve.icc");
        assert!(super::super::icc::is_srgb_cancelable(profile, None).unwrap());
        let count = u32be(profile, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &profile[i..i + 4] == b"D2B1")
            .unwrap();
        let tag = u32be(profile, entry + 4).unwrap() as usize;
        let cvst = tag + u32be(profile, tag + 16).unwrap() as usize;
        let curve = cvst + u32be(profile, cvst + 12).unwrap() as usize;
        let mut changed = profile.to_vec();
        // Change the first sampled ordinate in the shared curve.
        changed[curve + 60..curve + 64].copy_from_slice(&0.0f32.to_bits().to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
    }

    /// Test case: Samples independent sRGB CLUT in XYZ.
    #[test]
    fn samples_independent_srgb_clut_in_xyz() {
        let clut = Pipeline::parse(relative_tag(), None).unwrap().unwrap();
        let matrix = [
            [0.43604, 0.38512, 0.14305],
            [0.22249, 0.71690, 0.06061],
            [0.01392, 0.09706, 0.71391],
        ];
        for group in 0..4 {
            for step in 0..16 {
                let value = step as f32 / 15.0;
                let rgb = match group {
                    0 => [value, 0.0, 0.0],
                    1 => [0.0, value, 0.0],
                    2 => [0.0, 0.0, value],
                    _ => [value; 3],
                };
                let linear = rgb.map(|v| {
                    if v <= 0.04045 {
                        v / 12.92
                    } else {
                        ((v + 0.055) / 1.055).powf(2.4)
                    }
                });
                let actual = clut.sample(rgb, None).unwrap();
                for channel in 0..3 {
                    let expected: f32 = (0..3).map(|i| matrix[channel][i] * linear[i]).sum();
                    assert!(
                        (actual[channel] - expected).abs() < 0.003,
                        "{rgb:?}: {actual:?} expected {expected}"
                    );
                }
            }
        }
    }

    /// Test case: Rejects bad shape bounds nonfinite and cancellation.
    #[test]
    fn rejects_bad_shape_bounds_nonfinite_and_cancellation() {
        let original = relative_tag();
        for end in [0, 11, 23, 35, 51, original.len() - 1] {
            assert!(Pipeline::parse(&original[..end], None).unwrap().is_none());
        }
        for change in [0, 1, 2, 3] {
            let mut data = original.to_vec();
            match change {
                0 => data[12..16].copy_from_slice(&2u32.to_be_bytes()),
                1 => data[16..20].copy_from_slice(&u32::MAX.to_be_bytes()),
                2 => data[36] = 1,
                _ => data[52..56].copy_from_slice(&f32::NAN.to_bits().to_be_bytes()),
            }
            assert!(Pipeline::parse(&data, None).unwrap().is_none());
        }
        let token = CancelToken::new();
        token.cancel();
        assert_eq!(
            Pipeline::parse(original, Some(&token))
                .err()
                .unwrap()
                .kind(),
            io::ErrorKind::Interrupted
        );
    }

    /// Test case: All intents must match and take precedence over matrix.
    #[test]
    fn all_intents_must_match_and_take_precedence_over_matrix() {
        let original = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b.icc");
        assert!(super::super::icc::is_srgb_cancelable(original, None).unwrap());
        let count = u32be(original, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&at| &original[at..at + 4] == b"D2B1")
            .unwrap();
        let offset = u32be(original, entry + 4).unwrap() as usize;
        let size = u32be(original, entry + 8).unwrap() as usize;
        let mut changed = original.to_vec();
        changed[offset + 52..offset + size].fill(0);
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
        let mut missing = original.to_vec();
        missing[entry..entry + 4].copy_from_slice(b"fake");
        assert!(super::super::icc::is_srgb_cancelable(&missing, None).unwrap());
        // A differing matrix must be rejected when D2B1 is absent.
        let rxyz = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&i| &missing[i..i + 4] == b"rXYZ")
            .unwrap();
        let red = u32be(&missing, rxyz + 4).unwrap() as usize;
        missing[red + 8..red + 12].fill(0);
        assert!(!super::super::icc::is_srgb_cancelable(&missing, None).unwrap());
        let mut unsupported = original.to_vec();
        unsupported[offset + 12..offset + 16].copy_from_slice(&2u32.to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&unsupported, None).unwrap());
    }

    /// Test case: CLUT followed by matrix is compared and validated.
    #[test]
    fn clut_followed_by_matrix_is_compared_and_validated() {
        let original =
            include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b-matrix.icc");
        assert!(super::super::icc::is_srgb_cancelable(original, None).unwrap());
        let count = u32be(original, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|i| 132 + i * 12)
            .find(|&at| &original[at..at + 4] == b"D2B1")
            .unwrap();
        let tag = u32be(original, entry + 4).unwrap() as usize;
        let matrix = tag + u32be(original, tag + 24).unwrap() as usize;
        assert_eq!(&original[matrix..matrix + 4], b"matf");
        let mut changed = original.to_vec();
        changed[matrix + 12..matrix + 16].copy_from_slice(&0f32.to_bits().to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
        changed[matrix + 12..matrix + 16].copy_from_slice(&f32::NAN.to_bits().to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&changed, None).unwrap());
        let mut invalid = original.to_vec();
        invalid[tag + 24..tag + 28].copy_from_slice(&u32::MAX.to_be_bytes());
        assert!(!super::super::icc::is_srgb_cancelable(&invalid, None).unwrap());
    }
}
