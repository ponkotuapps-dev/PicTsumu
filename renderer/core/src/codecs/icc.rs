//! Bounded recognition of matrix/TRC sRGB ICC profiles; no color conversion.
use crate::CancelToken;
use sha2::{Digest, Sha256};
use std::{
    ffi::{c_int, c_ulong},
    io,
};

pub(super) const MAX_PROFILE_BYTES: usize = 4 * 1024 * 1024;

extern "C" {
    /// zlib の圧縮データを呼出し側の容量制限内で展開する C API。
    fn uncompress(
        dest: *mut u8,
        dest_len: *mut c_ulong,
        source: *const u8,
        source_len: c_ulong,
    ) -> c_int;
}

/// PNG iCCP uses zlib. Reject malformed or oversized data without unbounded allocation.
pub(super) fn compressed_is_srgb(data: &[u8], cancel: Option<&CancelToken>) -> io::Result<bool> {
    match decompress_bounded(data, cancel)? {
        Some(out) => is_srgb_cancelable(&out, cancel),
        None => Ok(false),
    }
}

/// Expand zlib metadata with the same input and output limit as ICC profiles.
pub(super) fn decompress_bounded(
    data: &[u8],
    cancel: Option<&CancelToken>,
) -> io::Result<Option<Vec<u8>>> {
    super::inspect::check_cancel(cancel)?;
    if data.is_empty() || data.len() > MAX_PROFILE_BYTES {
        return Ok(None);
    }
    let mut out = vec![0u8; MAX_PROFILE_BYTES];
    let mut len = out.len() as c_ulong;
    let result = unsafe {
        uncompress(
            out.as_mut_ptr(),
            &mut len,
            data.as_ptr(),
            data.len() as c_ulong,
        )
    };
    super::inspect::check_cancel(cancel)?;
    if result == 0 {
        out.truncate(len as usize);
        Ok(Some(out))
    } else {
        Ok(None)
    }
}

/// 指定オフセットからビッグエンディアンの16ビット整数を境界検査付きで取得する。
fn u16be(data: &[u8], pos: usize) -> Option<u16> {
    Some(u16::from_be_bytes(
        data.get(pos..pos.checked_add(2)?)?.try_into().ok()?,
    ))
}
/// 指定オフセットからビッグエンディアンの32ビット整数を境界検査付きで取得する。
fn u32be(data: &[u8], pos: usize) -> Option<u32> {
    Some(u32::from_be_bytes(
        data.get(pos..pos.checked_add(4)?)?.try_into().ok()?,
    ))
}
/// ICC の符号付き s15Fixed16 値を実数に変換する。
fn fixed(data: &[u8], pos: usize) -> Option<f64> {
    Some(i32::from_be_bytes(data.get(pos..pos.checked_add(4)?)?.try_into().ok()?) as f64 / 65536.0)
}

// Even tags unrelated to color must have a valid range and a unique signature.
// ICC permits different signatures to share exactly the same tag data.
/// タグ表の件数・範囲・重複とタグの構造を検査する。
pub(super) fn valid_tag_table(data: &[u8], cancel: Option<&CancelToken>) -> bool {
    let Some(length) = u32be(data, 0).map(|n| n as usize) else {
        return false;
    };
    let Some(count) = u32be(data, 128).map(|n| n as usize) else {
        return false;
    };
    let Some(end) = count.checked_mul(12).and_then(|n| n.checked_add(132)) else {
        return false;
    };
    if length < 132
        || length > data.len()
        || length > MAX_PROFILE_BYTES
        || count > 4096
        || end > length
    {
        return false;
    }
    let mut names = std::collections::HashSet::with_capacity(count);
    for (index, entry) in data[132..end].as_chunks::<12>().0.iter().enumerate() {
        if index % 256 == 0 && cancel.is_some_and(CancelToken::is_cancelled) {
            return false;
        }
        let start = u32::from_be_bytes(entry[4..8].try_into().unwrap()) as usize;
        let size = u32::from_be_bytes(entry[8..12].try_into().unwrap()) as usize;
        if !names.insert(&entry[..4])
            || start < end
            || size < 8
            || start.checked_add(size).is_none_or(|v| v > length)
        {
            return false;
        }
    }
    true
}
/// 多言語文字列タグのレコードと UTF-16 の妥当性・処理量を検査する。
fn valid_mluc(data: &[u8], cancel: Option<&CancelToken>) -> bool {
    valid_mluc_observed(data, cancel, || {})
}

