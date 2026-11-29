//! 正立済みタイルの画素・端数・帯バッファ制限と失敗回収を検証する。
use super::*;
use crate::image::Rect;
use std::fs;

/// 座標とアルファを独立したRGBAに符号化する。
fn pixel(x: u64, y: u64) -> [u8; 4] {
    [
        x as u8,
        y as u8,
        (x * 3 + y * 7) as u8,
        (x * 11 + y * 13) as u8,
    ]
}

/// 正立後の画素を独立したEXIF逆座標式で求める。
fn expected(orientation: Orientation, w: u64, h: u64, x: u64, y: u64) -> [u8; 4] {
    use Orientation::*;
    let (sx, sy) = match orientation {
        Normal => (x, y),
        MirrorX => (w - 1 - x, y),
        Rotate180 => (w - 1 - x, h - 1 - y),
        MirrorY => (x, h - 1 - y),
        Transpose => (y, x),
        Rotate90 => (y, h - 1 - x),
        Transverse => (w - 1 - y, h - 1 - x),
        Rotate270 => (w - 1 - y, x),
    };
    pixel(sx, sy)
}

/// 全8方向と奇数寸法・部分タイルを、通常帯／強制小帯／帯なしで全画素比較する。
#[test]
fn oriented_builder_writes_every_direction_and_partial_tile() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-oriented-builder-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    for (w, h) in [(137u64, 149u64), (64, 65), (65, 64), (1, 133), (133, 1)] {
        for value in 1..=8 {
            let orientation = Orientation::try_from(value).unwrap();
            let (out_w, out_h) = if value >= 5 { (h, w) } else { (w, h) };
            let bytes = out_w.div_ceil(64) * out_h.div_ceil(64) * 16384;
            for forced_limit in [None, Some(3), Some(0)] {
                let mut builder = Builder::new_oriented(&parent, w, h, orientation, bytes).unwrap();
                if let Some(limit) = forced_limit {
                    builder.batch_limit = limit;
                }
                let work = builder.work.path.clone();
                assert_eq!(fs::metadata(work.join("0.rgba")).unwrap().len(), bytes);
                let mut row = vec![0; w as usize * 4];
                for y in 0..h {
                    for (x, dest) in row.as_chunks_mut::<4>().0.iter_mut().enumerate() {
                        *dest = pixel(x as u64, y);
                    }
                    builder.push_row(&row).unwrap();
                    assert!(
                        builder.batch_rows <= EDGE as usize
                            && builder.batch.len() <= ORIENTED_BATCH_BYTES
                    );
                }
                let mut image = builder.finish().unwrap();
                assert_eq!(image.dimensions(), (out_w, out_h));
                // 原画像のファイルや第二の正立済みファイルを作っていない。
                assert_eq!(fs::read_dir(&work).unwrap().count(), 2);
                let mut output = vec![0; (out_w * out_h * 4) as usize];
                image
                    .get_range(Rect::from_u64(0, 0, out_w, out_h).unwrap(), &mut output)
                    .unwrap();
                for (index, got) in output.as_chunks::<4>().0.iter().enumerate() {
                    let x = index as u64 % out_w;
                    let y = index as u64 / out_w;
                    assert_eq!(
                        *got,
                        expected(orientation, w, h, x, y),
                        "{orientation:?} {w}x{h} limit={forced_limit:?} ({x},{y})"
                    );
                }
                // ディスク上のパディングもゼロであり、通常のタイル配置と同じ。
                let raw = fs::read(work.join("0.rgba")).unwrap();
                for ty in 0..out_h.div_ceil(64) {
                    for tx in 0..out_w.div_ceil(64) {
                        for y in 0..64 {
                            for x in 0..64 {
                                let px = tx * 64 + x;
                                let py = ty * 64 + y;
                                let offset = ((ty * out_w.div_ceil(64) + tx) * 16384
                                    + (y * 64 + x) * 4)
                                    as usize;
                                let want = if px < out_w && py < out_h {
                                    expected(orientation, w, h, px, py)
                                } else {
                                    [0; 4]
                                };
                                assert_eq!(raw[offset..offset + 4], want);
                            }
                        }
                    }
                }
                drop(image);
                assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
            }
        }
    }
    fs::remove_dir(parent).unwrap();
}

