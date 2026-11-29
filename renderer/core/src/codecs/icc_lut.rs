//! Compare ICC LUT transforms at 64 RGB and gray samples without changing pixels.
use crate::CancelToken;
use moxcms::{ColorProfile, Layout, ParsingOptions, RenderingIntent, TransformOptions};
use std::io;

const PREFERENCE: &[u8] = include_bytes!("../../profiles/sRGB_v4_ICC_preference.icc");
const APPEARANCE: &[u8] = include_bytes!("../../profiles/sRGB_ICC_v4_Appearance.icc");
// Allow rounding and LUT quantization, but reject material deviations.
const TOLERANCE: f32 = 2.0 / 255.0;

/// ICC の32ビット big-endian 値を境界検査して usize に変換する。
fn read_u32(data: &[u8], at: usize) -> Option<usize> {
    Some(u32::from_be_bytes(data.get(at..at.checked_add(4)?)?.try_into().ok()?) as usize)
}

/// グレー軸と各色軸を含む64個の比較用 RGB 標本を生成する。
fn samples() -> [f32; 64 * 3] {
    let mut input = [0.0; 64 * 3];
    for level in 0..16 {
        let value = level as f32 / 15.0;
        for (group, color) in [
            [value, 0.0, 0.0],
            [0.0, value, 0.0],
            [0.0, 0.0, value],
            [value, value, value],
        ]
        .iter()
        .enumerate()
        {
            let start = (group * 16 + level) * 3;
            input[start..start + 3].copy_from_slice(color);
        }
    }
    input
}

// moxcms does not support all ICC tag types. Do not let an unknown or
// conflicting forward transform be silently ignored by the comparison.
/// ICC LUT 比較の対象となるプロファイル構造か検査する。
fn eligible(data: &[u8], cancel: Option<&CancelToken>) -> bool {
    if data.len() < 132
        || data.get(36..40) != Some(b"acsp")
        || data.get(16..20) != Some(b"RGB ")
        || !matches!(data.get(20..24), Some(b"XYZ " | b"Lab "))
        || !matches!(data.get(12..16), Some(b"scnr" | b"mntr" | b"spac"))
        || !matches!(data[8], 2 | 4)
        || !super::icc::valid_tag_table(data, cancel)
    {
        return false;
    }
    let Some(length) = read_u32(data, 0) else {
        return false;
    };
    let Some(count) = read_u32(data, 128) else {
        return false;
    };
    if length != data.len()
        || count > 4096
        || count
            .checked_mul(12)
            .and_then(|v| v.checked_add(132))
            .is_none_or(|n| n > length)
    {
        return false;
    }
    let mut found = false;
    let mut signatures = std::collections::HashSet::with_capacity(count);
    for entry in data[132..132 + count * 12].as_chunks::<12>().0 {
        let name = &entry[..4];
        if !signatures.insert(name) {
            return false;
        }
        let start = u32::from_be_bytes(entry[4..8].try_into().unwrap()) as usize;
        let len = u32::from_be_bytes(entry[8..12].try_into().unwrap()) as usize;
        if start.checked_add(len).is_none_or(|end| end > length) {
            return false;
        }
        if matches!(name, b"D2B0" | b"D2B1" | b"D2B2" | b"D2B3") {
            return false;
        }
        if matches!(name, b"A2B0" | b"A2B1" | b"A2B2") {
            found = true;
        }
        if name == b"cicp" && data.get(start..start + len) != Some(b"cicp\0\0\0\0\x01\x0d\x00\x01")
        {
            return false;
        }
    }
    found
}

/// 対象 ICC LUT の色変換を基準 sRGB と標本比較する。
pub(super) fn matches_srgb(data: &[u8], cancel: Option<&CancelToken>) -> io::Result<bool> {
    matches_srgb_observed(data, cancel, [true; 3], || {})
}

/// 指定された描画意図ごとの LUT 変換を基準値と比較する。
pub(super) fn matches_srgb_intents(
    data: &[u8],
    cancel: Option<&CancelToken>,
    intents: [bool; 3],
) -> io::Result<bool> {
    matches_srgb_observed(data, cancel, intents, || {})
}

