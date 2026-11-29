//! Bounded inspection of fragmented JPEG Extended XMP packets.
use std::collections::{BTreeMap, BTreeSet};

const SIGNATURE: &[u8] = b"http://ns.adobe.com/xmp/extension/\0";
pub(super) const ADOBE_GAIN_MAP: &[u8] = b"http://ns.adobe.com/hdr-gain-map/1.0/";
pub(super) const APPLE_GAIN_MAP: &[u8] = b"urn:com:apple:photo:2020:aux:hdrgainmap";
pub(super) const APPLE_XMP: &[u8] = b"http://ns.apple.com/HDRGainMap/1.0/";
pub(super) const MAX_GAIN_MAP_LEN: usize = APPLE_GAIN_MAP.len();

/// XMP データに対応する HDR gain map 識別子が含まれるか調べる。
pub(super) fn contains_gain_map(data: &[u8]) -> bool {
    [ADOBE_GAIN_MAP, APPLE_GAIN_MAP, APPLE_XMP]
        .iter()
        .any(|needle| data.windows(needle.len()).any(|window| window == *needle))
}
const MAX_BYTES: usize = 4 * 1024 * 1024;
const MAX_FRAGMENTS: usize = 1024;

struct Fragment {
    total: u32,
    offset: u32,
    bytes: Vec<u8>,
}

#[derive(Default)]
pub(super) struct ExtendedXmp {
    groups: BTreeMap<[u8; 32], Vec<Fragment>>,
    references: BTreeSet<[u8; 32]>,
    bytes: usize,
    fragments: usize,
    uncertain: bool,
}

impl ExtendedXmp {
    /// Conservatively record references in the standard packet. This is not an
    /// XML parser; an unrecognizable reference is reported as uncertain.
    pub fn record_references(&mut self, data: &[u8]) {
        const FIELD: &[u8] = b"HasExtendedXMP";
        for (pos, _) in data
            .windows(FIELD.len())
            .enumerate()
            .filter(|(_, s)| *s == FIELD)
        {
            // The property name also occurs in its closing element tag.
            if let Some(start) = data[..pos].iter().rposition(|&byte| byte == b'<') {
                if data.get(start..start + 2) == Some(b"</") {
                    continue;
                }
            }
            if self.references.len() >= MAX_FRAGMENTS {
                self.uncertain = true;
                return;
            }
            let remaining = data[pos + FIELD.len()..].trim_ascii_start();
            let (value, terminator) = match remaining.first() {
                Some(b'=') => {
                    let value = remaining[1..].trim_ascii_start();
                    match value.first() {
                        Some(quote @ (b'\'' | b'"')) => (&value[1..], Some(*quote)),
                        _ => (&[][..], None),
                    }
                }
                Some(b'>') => (remaining[1..].trim_ascii_start(), Some(b'<')),
                _ => (&[][..], None),
            };
            let guid = value
                .get(..32)
                .filter(|s| s.iter().all(u8::is_ascii_hexdigit))
                .filter(|_| value[32..].trim_ascii_start().first().copied() == terminator);
            if let Some(guid) = guid {
                let mut guid: [u8; 32] = guid.try_into().unwrap();
                guid.make_ascii_uppercase();
                self.references.insert(guid);
            } else {
                self.uncertain = true;
            }
        }
    }

    /// 拡張 XMP の断片を検査し、GUID・範囲・総量の制限に従って保持する。
    pub fn push(&mut self, data: &[u8]) {
        let Some(data) = data.strip_prefix(SIGNATURE) else {
            return;
        };
        if data.len() < 40 || !data[..32].iter().all(u8::is_ascii_hexdigit) {
            self.uncertain = true;
            return;
        }
        let mut guid: [u8; 32] = data[..32].try_into().unwrap();
        guid.make_ascii_uppercase();
        let total = u32::from_be_bytes(data[32..36].try_into().unwrap());
        let offset = u32::from_be_bytes(data[36..40].try_into().unwrap());
        let bytes = &data[40..];
        if bytes.is_empty()
            || total == 0
            || (offset as u64 + bytes.len() as u64) > u64::from(total)
            || self.bytes.saturating_add(bytes.len()) > MAX_BYTES
            || self.fragments >= MAX_FRAGMENTS
        {
            self.uncertain = true;
            return;
        }
        self.groups.entry(guid).or_default().push(Fragment {
            total,
            offset,
            bytes: bytes.to_vec(),
        });
        self.bytes += bytes.len();
        self.fragments += 1;
    }

    /// Returns (gain-map namespace found, packet could not be fully inspected).
    /// Unreferenced GUIDs are also scanned conservatively: a hit means "may contain".
    pub fn finish(mut self, cancel: Option<&crate::CancelToken>) -> std::io::Result<(bool, bool)> {
        super::inspect::check_cancel(cancel)?;
        if self
            .references
            .iter()
            .any(|guid| !self.groups.contains_key(guid))
        {
            self.uncertain = true;
        }
        let mut found = false;
        for fragments in self.groups.values_mut() {
            super::inspect::check_cancel(cancel)?;
            fragments.sort_unstable_by_key(|fragment| fragment.offset);
            let mut expected = 0u64;
            let total = fragments[0].total;
            let mut tail = Vec::<u8>::new();
            for fragment in fragments.iter() {
                super::inspect::check_cancel(cancel)?;
                if fragment.total != total || u64::from(fragment.offset) != expected {
                    self.uncertain = true;
                    tail.clear();
                }
                let mut joined = tail;
                joined.extend_from_slice(&fragment.bytes);
                found |= contains_gain_map(&joined);
                let start = joined.len().saturating_sub(MAX_GAIN_MAP_LEN - 1);
                tail = joined[start..].to_vec();
                expected = u64::from(fragment.offset) + fragment.bytes.len() as u64;
            }
            if expected != u64::from(total) {
                self.uncertain = true;
            }
        }
        Ok((found, self.uncertain))
    }
}