/// 幅50,000では64行を確保し、更に広い行では固定上限に合わせて行数を減らす。
#[test]
fn oriented_builder_batch_limit_is_bounded() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-oriented-batch-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    for (width, expected_rows) in [(50_000u64, 64), (70_000, 59)] {
        let disk_budget = storage_bytes(1, width).unwrap();
        let builder =
            Builder::new_oriented(&parent, width, 1, Orientation::Rotate90, disk_budget).unwrap();
        assert_eq!(builder.batch_limit, expected_rows);
        assert!(builder.batch.capacity() <= ORIENTED_BATCH_BYTES);
        drop(builder);
    }
    assert_eq!(Builder::batch_limit(4_194_305 * 4, true), 0);
    assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
    fs::remove_dir(parent).unwrap();
}

/// 実際に16 MiB上限で64行の帯が分割される広い画像を、正立後の座標で全画素照合する。
#[test]
fn oriented_builder_wide_rows_split_without_overwriting() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-oriented-wide-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let (w, h) = (70_000u64, 65u64);
    let mut builder = Builder::new_oriented(
        &parent,
        w,
        h,
        Orientation::Rotate90,
        storage_bytes(h, w).unwrap(),
    )
    .unwrap();
    assert_eq!(builder.batch_limit, 59);
    let mut row = vec![0; w as usize * 4];
    for y in 0..h {
        for (x, dest) in row.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            *dest = pixel(x as u64, y);
        }
        builder.push_row(&row).unwrap();
    }
    let mut image = builder.finish().unwrap();
    assert_eq!(image.dimensions(), (h, w));
    // 出力帯を少しずつ読み、全画像をRAMに読み込まず独立座標式と比較する。
    for y in (0..w).step_by(64) {
        let end = (y + 64).min(w);
        let mut out = vec![0; (h * (end - y) * 4) as usize];
        image
            .get_range(Rect::from_u64(0, y, h, end).unwrap(), &mut out)
            .unwrap();
        for (i, got) in out.as_chunks::<4>().0.iter().enumerate() {
            assert_eq!(
                *got,
                expected(Orientation::Rotate90, w, h, i as u64 % h, y + i as u64 / h)
            );
        }
    }
    drop(image);
    assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
    fs::remove_dir(parent).unwrap();
}

/// 予算・不足行・中止・書込み失敗時に完成画像を公開せず作業領域を回収する。
#[test]
fn oriented_builder_rejects_invalid_or_failed_input() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-oriented-failed-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let w = 67;
    let h = 65;
    let budget = storage_bytes(h, w).unwrap();
    assert!(Builder::new_oriented(&parent, w, h, Orientation::Rotate90, budget - 1).is_err());
    assert!(Builder::new_oriented(&parent, 0, h, Orientation::Rotate90, budget).is_err());
    let mut builder = Builder::new_oriented(&parent, w, h, Orientation::Rotate90, budget).unwrap();
    assert!(builder.push_row(&[0; 4]).is_err());
    assert!(builder.finish().is_err());

    let mut builder = Builder::new_oriented(&parent, w, h, Orientation::Rotate90, budget).unwrap();
    let token = crate::CancelToken::new();
    token.cancel();
    let err = builder
        .push_row_cancelable(&vec![0; w as usize * 4], Some(&token))
        .unwrap_err();
    assert_eq!(err.kind(), io::ErrorKind::Interrupted);
    assert!(builder.finish().is_err());

    let mut builder = Builder::new_oriented(&parent, w, h, Orientation::Rotate90, budget).unwrap();
    builder.file = File::open(builder.work.path.join("0.rgba")).unwrap();
    // 反転Yの最初の端数帯は1行なので、最初のpush_rowで書込みが発生する。
    assert!(builder.push_row(&vec![0; w as usize * 4]).is_err());
    assert!(builder.finish().is_err());
    assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
    fs::remove_dir(parent).unwrap();
}