/// 観測フック付きで mluc の範囲再利用、総処理量と中止条件を検証する。
fn valid_mluc_observed(
    data: &[u8],
    cancel: Option<&CancelToken>,
    mut progress: impl FnMut(),
) -> bool {
    if data.get(..8) != Some(b"mluc\0\0\0\0") || u32be(data, 12) != Some(12) {
        return false;
    }
    let Some(count) = u32be(data, 8).map(|n| n as usize) else {
        return false;
    };
    let Some(table_end) = count.checked_mul(12).and_then(|n| 16usize.checked_add(n)) else {
        return false;
    };
    if count == 0 || table_end > data.len() {
        return false;
    }
    // The table may reuse a string. Validate identical ranges only once and
    // bound total work for many distinct, heavily overlapping ranges.
    let mut validated = std::collections::HashSet::new();
    let mut scanned = 0usize;
    let max_scan = data.len().saturating_mul(8);
    for i in 0..count {
        if cancel.is_some_and(CancelToken::is_cancelled) {
            return false;
        }
        let pos = 16 + 12 * i;
        let (Some(length), Some(start)) = (u32be(data, pos + 4), u32be(data, pos + 8)) else {
            return false;
        };
        let (length, start) = (length as usize, start as usize);
        let Some(text) = start
            .checked_add(length)
            .and_then(|end| data.get(start..end))
        else {
            return false;
        };
        if start < table_end || length % 2 != 0 {
            return false;
        }
        if !validated.insert((start, length)) {
            continue;
        }
        scanned = match scanned.checked_add(length) {
            Some(total) if total <= max_scan => total,
            _ => return false,
        };
        for (index, value) in char::decode_utf16(
            text.as_chunks::<2>()
                .0
                .iter()
                .copied()
                .map(u16::from_be_bytes),
        )
        .enumerate()
        {
            if index % 2048 == 0 {
                progress();
                if cancel.is_some_and(CancelToken::is_cancelled) {
                    return false;
                }
            }
            if value.is_err() {
                return false;
            }
        }
    }
    true
}
/// ICC タグ表から指定シグネチャのデータ範囲を得る。
fn tag<'a>(data: &'a [u8], name: &[u8; 4], count: usize) -> Option<&'a [u8]> {
    let mut found = None;
    for entry in data
        .get(132..132usize.checked_add(count.checked_mul(12)?)?)?
        .as_chunks::<12>()
        .0
        .iter()
    {
        if &entry[..4] == name {
            if found.is_some() {
                return None;
            }
            let start = u32be(entry, 4)? as usize;
            let len = u32be(entry, 8)? as usize;
            found = Some(data.get(start..start.checked_add(len)?)?);
        }
    }
    found
}
/// ICC のトーンカーブを指定入力値で評価する。
fn curve(data: &[u8], x: f64) -> Option<f64> {
    match data.get(..4)? {
        b"curv" => {
            let count = u32be(data, 8)? as usize;
            if count > 65536 || data.len() < 12usize.checked_add(count.checked_mul(2)?)? {
                return None;
            }
            match count {
                0 => Some(x),
                1 => Some(x.powf(u16be(data, 12)? as f64 / 256.0)),
                _ => {
                    let pos = x * (count - 1) as f64;
                    let low = pos.floor() as usize;
                    let high = (low + 1).min(count - 1);
                    let a = u16be(data, 12 + low * 2)? as f64 / 65535.0;
                    let b = u16be(data, 12 + high * 2)? as f64 / 65535.0;
                    Some(a + (b - a) * (pos - low as f64))
                }
            }
        }
        b"para" => {
            let kind = u16be(data, 8)?;
            let g = fixed(data, 12)?;
            match kind {
                0 => Some(x.powf(g)),
                1 | 2 => {
                    let (a, b) = (fixed(data, 16)?, fixed(data, 20)?);
                    if a <= 0.0 {
                        return None;
                    }
                    let c = if kind == 2 { fixed(data, 24)? } else { 0.0 };
                    Some(if x >= -b / a {
                        (a * x + b).powf(g) + c
                    } else {
                        c
                    })
                }
                3 | 4 => {
                    let (a, b, c, d) = (
                        fixed(data, 16)?,
                        fixed(data, 20)?,
                        fixed(data, 24)?,
                        fixed(data, 28)?,
                    );
                    let (e, f) = if kind == 4 {
                        (fixed(data, 32)?, fixed(data, 36)?)
                    } else {
                        (0.0, 0.0)
                    };
                    Some(if x >= d {
                        (a * x + b).powf(g) + e
                    } else {
                        c * x + f
                    })
                }
                _ => None,
            }
        }
        _ => None,
    }
}