/// 観測フック付きで LUT の標本比較と中止を処理する。
fn matches_srgb_observed(
    data: &[u8],
    cancel: Option<&CancelToken>,
    intents: [bool; 3],
    mut after_row: impl FnMut(),
) -> io::Result<bool> {
    super::inspect::check_cancel(cancel)?;
    if !eligible(data, cancel) {
        super::inspect::check_cancel(cancel)?;
        return Ok(false);
    }
    let options = ParsingOptions {
        max_profile_size: super::icc::MAX_PROFILE_BYTES + 1,
        max_allowed_clut_size: 4 * 1024 * 1024,
        max_allowed_trc_size: 65536,
    };
    let Ok(source) = ColorProfile::new_from_slice_with_options(data, options) else {
        return Ok(false);
    };
    super::inspect::check_cancel(cancel)?;
    let target = ColorProfile::new_srgb();
    let references = [Some(PREFERENCE), Some(APPEARANCE), None];
    for reference in references {
        super::inspect::check_cancel(cancel)?;
        let reference = match reference {
            Some(bytes) => match ColorProfile::new_from_slice_with_options(bytes, options) {
                Ok(p) => p,
                Err(_) => continue,
            },
            None => ColorProfile::new_srgb(),
        };
        let mut same = true;
        for (intent, enabled) in [
            RenderingIntent::Perceptual,
            RenderingIntent::RelativeColorimetric,
            RenderingIntent::Saturation,
        ]
        .into_iter()
        .zip(intents)
        {
            if !enabled {
                continue;
            }
            super::inspect::check_cancel(cancel)?;
            let options = TransformOptions {
                rendering_intent: intent,
                ..Default::default()
            };
            let Ok(a) = source.create_transform_f32(Layout::Rgb, &target, Layout::Rgb, options)
            else {
                same = false;
                break;
            };
            let Ok(b) = reference.create_transform_f32(Layout::Rgb, &target, Layout::Rgb, options)
            else {
                same = false;
                break;
            };
            let input = samples();
            let mut actual = [0.0f32; 64 * 3];
            let mut expected = [0.0f32; 64 * 3];
            if a.transform(&input, &mut actual).is_err()
                || b.transform(&input, &mut expected).is_err()
                || actual
                    .iter()
                    .zip(expected.iter())
                    .any(|(x, y)| !x.is_finite() || !y.is_finite() || (x - y).abs() > TOLERANCE)
            {
                same = false;
            }
            after_row();
            super::inspect::check_cancel(cancel)?;
            if !same {
                break;
            }
        }
        if same {
            return Ok(true);
        }
    }
    super::inspect::check_cancel(cancel)?;
    Ok(false)
}

#[cfg(test)]
mod tests {
    //! LUT の sRGB 比較用標本、色の局所変化と中止を検証する。
    use super::*;

    /// Test case: Samples cover four axes in sixteen levels.
    #[test]
    fn samples_cover_four_axes_in_sixteen_levels() {
        let points = samples();
        for i in 0..16 {
            let value = (i * 17) as f32 / 255.0;
            assert_eq!(&points[i * 3..i * 3 + 3], &[value, 0.0, 0.0]);
            assert_eq!(&points[(16 + i) * 3..(16 + i) * 3 + 3], &[0.0, value, 0.0]);
            assert_eq!(&points[(32 + i) * 3..(32 + i) * 3 + 3], &[0.0, 0.0, value]);
            assert_eq!(
                &points[(48 + i) * 3..(48 + i) * 3 + 3],
                &[value, value, value]
            );
        }
    }

    /// 指定格子点の色を変更したテスト用 ICC を生成する。
    fn changed_profile_at(change: u8, red: usize, green: usize, blue: usize) -> Vec<u8> {
        let mut profile = PREFERENCE.to_vec();
        let count = read_u32(&profile, 128).unwrap();
        let at = (0..count)
            .find_map(|i| {
                let entry = 132 + i * 12;
                (&profile[entry..entry + 4] == b"A2B0")
                    .then(|| read_u32(&profile, entry + 4).unwrap())
            })
            .unwrap();
        let clut = read_u32(&profile, at + 24).unwrap();
        let center = at + clut + 20 + ((red * 17 * 17 + green * 17 + blue) * 3) * 2;
        profile[center] ^= change;
        profile
    }

    /// 標準的な変更条件でテスト用 ICC を生成する。
    fn changed_profile(change: u8) -> Vec<u8> {
        changed_profile_at(change, 8, 8, 8)
    }

    /// Test case: Compares samples and rejects color change on gray axis.
    #[test]
    fn compares_samples_and_rejects_color_change_on_gray_axis() {
        let equivalent = changed_profile(1);
        assert!(matches_srgb(&equivalent, None).unwrap());
        let different = changed_profile(0x40);
        assert!(!matches_srgb(&different, None).unwrap());
    }

    /// Test case: Cannot detect a change away from the sampled axes.
    #[test]
    fn cannot_detect_a_change_away_from_the_sampled_axes() {
        assert!(matches_srgb(&changed_profile_at(0x40, 8, 0, 8), None).unwrap());
    }

    /// Test case: Interrupted before analysis.
    #[test]
    fn interrupted_before_analysis() {
        let token = CancelToken::new();
        token.cancel();
        assert_eq!(
            matches_srgb(PREFERENCE, Some(&token)).unwrap_err().kind(),
            io::ErrorKind::Interrupted
        );
    }

    /// Test case: Recognizes independently generated sRGB LUT.
    #[test]
    fn recognizes_independently_generated_srgb_lut() {
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-lut.icc");
        assert!(matches_srgb(profile, None).unwrap());
    }

    /// Test case: Interrupted during sample comparison.
    #[test]
    fn interrupted_during_sample_comparison() {
        let token = CancelToken::new();
        let mut rows = 0;
        let error = matches_srgb_observed(&changed_profile(1), Some(&token), [true; 3], || {
            rows += 1;
            token.cancel();
        })
        .unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
        assert_eq!(rows, 1);
    }
}
