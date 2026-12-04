//! 同じ行や近い将来の行で必要になる小さな非インターレースPNGを有界並列でデコードする。
//! 大画像・JPEG・WebP・Adam7は従来どおり逐次処理し、ディスク予算を共有する。
use super::{draw::Command, execute::RenderEvent};
use crate::{image::LoadedImage, CancelToken};
use std::{
    fs::File,
    io::{self, Read, Seek, SeekFrom},
    path::Path,
};

pub(super) type ActiveImage = Option<(LoadedImage, u64)>;

// 並列化の追加資源を小画像に制限する。個々のデコーダーは従来と同じ検証を行う。
// Androidの512MB環境ではさらに小さい組に制限する。
#[cfg(target_os = "android")]
const MAX_PARALLEL_PNGS: usize = 4;
#[cfg(not(target_os = "android"))]
const MAX_PARALLEL_PNGS: usize = 8;
#[cfg(target_os = "android")]
const MAX_PARALLEL_STORAGE: u64 = 36 * 1024 * 1024;
#[cfg(not(target_os = "android"))]
const MAX_PARALLEL_STORAGE: u64 = 64 * 1024 * 1024;
#[cfg(target_os = "android")]
const MAX_PARALLEL_FILES: u64 = 32 * 1024 * 1024;
#[cfg(not(target_os = "android"))]
const MAX_PARALLEL_FILES: u64 = 64 * 1024 * 1024;
const MAX_PARALLEL_PNG_PIXELS: u64 = 4 * 1024 * 1024;
const MAX_PARALLEL_PNG_FILE: u64 = 16 * 1024 * 1024;
const MAX_PARALLEL_PNG_EDGE: u64 = 4096;

/// 物理環境の利用可能CPU数を超えない並列数。1コアでは従来の逐次処理になる。
pub(super) fn worker_limit() -> usize {
    std::thread::available_parallelism()
        .map_or(1, |n| n.get())
        .min(MAX_PARALLEL_PNGS)
}

/// IHDRの先頭だけをスケジューリング用のヒントとして読み、実際の検証はload_pngに委ねる。
/// 非インターレースのため、転置しても固定タイルの必要バイト数は同じになる。
fn small_png_storage_hint(input: &mut File, row_budget: u64) -> io::Result<Option<u64>> {
    if input.metadata()?.len() > MAX_PARALLEL_PNG_FILE {
        return Ok(None);
    }
    let mut header = [0u8; 29];
    input.seek(SeekFrom::Start(0))?;
    let result = input.read_exact(&mut header);
    input.seek(SeekFrom::Start(0))?;
    if let Err(error) = result {
        return if error.kind() == io::ErrorKind::UnexpectedEof {
            Ok(None)
        } else {
            Err(error)
        };
    }
    if &header[..16] != b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR" || header[28] != 0 {
        return Ok(None);
    }
    let w = u64::from(u32::from_be_bytes(header[16..20].try_into().unwrap()));
    let h = u64::from(u32::from_be_bytes(header[20..24].try_into().unwrap()));
    if w == 0
        || h == 0
        || w > MAX_PARALLEL_PNG_EDGE
        || h > MAX_PARALLEL_PNG_EDGE
        || w * h > MAX_PARALLEL_PNG_PIXELS
        || w * 4 > row_budget
    {
        return Ok(None);
    }
    Ok(Some(crate::image::storage_bytes(w, h)?))
}

/// デコード済みの画像を描画命令のスロットへ格納し、元の予算・警告処理を維持する。
fn activate(
    active: &mut ActiveImage,
    image: LoadedImage,
    used: &mut u64,
    budget: u64,
    cancel: &CancelToken,
    event: &mut impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    for &warning in image.color_warnings() {
        event(RenderEvent::Warning(warning));
        cancel.check()?;
    }
    let (w, h) = image.dimensions();
    let size = crate::image::storage_bytes(w, h)?;
    *used = used
        .checked_add(size)
        .filter(|n| *n <= budget)
        .ok_or_else(|| io::Error::other("source disk budget exceeded"))?;
    *active = Some((image, size));
    Ok(())
}

/// ワーカー内でCコーデックの診断を捕捉し、呼出しスレッドから順に配信できるようにする。
fn decode_small_png(
    input: &File,
    work_parent: &Path,
    budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
) -> (io::Result<LoadedImage>, Vec<String>) {
    let mut logs = Vec::new();
    let result = crate::codecs::diagnostics::capture(
        &mut |event| {
            if let RenderEvent::Log(message) = event {
                logs.push(message.to_owned());
            }
        },
        |_| crate::image::load_png(input, work_parent, budget, row_budget, Some(cancel)),
    );
    (result, logs)
}

/// 並列候補の開いたハンドルと、確保するタイル領域。
struct Candidate {
    index: usize,
    file: File,
    optional: bool,
    bytes: u64,
}