// ICC's sRGB v4 preference and appearance profiles use LUTs and a Lab PCS.
// Match the entire file by SHA-256, never an untrusted profile
// name or embedded profile-ID. This is profile recognition, not file identity.
/// 既知の sRGB LUT をプロファイルの識別子だけに頼らず検証する。
fn known_srgb_lut(data: &[u8], cancel: Option<&CancelToken>) -> bool {
    const V4: [u8; 32] = [
        0x83, 0x17, 0x47, 0x17, 0x33, 0x23, 0x26, 0xdd, 0xc1, 0x98, 0xd9, 0xdf, 0x18, 0x8a, 0x4d,
        0xae, 0xc2, 0x7b, 0x89, 0x79, 0xba, 0x15, 0x2c, 0xeb, 0xbf, 0xc4, 0x70, 0xc7, 0x93, 0xd0,
        0xbb, 0x11,
    ];
    const V4_DISPLAY: [u8; 32] = [
        0xf5, 0x4b, 0x14, 0x5a, 0x18, 0xe4, 0xb1, 0x21, 0x12, 0x75, 0x0e, 0x67, 0x2f, 0x1c, 0x79,
        0xca, 0xc9, 0x34, 0x7d, 0xc8, 0x40, 0x3d, 0xa3, 0x95, 0x5e, 0x7f, 0x74, 0xa3, 0x52, 0x81,
        0x6a, 0x21,
    ];
    const V4_APPEARANCE: [u8; 32] = [
        0xeb, 0x75, 0x36, 0xf9, 0x0e, 0x73, 0x4b, 0xe7, 0xfd, 0x7a, 0x88, 0x68, 0x96, 0x7f, 0x85,
        0x39, 0x18, 0x58, 0xb2, 0x90, 0xd5, 0xc1, 0xf8, 0x0f, 0xb4, 0x81, 0x30, 0xa1, 0x87, 0xaa,
        0xde, 0x5b,
    ];
    if matches!(data.len(), 60960 | 60988 | 63868) {
        let digest = Sha256::digest(data);
        if digest.as_slice() == V4
            || digest.as_slice() == V4_DISPLAY
            || digest.as_slice() == V4_APPEARANCE
        {
            return true;
        }
    }
    // Match the exact color-bearing tags of the published profiles.
    // Allow description/copyright edits and relocation of tag data, but do not
    // accept extra transforms, duplicate tags, or a different PCS/version.
    if !matches!(data.get(8..12), Some([4, 0x20 | 0x30, 0, 0]))
        || data.get(16..24) != Some(b"RGB Lab ")
        || !matches!(data.get(12..16), Some(b"spac" | b"mntr"))
        || data.get(64..80) != Some(&[0, 0, 0, 0, 0, 0, 0xf6, 0xd6, 0, 1, 0, 0, 0, 0, 0xd3, 0x2d])
    {
        return false;
    }
    let Some(count) = u32be(data, 128).map(|n| n as usize) else {
        return false;
    };
    if count != 9 {
        return false;
    }
    let names = [
        b"A2B0", b"A2B1", b"B2A0", b"B2A1", b"rig0", b"wtpt", b"chad",
    ];
    if !tag(data, b"desc", count).is_some_and(|data| valid_mluc(data, cancel))
        || !tag(data, b"cprt", count).is_some_and(|data| valid_mluc(data, cancel))
    {
        return false;
    }
    let mut digest = Sha256::new();
    for name in names {
        let Some(value) = tag(data, name, count) else {
            return false;
        };
        digest.update(name);
        digest.update((value.len() as u32).to_be_bytes());
        for chunk in value.chunks(16 * 1024) {
            if cancel.is_some_and(CancelToken::is_cancelled) {
                return false;
            }
            digest.update(chunk);
        }
    }
    const COLOR_TAGS: [u8; 32] = [
        0x3c, 0xff, 0x8f, 0xfa, 0xe3, 0xc0, 0x18, 0xf0, 0x34, 0xc8, 0x1c, 0x82, 0x38, 0x5a, 0x42,
        0xa4, 0x66, 0x5f, 0x45, 0x87, 0x6b, 0x20, 0x04, 0x1d, 0xef, 0x62, 0x8c, 0xa7, 0x6d, 0x15,
        0x69, 0x24,
    ];
    const APPEARANCE_COLOR_TAGS: [u8; 32] = [
        0xf7, 0x44, 0xce, 0x0a, 0x53, 0xa2, 0xb9, 0x73, 0x4c, 0x2b, 0x44, 0xb2, 0x9c, 0xd2, 0xf9,
        0x4b, 0xaf, 0x99, 0x9f, 0x47, 0x8d, 0x2c, 0x2f, 0x5c, 0xb9, 0xeb, 0xe4, 0xdd, 0xac, 0x63,
        0x28, 0x10,
    ];
    let value = digest.finalize();
    (data[9] == 0x20 && value.as_slice() == COLOR_TAGS)
        || (data[9] == 0x30
            && data.get(12..16) == Some(b"mntr")
            && value.as_slice() == APPEARANCE_COLOR_TAGS)
}

