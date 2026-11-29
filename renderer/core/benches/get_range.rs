//! 固定シードの4096×4096 RGBA画像で連続メモリと製品のタイル読出しを比較する。
//! 生成・全矩形の照合・バッファ確保は計測外。指定時間内の完了回数を実測する。

mod support;

use pictsumu_renderer_core::image::{Builder, ImageLike, Orientation, Rect, TileCachedImage};
use std::{
    hint::black_box,
    time::{Duration, Instant},
};
use support::{MemoryImage, WorkDir};

const EDGE: u64 = 4096;
const RECT_COUNT: usize = 10_000;
const IMAGE_SEED: u64 = 0x5049_4354_5355_4d55;
const RECT_SEED: u64 = 0x5245_4354_414e_474c;

/// 固定のアルゴリズムとシードで再現可能なSplitMix64乱数列を生成する。
struct Random(u64);
impl Random {
    /// 次の64bit乱数を得る。
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9e37_79b9_7f4a_7c15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xbf58_476d_1ce4_e5b9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94d0_49bb_1331_11eb);
        z ^ (z >> 31)
    }
}

/// 指定した上限内の正整数を環境変数から読む。未指定なら既定値。
fn setting(name: &str, default: u64, max: u64) -> u64 {
    match std::env::var(name) {
        Ok(value) => {
            let value = value.parse::<u64>().expect("expected positive integer");
            assert!((1..=max).contains(&value), "{name} must be 1..={max}");
            value
        }
        Err(std::env::VarError::NotPresent) => default,
        Err(error) => panic!("{name}: {error}"),
    }
}

/// すべてのRGBA成分を固定シードで満たす。試験専用の64 MiBの連続画像。
fn noise_image(orientation: Orientation) -> MemoryImage {
    let mut random = Random(IMAGE_SEED);
    let mut pixels = vec![0; (EDGE * EDGE * 4) as usize];
    match orientation {
        Orientation::Normal => {
            for chunk in pixels.as_chunks_mut::<8>().0 {
                chunk.copy_from_slice(&random.next().to_le_bytes());
            }
        }
        Orientation::Rotate90 => {
            // 元画像と同一の乱数順で生成し、独立した座標式で正立済みメモリへ配置する。
            for i in 0..EDGE * EDGE / 2 {
                let bytes = random.next().to_le_bytes();
                for j in 0..2 {
                    let n = i * 2 + j;
                    let (x, y) = (n % EDGE, n / EDGE);
                    let at = ((x * EDGE + EDGE - 1 - y) * 4) as usize;
                    let from = j as usize * 4;
                    pixels[at..at + 4].copy_from_slice(&bytes[from..from + 4]);
                }
            }
        }
        _ => unreachable!("unsupported benchmark orientation"),
    }
    MemoryImage::new(EDGE, EDGE, pixels)
}

/// 元画像の行を製品のBuilderに渡し、同一内容のタイル画像を構築する。
fn tiled_image(
    source: &mut impl ImageLike,
    work: &WorkDir,
    orientation: Orientation,
) -> TileCachedImage {
    let (width, height) = source.dimensions();
    let mut builder =
        Builder::new_oriented(&work.0, width, height, orientation, width * height * 4).unwrap();
    let mut row = vec![0; (width * 4) as usize];
    for y in 0..height {
        source
            .get_range(Rect::from_u64(0, y, width, y + 1).unwrap(), &mut row)
            .unwrap();
        builder.push_row(&row).unwrap();
    }
    builder.finish().unwrap()
}

/// 矩形と、呼出しに必要な出力バッファ長を保持する。
struct Request {
    rect: Rect,
    bytes: usize,
}

/// 画像内に完全に収まる10000矩形を同じシードから生成する。
/// 幅・高さは各1〜指定上限、原点はその寸法で収まる全座標から選ぶ。
fn requests(max_width: u64, max_height: u64) -> Vec<Request> {
    let mut rng = Random(RECT_SEED);
    (0..RECT_COUNT)
        .map(|_| {
            let width = rng.next() % max_width + 1;
            let height = rng.next() % max_height + 1;
            let x = rng.next() % (EDGE - width + 1);
            let y = rng.next() % (EDGE - height + 1);
            Request {
                rect: Rect::from_u64(x, y, x + width, y + height).unwrap(),
                bytes: (width * height * 4) as usize,
            }
        })
        .collect()
}

/// 全矩形でバイト完全一致を確認し、両画像を同じ順番でウォームアップする。
fn verify(
    memory: &mut impl ImageLike,
    tiled: &mut impl ImageLike,
    requests: &[Request],
    buffer: &mut [u8],
) {
    let mut other = vec![0; buffer.len()];
    for (index, request) in requests.iter().enumerate() {
        let left = &mut buffer[..request.bytes];
        let right = &mut other[..request.bytes];
        memory.get_range(request.rect, left).unwrap();
        tiled.get_range(request.rect, right).unwrap();
        assert_eq!(left, right, "request {index}: {:?}", request.rect);
    }
}