#[cfg(test)]
mod tests {
    //! 拡張 XMP の断片再構成・識別子検出・容量・中止を検証する。
    use super::*;
    const GAIN_MAP: &[u8] = ADOBE_GAIN_MAP;
    /// 指定範囲の拡張 XMP 断片を表すテスト用バイト列を作る。
    fn chunk(offset: u32, total: u32, bytes: &[u8]) -> Vec<u8> {
        let mut data = SIGNATURE.to_vec();
        data.extend_from_slice(b"0123456789ABCDEF0123456789ABCDEF");
        data.extend_from_slice(&total.to_be_bytes());
        data.extend_from_slice(&offset.to_be_bytes());
        data.extend_from_slice(bytes);
        data
    }
    /// Test case: Fragment limit and conflicting ranges are uncertain.
    #[test]
    fn fragment_limit_and_conflicting_ranges_are_uncertain() {
        let mut limited = ExtendedXmp::default();
        for offset in 0..=MAX_FRAGMENTS {
            limited.push(&chunk(offset as u32, (MAX_FRAGMENTS + 1) as u32, b"a"));
        }
        assert_eq!(limited.finish(None).unwrap(), (false, true));
        let mut overlap = ExtendedXmp::default();
        overlap.push(&chunk(0, 4, b"abc"));
        overlap.push(&chunk(2, 4, b"cd"));
        assert_eq!(overlap.finish(None).unwrap(), (false, true));
        let mut differing_total = ExtendedXmp::default();
        differing_total.push(&chunk(0, 3, b"a"));
        differing_total.push(&chunk(1, 2, b"b"));
        assert_eq!(differing_total.finish(None).unwrap(), (false, true));
    }

    /// Test case: Detects Apple identifier across unordered fragments.
    #[test]
    fn detects_apple_identifier_across_unordered_fragments() {
        let mut xmp = ExtendedXmp::default();
        let split = 14;
        xmp.push(&chunk(
            split,
            APPLE_GAIN_MAP.len() as u32,
            &APPLE_GAIN_MAP[split as usize..],
        ));
        xmp.push(&chunk(
            0,
            APPLE_GAIN_MAP.len() as u32,
            &APPLE_GAIN_MAP[..split as usize],
        ));
        assert_eq!(xmp.finish(None).unwrap(), (true, false));
    }

    /// Test case: Cancelled reassembly returns interrupted.
    #[test]
    fn cancelled_reassembly_returns_interrupted() {
        let mut xmp = ExtendedXmp::default();
        xmp.push(&chunk(0, GAIN_MAP.len() as u32, GAIN_MAP));
        let token = crate::CancelToken::new();
        token.cancel();
        assert_eq!(
            xmp.finish(Some(&token)).unwrap_err().kind(),
            std::io::ErrorKind::Interrupted
        );
    }

    /// Test case: Missing or malformed extended XMP reference is uncertain.
    #[test]
    fn missing_or_malformed_extended_xmp_reference_is_uncertain() {
        let mut missing = ExtendedXmp::default();
        missing.record_references(
            br#"<rdf:Description xmpNote:HasExtendedXMP="0123456789abcdef0123456789abcdef"/>"#,
        );
        assert_eq!(missing.finish(None).unwrap(), (false, true));
        let mut present = ExtendedXmp::default();
        present.record_references(
            br#"<rdf:Description xmpNote:HasExtendedXMP="0123456789abcdef0123456789abcdef"/>"#,
        );
        present.push(&chunk(0, 1, b"x"));
        assert_eq!(present.finish(None).unwrap(), (false, false));
        let mut element = ExtendedXmp::default();
        element.record_references(
            br#"<xmpNote:HasExtendedXMP>0123456789ABCDEF0123456789ABCDEF</xmpNote:HasExtendedXMP>"#,
        );
        element.push(&chunk(0, 1, b"x"));
        assert_eq!(element.finish(None).unwrap(), (false, false));
        let mut wrong = ExtendedXmp::default();
        wrong.record_references(
            br#"<xmpNote:HasExtendedXMP>FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF</xmpNote:HasExtendedXMP>"#,
        );
        wrong.push(&chunk(0, 1, b"x"));
        assert_eq!(wrong.finish(None).unwrap(), (false, true));
        let mut malformed = ExtendedXmp::default();
        malformed.record_references(br#"xmpNote:HasExtendedXMP="bad""#);
        assert_eq!(malformed.finish(None).unwrap(), (false, true));
    }

    /// Test case: Unordered fragments reassemble namespace and gaps warn.
    #[test]
    fn unordered_fragments_reassemble_namespace_and_gaps_warn() {
        let mut xmp = ExtendedXmp::default();
        let mid = 15;
        xmp.push(&chunk(
            mid,
            GAIN_MAP.len() as u32,
            &GAIN_MAP[mid as usize..],
        ));
        xmp.push(&chunk(0, GAIN_MAP.len() as u32, &GAIN_MAP[..mid as usize]));
        assert_eq!(xmp.finish(None).unwrap(), (true, false));
        let mut missing = ExtendedXmp::default();
        missing.push(&chunk(4, 20, b"some"));
        assert_eq!(missing.finish(None).unwrap(), (false, true));
        let mut invalid = ExtendedXmp::default();
        invalid.push(&chunk(99, 4, b"x"));
        assert_eq!(invalid.finish(None).unwrap(), (false, true));
    }
}