/// Recognize RGB matrix profiles and known LUT color transforms matching sRGB.
/// Unknown and malformed profiles remain unknown rather than trusting names.
pub(super) fn is_srgb_cancelable(data: &[u8], cancel: Option<&CancelToken>) -> io::Result<bool> {
    is_srgb_cancelable_observed(data, cancel, || {})
}

/// 観測フックで ICC 判定の中間処理を確認し、中止エラーを伝播する。
fn is_srgb_cancelable_observed(
    data: &[u8],
    cancel: Option<&CancelToken>,
    progress: impl FnMut(),
) -> io::Result<bool> {
    super::inspect::check_cancel(cancel)?;
    let result = is_srgb_inner_observed(data, cancel, progress);
    super::inspect::check_cancel(cancel)?;
    if result || super::icc_mpe::matches_srgb(data, cancel)? {
        Ok(true)
    } else {
        super::icc_lut::matches_srgb(data, cancel)
    }
}

/// ICC プロファイルが対応する sRGB 判定条件に合うか調べる。
#[cfg(test)]
fn is_srgb(data: &[u8]) -> bool {
    is_srgb_inner(data, None)
}

/// ICC 判定の内部処理を実行する。
#[cfg(test)]
fn is_srgb_inner(data: &[u8], cancel: Option<&CancelToken>) -> bool {
    is_srgb_inner_observed(data, cancel, || {})
}

/// 観測フック付きで ICC のタグ構造・意図・色変換を評価する。
fn is_srgb_inner_observed(
    data: &[u8],
    cancel: Option<&CancelToken>,
    mut progress: impl FnMut(),
) -> bool {
    let Some(declared) = u32be(data, 0).map(|n| n as usize) else {
        return false;
    };
    if declared < 132 || declared > data.len() || declared > MAX_PROFILE_BYTES {
        return false;
    }
    let data = &data[..declared];
    if !valid_tag_table(data, cancel) {
        return false;
    }
    if data.get(36..40) == Some(b"acsp") && known_srgb_lut(data, cancel) {
        return true;
    }
    if data.get(16..24) != Some(b"RGB XYZ ")
        || data.get(36..40) != Some(b"acsp")
        || !matches!(data[8], 2 | 4)
        || !matches!(
            data.get(12..16),
            Some(b"scnr" | b"mntr" | b"prtr" | b"spac")
        )
    {
        return false;
    }
    let Some(count) = u32be(data, 128).map(|n| n as usize) else {
        return false;
    };
    if count > 4096
        || 132usize
            .checked_add(count.saturating_mul(12))
            .is_none_or(|end| end > data.len())
    {
        return false;
    }
    // A CICP tag is part of the profile's declared encoding. A conflicting,
    // malformed or duplicated tag must not be ignored even when the matrix
    // and curves happen to resemble sRGB.
    let entries = data[132..132 + count * 12].as_chunks::<12>().0;
    if entries.iter().any(|entry| &entry[..4] == b"cicp")
        && tag(data, b"cicp", count) != Some(b"cicp\0\0\0\0\x01\x0d\x00\x01")
    {
        return false;
    }
    // A device-to-PCS LUT takes precedence over matrix/TRC; do not misclassify it.
    for name in [
        b"A2B0", b"A2B1", b"A2B2", b"D2B0", b"D2B1", b"D2B2", b"D2B3",
    ] {
        if data[132..132 + count * 12]
            .as_chunks::<12>()
            .0
            .iter()
            .any(|entry| &entry[..4] == name)
        {
            return false;
        }
    }
    let primaries = [
        (b"rXYZ", [0.43604, 0.22249, 0.01392]),
        (b"gXYZ", [0.38512, 0.71690, 0.09706]),
        (b"bXYZ", [0.14305, 0.06061, 0.71391]),
    ];
    for (name, expected) in primaries {
        let Some(t) = tag(data, name, count) else {
            return false;
        };
        if t.get(..4) != Some(b"XYZ ") {
            return false;
        }
        for (i, value) in expected.into_iter().enumerate() {
            if fixed(t, 8 + 4 * i).is_none_or(|actual| (actual - value).abs() > 0.004) {
                return false;
            }
        }
    }
    for name in [b"rTRC", b"gTRC", b"bTRC"] {
        let Some(t) = tag(data, name, count) else {
            return false;
        };
        // Check every explicit table entry so a narrow non-sRGB deviation
        // cannot hide between the regular samples below.
        if t.get(..4) == Some(b"curv") {
            let Some(entries) = u32be(t, 8).map(|n| n as usize) else {
                return false;
            };
            if entries > 65536 {
                return false;
            }
            if entries > 1 {
                for i in 0..entries {
                    if i % 256 == 0 {
                        progress();
                        if cancel.is_some_and(CancelToken::is_cancelled) {
                            return false;
                        }
                    }
                    let x = i as f64 / (entries - 1) as f64;
                    let expected = if x <= 0.04045 {
                        x / 12.92
                    } else {
                        ((x + 0.055) / 1.055).powf(2.4)
                    };
                    if u16be(t, 12 + i * 2)
                        .is_none_or(|v| (v as f64 / 65535.0 - expected).abs() > 0.003)
                    {
                        return false;
                    }
                }
            }
        }
        // Sample the complete transfer curve; this accepts common sampled and
        // parametric encodings while rejecting materially different gamma curves.
        for n in 0..=1024 {
            if n % 256 == 0 {
                progress();
                if cancel.is_some_and(CancelToken::is_cancelled) {
                    return false;
                }
            }
            let x = n as f64 / 1024.0;
            let expected = if x <= 0.04045 {
                x / 12.92
            } else {
                ((x + 0.055) / 1.055).powf(2.4)
            };
            if curve(t, x)
                .is_none_or(|actual| !actual.is_finite() || (actual - expected).abs() > 0.003)
            {
                return false;
            }
        }
    }
    true
}