/// 計測結果。時間切れまでに完了した読出し回数・画素バイト数・実時間。
struct Result {
    count: u64,
    bytes: u64,
    elapsed: Duration,
}

/// 同一の矩形列を先頭から循環し、期限まで出力バッファの再確保なしで読出す。
/// 期限を越えた最後の読出しは回数に含めない。
fn measure(
    image: &mut impl ImageLike,
    requests: &[Request],
    buffer: &mut [u8],
    duration: Duration,
) -> Result {
    let start = Instant::now();
    let mut count = 0;
    let mut bytes = 0;
    let mut index = 0;
    let elapsed = loop {
        let request = &requests[index];
        let output = &mut buffer[..request.bytes];
        image.get_range(black_box(request.rect), output).unwrap();
        black_box(output);
        let elapsed = start.elapsed();
        if elapsed >= duration {
            break elapsed;
        }
        count += 1;
        bytes += request.bytes as u64;
        index += 1;
        if index == requests.len() {
            index = 0;
        }
    };
    Result {
        count,
        bytes,
        elapsed,
    }
}

/// 回数、実経過秒、読出し速度を表示する。
fn report(name: &str, result: &Result, duration: Duration) {
    let seconds = duration.as_secs_f64();
    println!(
        "{name}: {} reads / {seconds:.6} s = {:.0} reads/s, {:.2} MiB/s (elapsed {:.6} s)",
        result.count,
        result.count as f64 / seconds,
        result.bytes as f64 / (1024.0 * 1024.0) / seconds,
        result.elapsed.as_secs_f64()
    );
}

/// 同じ矩形列を照合してから、2種類の画像の固定時間読出しを比較する。
fn compare(
    memory: &mut impl ImageLike,
    tiled: &mut impl ImageLike,
    requests: &[Request],
    buffer: &mut [u8],
    duration: Duration,
) {
    verify(memory, tiled, requests, buffer);
    assert_eq!(memory.dimensions(), (EDGE, EDGE));
    assert_eq!(tiled.dimensions(), (EDGE, EDGE));
    println!("Verified all {} rectangles: byte-identical", requests.len());
    let flat = measure(memory, requests, buffer, duration);
    let tiles = measure(tiled, requests, buffer, duration);
    report("memory", &flat, duration);
    report("tiled", &tiles, duration);
    println!(
        "memory/tiled throughput ratio: {:.3}x",
        flat.count as f64 / tiles.count as f64
    );
}

/// cargo benchで実行する。cargo test --all-targetsでは時間計測しない。
fn main() {
    if !std::env::args().any(|arg| arg == "--bench") {
        return;
    }
    let seconds = setting("PICTSUMU_GET_RANGE_SECONDS", 5, 3600);
    let max_width = setting("PICTSUMU_GET_RANGE_MAX_WIDTH", 64, EDGE);
    let max_height = setting("PICTSUMU_GET_RANGE_MAX_HEIGHT", 64, EDGE);
    let orientation = match std::env::var("PICTSUMU_GET_RANGE_ORIENTATION").as_deref() {
        Ok("90") => Orientation::Rotate90,
        Ok("0") | Err(std::env::VarError::NotPresent) => Orientation::Normal,
        _ => panic!("PICTSUMU_GET_RANGE_ORIENTATION must be 0 or 90"),
    };
    let work = WorkDir::new("Get-range");
    let mut source = noise_image(Orientation::Normal);
    let mut tiled = tiled_image(&mut source, &work, orientation);
    let mut memory = if orientation == Orientation::Normal {
        source
    } else {
        drop(source);
        noise_image(orientation)
    };
    let requests = requests(max_width, max_height);
    let mut buffer = vec![0; (max_width * max_height * 4) as usize];
    let avg_bytes =
        requests.iter().map(|r| r.bytes as u64).sum::<u64>() as f64 / requests.len() as f64;
    println!(
        "image={EDGE}x{EDGE} RGBA8, image_seed={IMAGE_SEED:#018x}, rect_seed={RECT_SEED:#018x}, requests={}, size=1..={max_width} x 1..={max_height}, mean_bytes={avg_bytes:.2}, duration={seconds}s/backend, orientation={orientation:?}, storage=preoriented",
        requests.len()
    );
    let duration = Duration::from_secs(seconds);
    // 計測は正立済み画素の直接読出しのみ。タイル生成・回転は計測外。
    compare(&mut memory, &mut tiled, &requests, &mut buffer, duration);
}