/// 並列対象の組を作る。先読み候補は開始行の順序どおり、途中を飛ばさない。
fn parallel_candidates(
    commands: &[Command],
    required: &[usize],
    prefetch: &[usize],
    remaining: u64,
    row_budget: u64,
    worker_limit: usize,
) -> io::Result<Option<Vec<Candidate>>> {
    let mut batch = Vec::new();
    let mut bytes = 0u64;
    let mut files = 0u64;
    for (index, optional) in required
        .iter()
        .map(|&i| (i, false))
        .chain(prefetch.iter().map(|&i| (i, true)))
        .take(worker_limit)
    {
        let Command::Image { path, .. } = &commands[index] else {
            unreachable!("pending source is an image");
        };
        let mut file = match File::open(path) {
            Ok(file) => file,
            Err(error) if !optional && batch.is_empty() => return Err(error),
            Err(_) => break,
        };
        let hint = small_png_storage_hint(&mut file, row_budget);
        let hint = match hint {
            Ok(hint) => hint,
            Err(error) if !optional && batch.is_empty() => return Err(error),
            Err(_) => break,
        };
        let Some(size) = hint else { break };
        let len = match file.metadata() {
            Ok(metadata) => metadata.len(),
            Err(error) if !optional && batch.is_empty() => return Err(error),
            Err(_) => break,
        };
        if bytes + size > remaining.min(MAX_PARALLEL_STORAGE) || files + len > MAX_PARALLEL_FILES {
            break;
        }
        bytes += size;
        files += len;
        batch.push(Candidate {
            index,
            file,
            optional,
            bytes: size,
        });
    }
    Ok((batch.len() >= 2).then_some(batch))
}

/// 固定上限内の小PNGをデコードし終えてから、呼出しスレッドへ結果を渡す。
fn decode_batch(
    batch: &[Candidate],
    work_parent: &Path,
    row_budget: u64,
    cancel: &CancelToken,
) -> io::Result<Vec<(io::Result<LoadedImage>, Vec<String>)>> {
    std::thread::scope(|scope| {
        let mut workers = Vec::new();
        let decode = |item: &Candidate| {
            decode_small_png(&item.file, work_parent, item.bytes, row_budget, cancel)
        };
        let (last, rest) = batch.split_last().expect("nonempty batch");
        for item in rest {
            workers.push(
                std::thread::Builder::new()
                    .name("pictsumu-png".into())
                    .spawn_scoped(scope, move || decode(item))?,
            );
        }
        let last_result = decode(last);
        let mut results = Vec::new();
        for worker in workers {
            results.push(
                worker
                    .join()
                    .map_err(|_| io::Error::other("PNG decoder thread panicked"))?,
            );
        }
        results.push(last_result);
        Ok(results)
    })
}

/// 現在行で必要になった画像を順番に読み込む。互いに独立な小PNGだけを並列化する。
#[allow(clippy::too_many_arguments)]
pub(super) fn load_new_sources(
    commands: &[Command],
    pending: &[usize],
    prefetch: &[usize],
    worker_limit: usize,
    active: &mut [ActiveImage],
    used: &mut u64,
    work_parent: &Path,
    budget: u64,
    row_budget: u64,
    cancel: &CancelToken,
    event: &mut impl FnMut(RenderEvent<'_>),
) -> io::Result<()> {
    let mut pending = pending;
    while !pending.is_empty() {
        cancel.check()?;
        let remaining = budget
            .checked_sub(*used)
            .ok_or_else(|| io::Error::other("source disk budget exceeded"))?;
        let group = &pending[..pending.len().min(worker_limit)];
        let lookahead = if group.len() < worker_limit {
            prefetch
        } else {
            &[]
        };
        if group.len() + lookahead.len() >= 2 {
            if let Some(batch) = parallel_candidates(
                commands,
                group,
                lookahead,
                remaining,
                row_budget,
                worker_limit,
            )? {
                let required_count = batch.iter().filter(|item| !item.optional).count();
                let results = decode_batch(&batch, work_parent, row_budget, cancel)?;
                let mut prefetch_failed = false;
                for (item, (result, logs)) in batch.into_iter().zip(results) {
                    // 先読み失敗後にさらに先の画像を保持すると予算を圧迫するため、後続も破棄する。
                    if item.optional && (prefetch_failed || result.is_err()) {
                        cancel.check()?;
                        prefetch_failed = true;
                        continue;
                    }
                    for message in logs {
                        event(RenderEvent::Log(&message));
                    }
                    activate(
                        &mut active[item.index],
                        result?,
                        used,
                        budget,
                        cancel,
                        event,
                    )?;
                }
                pending = &pending[required_count..];
                continue;
            }
        }
        // 対象外の形式・サイズ・予算不足では従来の逐次デコード。その次から再度並列化を試す。
        let i = pending[0];
        let Command::Image { path, .. } = &commands[i] else {
            unreachable!("pending source is an image");
        };
        let image = crate::image::load_any_image(
            &File::open(path)?,
            work_parent,
            remaining,
            row_budget,
            Some(cancel),
        )?;
        activate(&mut active[i], image, used, budget, cancel, event)?;
        pending = &pending[1..];
    }
    Ok(())
}