/// JPEG APP2 ICC_PROFILE fragments may appear out of order.
#[derive(Default)]
pub(super) struct JpegProfile {
    seen: bool,
    invalid: bool,
    total: u8,
    parts: Vec<Option<Vec<u8>>>,
    bytes: usize,
}
impl JpegProfile {
    /// JPEG の ICC APP2 断片を取り込み、順序・重複・総容量を検証する。
    pub(super) fn push(&mut self, data: &[u8]) {
        self.seen = true;
        if data.len() < 14 {
            self.invalid = true;
            return;
        }
        let sequence = data[12];
        let total = data[13];
        if sequence == 0
            || total == 0
            || sequence > total
            || (self.total != 0 && self.total != total)
        {
            self.invalid = true;
            return;
        }
        if self.total == 0 {
            self.total = total;
            self.parts.resize_with(total as usize, || None);
        }
        let part = &data[14..];
        if part.is_empty()
            || self.bytes.saturating_add(part.len()) > MAX_PROFILE_BYTES
            || self.parts[sequence as usize - 1].is_some()
        {
            self.invalid = true;
            return;
        }
        self.bytes += part.len();
        self.parts[sequence as usize - 1] = Some(part.to_vec());
    }
    /// None: no profile. Some(true): recognized sRGB; Some(false): unsupported or malformed.
    pub(super) fn is_srgb(&self, cancel: Option<&CancelToken>) -> io::Result<Option<bool>> {
        self.is_srgb_observed(cancel, || {})
    }

    /// 収集した JPEG ICC 断片を順に再構成し、観測フック付きで sRGB 判定する。
    fn is_srgb_observed(
        &self,
        cancel: Option<&CancelToken>,
        mut progress: impl FnMut(),
    ) -> io::Result<Option<bool>> {
        super::inspect::check_cancel(cancel)?;
        if !self.seen {
            return Ok(None);
        }
        if self.invalid || self.parts.is_empty() || self.parts.iter().any(Option::is_none) {
            return Ok(Some(false));
        }
        let mut data = Vec::with_capacity(self.bytes);
        for bytes in self.parts.iter().flatten() {
            super::inspect::check_cancel(cancel)?;
            data.extend_from_slice(bytes);
            progress();
        }
        Ok(Some(is_srgb_cancelable(&data, cancel)?))
    }
}

#[cfg(test)]
mod tests {
    //! ICC タグ・行列・トーンカーブ・JPEG 断片の sRGB 判定と中止を検証する。
    use super::*;
    /// テスト用の基準 sRGB ICC プロファイルを読み込む。
    fn profile() -> Vec<u8> {
        let webp = include_bytes!("../../../../tests/fixtures/tile-icc.webp");
        let pos = webp.windows(4).position(|p| p == b"ICCP").unwrap();
        let len = u32::from_le_bytes(webp[pos + 4..pos + 8].try_into().unwrap()) as usize;
        webp[pos + 8..pos + 8 + len].to_vec()
    }
    /// 指定番号と総数を持つテスト用 JPEG ICC 断片を生成する。
    fn fragment(index: u8, total: u8, bytes: &[u8]) -> Vec<u8> {
        [b"ICC_PROFILE\0".as_slice(), &[index, total], bytes].concat()
    }
    /// Test case: Recognizes official v4 luts without trusting profile id.
    #[test]
    fn recognizes_official_v4_luts_without_trusting_profile_id() {
        for profile in [
            include_bytes!("../../../../tests/fixtures/icc/sRGB_v4_ICC_preference.icc").as_slice(),
            include_bytes!(
                "../../../../tests/fixtures/icc/sRGB_v4_ICC_preference_displayclass.icc"
            )
            .as_slice(),
            include_bytes!("../../../../tests/fixtures/icc/sRGB_ICC_v4_Appearance.icc").as_slice(),
        ] {
            assert!(is_srgb(profile));
            let count = u32be(profile, 128).unwrap() as usize;
            let description = (0..count)
                .find_map(|i| {
                    let entry = &profile[132 + 12 * i..144 + 12 * i];
                    (&entry[..4] == b"desc").then(|| u32be(entry, 4).unwrap() as usize)
                })
                .unwrap();
            let mut renamed = profile.to_vec();
            renamed[description + 30] ^= 1;
            assert!(is_srgb(&renamed));
            renamed[79] ^= 1;
            assert!(!is_srgb(&renamed));
            let mut malformed_description = profile.to_vec();
            malformed_description[description + 27] = 0xff;
            assert!(!is_srgb(&malformed_description));
            let mut altered = profile.to_vec();
            let last = altered.len() - 1;
            altered[last] ^= 1;
            assert!(!is_srgb(&altered));
        }
    }

