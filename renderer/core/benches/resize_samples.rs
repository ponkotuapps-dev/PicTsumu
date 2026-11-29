//! 実サンプルの Lanczos 3 リサイズを入力のデコードと分離して計測する。
//! メモリ入力と製品タイル入力を比較する。どちらも出力は製品のタイルストア。

use criterion::{
    criterion_group, criterion_main, measurement::WallTime, BenchmarkGroup, BenchmarkId, Criterion,
    SamplingMode, Throughput,
};
use pictsumu_renderer_core::image::{load_any_image, resized, ImageLike, LoadedImage, Rect};
use std::{
    fs::File,
    hint::black_box,
    path::{Path, PathBuf},
    time::Duration,
};

const DISK_BUDGET: u64 = 128 * 1024 * 1024;
const ROW_BUDGET: u64 = 64 * 1024 * 1024;
mod support;
use support::{MemoryImage, WorkDir, MEMORY_INPUT_BUDGET};

/// 入力の種類・寸法と出力寸法を固定した、比較可能な計測条件。
struct Case {
    name: &'static str,
    file: &'static str,
    input: (u64, u64),
    output: (u64, u64),
}

const CASES: &[Case] = &[
    Case {
        name: "cats-identity",
        file: "cats/01.png",
        input: (1536, 1024),
        output: (1536, 1024),
    },
    Case {
        name: "cats-half",
        file: "cats/01.png",
        input: (1536, 1024),
        output: (768, 512),
    },
    Case {
        name: "cats-eighth",
        file: "cats/01.png",
        input: (1536, 1024),
        output: (192, 128),
    },
    Case {
        name: "cats-upscale",
        file: "cats/01.png",
        input: (1536, 1024),
        output: (1920, 1280),
    },
    Case {
        name: "cats-anisotropic",
        file: "cats/01.png",
        input: (1536, 1024),
        output: (1024, 256),
    },
    Case {
        name: "anime-half",
        file: "anime/01.png",
        input: (1199, 1312),
        output: (600, 656),
    },
    Case {
        name: "emoji-half",
        file: "emoji/02.png",
        input: (1312, 1199),
        output: (656, 600),
    },
    Case {
        name: "flowers-half",
        file: "flowers/02.png",
        input: (1024, 1536),
        output: (512, 768),
    },
    Case {
        name: "events-half",
        file: "events/01.png",
        input: (1536, 1024),
        output: (768, 512),
    },
    Case {
        name: "review-jpeg-half",
        file: "review/cats.jpg",
        input: (1200, 900),
        output: (600, 450),
    },
];

/// デコード済みの入力を行単位で取り込み、試験専用メモリ上限を守る。
fn memory_from_image(source: &mut impl ImageLike) -> MemoryImage {
    let (width, height) = source.dimensions();
    let bytes = width
        .checked_mul(height)
        .and_then(|n| n.checked_mul(4))
        .filter(|&n| n <= MEMORY_INPUT_BUDGET)
        .expect("sample exceeds benchmark memory input budget") as usize;
    let row_bytes = width as usize * 4;
    let mut pixels = vec![0; bytes];
    for y in 0..height {
        let start = y as usize * row_bytes;
        source
            .get_range(
                Rect::from_u64(0, y, width, y + 1).unwrap(),
                &mut pixels[start..start + row_bytes],
            )
            .expect("read sample row");
    }
    MemoryImage::new(width, height, pixels)
}

/// Git 管理外の samples ディレクトリを解決する。別配置のサンプルも指定できる。
fn samples_dir() -> PathBuf {
    std::env::var_os("PICTSUMU_BENCH_SAMPLES")
        .map(PathBuf::from)
        .unwrap_or_else(|| Path::new(env!("CARGO_MANIFEST_DIR")).join("../../samples"))
}

/// 本番デコーダーで入力を準備し、再現性のために入力寸法を確認する。
fn load_sample(case: &Case, samples: &Path, work: &Path) -> LoadedImage {
    let path = samples.join(case.file);
    let file = File::open(&path).unwrap_or_else(|error| {
        panic!(
            "Cannot open sample {}: {error}; set PICTSUMU_BENCH_SAMPLES if necessary",
            path.display()
        )
    });
    let image = load_any_image(&file, work, DISK_BUDGET, ROW_BUDGET, None)
        .unwrap_or_else(|error| panic!("Cannot decode sample {}: {error}", path.display()));
    assert_eq!(
        image.dimensions(),
        case.input,
        "sample dimensions changed: {}",
        path.display()
    );
    image
}

/// 指定された入力表現に対するリサイズを計測する。出力の確保・書込み・回収も含む。
fn measure(c: &mut Criterion, backend: &str, samples: &Path, work: &Path) {
    let mut group = c.benchmark_group(backend);
    group
        .sample_size(10)
        .sampling_mode(SamplingMode::Flat)
        .warm_up_time(Duration::from_secs(1))
        .measurement_time(Duration::from_secs(3));
    for case in CASES {
        // デコードとメモリへの読込みは計測区間の外側。
        let mut tiled = load_sample(case, samples, work);
        if backend == "resize_memory" {
            measure_case(&mut group, case, &mut memory_from_image(&mut tiled), work);
        } else {
            measure_case(&mut group, case, &mut tiled, work);
        }
    }
    group.finish();
}

/// 入力の具体型でリサイズを呼び出し、動的ディスパッチを計測に持ち込まない。
fn measure_case(
    group: &mut BenchmarkGroup<'_, WallTime>,
    case: &Case,
    source: &mut impl ImageLike,
    work: &Path,
) {
    let (width, height) = case.output;
    let id = BenchmarkId::new(
        case.name,
        format!("{}x{}-{}x{}", case.input.0, case.input.1, width, height),
    );
    group.throughput(Throughput::Elements(width * height));
    group.bench_function(id, |b| {
        b.iter(|| {
            let output = resized(
                source,
                black_box(width),
                black_box(height),
                work,
                DISK_BUDGET,
                ROW_BUDGET,
                None,
            )
            .expect("resize sample");
            assert_eq!(output.dimensions(), (width, height));
            drop(black_box(output));
        })
    });
}

/// 両入力表現の計測を同一の専用作業領域で実行する。
fn resize_samples(c: &mut Criterion) {
    let samples = samples_dir();
    let work = WorkDir::new("Resize");
    measure(c, "resize_memory", &samples, &work.0);
    measure(c, "resize_tiled", &samples, &work.0);
}

criterion_group!(benches, resize_samples);
criterion_main!(benches);