    /// Test case: Recognizes sRGB matrix and rejects other profiles.
    #[test]
    fn recognizes_srgb_matrix_and_rejects_other_profiles() {
        let original = profile();
        assert!(is_srgb(&original));
        let mut non_srgb = original.clone();
        let count = u32be(&original, 128).unwrap() as usize;
        let pos = (0..count)
            .find_map(|i| {
                let entry = &original[132 + 12 * i..144 + 12 * i];
                (&entry[..4] == b"rXYZ").then(|| u32be(entry, 4).unwrap() as usize)
            })
            .unwrap();
        non_srgb[pos + 8..pos + 12].copy_from_slice(&0x0000999ai32.to_be_bytes());
        assert!(!is_srgb(&non_srgb));
        let mut truncated = original.clone();
        truncated.truncate(150);
        assert!(!is_srgb(&truncated));
        let mut lut = original;
        lut[132..136].copy_from_slice(b"A2B0");
        assert!(!is_srgb(&lut));
    }

    /// Test case: Malformed unrelated tag table entries are not sRGB.
    #[test]
    fn malformed_unrelated_tag_table_entries_are_not_srgb() {
        let original = profile();
        let count = u32be(&original, 128).unwrap() as usize;
        let entry = (0..count)
            .map(|index| 132 + index * 12)
            .find(|&pos| &original[pos..pos + 4] == b"desc")
            .unwrap();
        let mut invalid = original.clone();
        invalid[entry + 4..entry + 8].copy_from_slice(&(original.len() as u32 - 4).to_be_bytes());
        assert!(!is_srgb_cancelable(&invalid, None).unwrap());
        invalid = original.clone();
        invalid[entry + 4..entry + 8].copy_from_slice(&132u32.to_be_bytes());
        assert!(!is_srgb_cancelable(&invalid, None).unwrap());
        invalid = original.clone();
        invalid[entry + 8..entry + 12].copy_from_slice(&7u32.to_be_bytes());
        assert!(!is_srgb_cancelable(&invalid, None).unwrap());
        invalid = original.clone();
        let other = if entry == 132 { 144 } else { 132 };
        let duplicate: [u8; 4] = invalid[other..other + 4].try_into().unwrap();
        invalid[entry..entry + 4].copy_from_slice(&duplicate);
        assert!(!is_srgb_cancelable(&invalid, None).unwrap());
        assert!(is_srgb_cancelable(&original, None).unwrap());
    }

    /// Test case: Matrix requires supported profile version and device class.
    #[test]
    fn matrix_requires_supported_profile_version_and_device_class() {
        let original = profile();
        for version in [0, 1, 3, 5, 255] {
            let mut invalid = original.clone();
            invalid[8] = version;
            assert!(
                !is_srgb_cancelable(&invalid, None).unwrap(),
                "version {version}"
            );
        }
        for class in [b"link", b"abst", b"nmcl", b"????"] {
            let mut invalid = original.clone();
            invalid[12..16].copy_from_slice(class);
            assert!(
                !is_srgb_cancelable(&invalid, None).unwrap(),
                "class {class:?}"
            );
        }
        assert!(is_srgb_cancelable(&original, None).unwrap());
    }

    /// Test case: SRGB with simple D2B is recognized.
    #[test]
    fn srgb_with_simple_d2b_is_recognized() {
        // The fixture's D2B transform is generated and checked by Little CMS.
        let profile = include_bytes!("../../../../tests/fixtures/icc/generated-srgb-d2b.icc");
        assert!(is_srgb_cancelable(profile, None).unwrap());
    }
    /// Test case: Recognizes sampled sRGB curves and rejects local deviation.
    #[test]
    fn recognizes_sampled_srgb_curves_and_rejects_local_deviation() {
        let mut data = profile();
        let count = u32be(&data, 128).unwrap() as usize;
        let offset = data.len();
        let mut sampled = b"curv\0\0\0\0".to_vec();
        sampled.extend_from_slice(&256u32.to_be_bytes());
        for n in 0..256 {
            let x = n as f64 / 255.0;
            let linear = if x <= 0.04045 {
                x / 12.92
            } else {
                ((x + 0.055) / 1.055).powf(2.4)
            };
            sampled.extend_from_slice(&((linear * 65535.0).round() as u16).to_be_bytes());
        }
        data.extend_from_slice(&sampled);
        for i in 0..count {
            let p = 132 + 12 * i;
            if [b"rTRC", b"gTRC", b"bTRC"]
                .iter()
                .any(|name| &data[p..p + 4] == *name)
            {
                data[p + 4..p + 8].copy_from_slice(&(offset as u32).to_be_bytes());
                data[p + 8..p + 12].copy_from_slice(&(sampled.len() as u32).to_be_bytes());
            }
        }
        let len = data.len() as u32;
        data[..4].copy_from_slice(&len.to_be_bytes());
        assert!(is_srgb(&data));
        data[offset + 12 + 120 * 2..offset + 14 + 120 * 2].copy_from_slice(&0u16.to_be_bytes());
        assert!(!is_srgb(&data));
    }

    /// Test case: Cicp must agree with sRGB matrix and trc.
    #[test]
    fn cicp_must_agree_with_srgb_matrix_and_trc() {
        let original = profile();
        let count = u32be(&original, 128).unwrap() as usize;
        let table_end = 132 + count * 12;
        let mut data = original.clone();
        data.splice(table_end..table_end, [0; 12]);
        for i in 0..count {
            let entry = 132 + i * 12;
            let old = u32be(&data, entry + 4).unwrap();
            data[entry + 4..entry + 8].copy_from_slice(&(old + 12).to_be_bytes());
        }
        data[128..132].copy_from_slice(&((count + 1) as u32).to_be_bytes());
        let offset = data.len() as u32;
        data[table_end..table_end + 4].copy_from_slice(b"cicp");
        data[table_end + 4..table_end + 8].copy_from_slice(&offset.to_be_bytes());
        data[table_end + 8..table_end + 12].copy_from_slice(&12u32.to_be_bytes());
        data.extend_from_slice(b"cicp\0\0\0\0\x01\x0d\x00\x01");
        let len = data.len() as u32;
        data[..4].copy_from_slice(&len.to_be_bytes());
        assert!(is_srgb(&data));
        data[offset as usize + 9] = 16; // PQ
        assert!(!is_srgb(&data));
        data[offset as usize + 9] = 18; // HLG
        assert!(!is_srgb(&data));
        data[offset as usize + 9] = 13;
        data[offset as usize + 4] = 1; // Reserved bytes must be zero.
        assert!(!is_srgb(&data));
    }

    /// Test case: Reconstructs JPEG segments and rejects ambiguity.
    #[test]
    fn reconstructs_jpeg_segments_and_rejects_ambiguity() {
        let profile = profile();
        let mid = profile.len() / 2;
        let mut chunks = JpegProfile::default();
        assert_eq!(chunks.is_srgb(None).unwrap(), None);
        chunks.push(&fragment(2, 2, &profile[mid..]));
        chunks.push(&fragment(1, 2, &profile[..mid]));
        assert_eq!(chunks.is_srgb(None).unwrap(), Some(true));
        chunks.push(&fragment(1, 2, &profile[..mid]));
        assert_eq!(chunks.is_srgb(None).unwrap(), Some(false));
        let mut missing = JpegProfile::default();
        missing.push(&fragment(1, 2, &profile[..mid]));
        assert_eq!(missing.is_srgb(None).unwrap(), Some(false));
    }

    /// Test case: Cancelled profile processing propagates interruption.
    #[test]
    fn cancelled_profile_processing_propagates_interruption() {
        let token = CancelToken::new();
        token.cancel();
        let profile = profile();
        assert_eq!(
            is_srgb_cancelable(&profile, Some(&token))
                .unwrap_err()
                .kind(),
            io::ErrorKind::Interrupted
        );
        assert_eq!(
            compressed_is_srgb(&[1], Some(&token)).unwrap_err().kind(),
            io::ErrorKind::Interrupted
        );
        let mut chunks = JpegProfile::default();
        chunks.push(&fragment(1, 1, &profile));
        assert_eq!(
            chunks.is_srgb(Some(&token)).unwrap_err().kind(),
            io::ErrorKind::Interrupted
        );
    }

    /// Test case: Cancellation interrupts long mluc validation.
    #[test]
    fn cancellation_interrupts_long_mluc_validation() {
        let mut mluc = b"mluc\0\0\0\0".to_vec();
        mluc.extend_from_slice(&1u32.to_be_bytes());
        mluc.extend_from_slice(&12u32.to_be_bytes());
        mluc.extend_from_slice(b"enUS");
        mluc.extend_from_slice(&16384u32.to_be_bytes());
        mluc.extend_from_slice(&28u32.to_be_bytes());
        for _ in 0..8192 {
            mluc.extend_from_slice(&0x0041u16.to_be_bytes());
        }
        assert!(valid_mluc(&mluc, None));
        let token = CancelToken::new();
        let mut checkpoints = 0;
        assert!(!valid_mluc_observed(&mluc, Some(&token), || {
            checkpoints += 1;
            if checkpoints == 2 {
                token.cancel();
            }
        }));
        assert_eq!(checkpoints, 2);
        assert!(token.is_cancelled());
    }

    /// Test case: Mluc reuses identical ranges and limits overlapping work.
    #[test]
    fn mluc_reuses_identical_ranges_and_limits_overlapping_work() {
        /// 指定件数と範囲の重複条件を持つテスト用 mluc タグを組み立てる。
        fn table(records: usize, vary_start: bool) -> Vec<u8> {
            let start = 16 + records * 12;
            let mut data = b"mluc\0\0\0\0".to_vec();
            data.extend_from_slice(&(records as u32).to_be_bytes());
            data.extend_from_slice(&12u32.to_be_bytes());
            for i in 0..records {
                data.extend_from_slice(b"enUS");
                data.extend_from_slice(&4096u32.to_be_bytes());
                data.extend_from_slice(
                    &((start + if vary_start { i * 2 } else { 0 }) as u32).to_be_bytes(),
                );
            }
            for _ in 0..(2048 + records) {
                data.extend_from_slice(&0x0041u16.to_be_bytes());
            }
            data
        }
        let token = CancelToken::new();
        let duplicates = table(128, false);
        let mut checkpoints = 0;
        assert!(valid_mluc_observed(&duplicates, Some(&token), || {
            checkpoints += 1
        }));
        assert_eq!(checkpoints, 1);
        assert!(!valid_mluc(&table(128, true), None));
    }

    /// Test case: Cancellation interrupts JPEG profile assembly between fragments.
    #[test]
    fn cancellation_interrupts_jpeg_profile_assembly_between_fragments() {
        let bytes = profile();
        let mid = bytes.len() / 2;
        let mut chunks = JpegProfile::default();
        chunks.push(&fragment(1, 2, &bytes[..mid]));
        chunks.push(&fragment(2, 2, &bytes[mid..]));
        let token = CancelToken::new();
        let mut copied = 0;
        let result = chunks.is_srgb_observed(Some(&token), || {
            copied += 1;
            token.cancel();
        });
        assert_eq!(result.unwrap_err().kind(), io::ErrorKind::Interrupted);
        assert_eq!(copied, 1);
    }

    /// Test case: Cancellation interrupts sampled tone curve evaluation.
    #[test]
    fn cancellation_interrupts_sampled_tone_curve_evaluation() {
        let mut data = profile();
        let count = u32be(&data, 128).unwrap() as usize;
        let offset = data.len();
        let entries = 8192u32;
        let mut sampled = b"curv\0\0\0\0".to_vec();
        sampled.extend_from_slice(&entries.to_be_bytes());
        for n in 0..entries {
            let x = n as f64 / f64::from(entries - 1);
            let linear = if x <= 0.04045 {
                x / 12.92
            } else {
                ((x + 0.055) / 1.055).powf(2.4)
            };
            sampled.extend_from_slice(&((linear * 65535.0).round() as u16).to_be_bytes());
        }
        data.extend_from_slice(&sampled);
        for i in 0..count {
            let p = 132 + 12 * i;
            if [b"rTRC", b"gTRC", b"bTRC"]
                .iter()
                .any(|name| &data[p..p + 4] == *name)
            {
                data[p + 4..p + 8].copy_from_slice(&(offset as u32).to_be_bytes());
                data[p + 8..p + 12].copy_from_slice(&(sampled.len() as u32).to_be_bytes());
            }
        }
        let len = data.len() as u32;
        data[..4].copy_from_slice(&len.to_be_bytes());
        assert!(is_srgb_cancelable(&data, None).unwrap());
        let token = CancelToken::new();
        let mut checkpoints = 0;
        let result = is_srgb_cancelable_observed(&data, Some(&token), || {
            checkpoints += 1;
            if checkpoints == 2 {
                token.cancel();
            }
        });
        assert_eq!(result.unwrap_err().kind(), io::ErrorKind::Interrupted);
        assert_eq!(checkpoints, 2);
    }
}
