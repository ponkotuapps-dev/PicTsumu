//! Recover known files only while holding exclusive preview ownership.
use std::{fs, io, path::Path};

/// 排他ロック下で既知のプレビュー作業ファイルを回収し、回収できたか返す。
pub fn recover(directory: &Path) -> io::Result<bool> {
    if !matches!(fs::symlink_metadata(directory), Ok(m) if m.is_dir() && !m.file_type().is_symlink())
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "invalid preview directory",
        ));
    }
    let name = directory
        .file_name()
        .and_then(|name| name.to_str())
        .unwrap_or("");
    if !name
        .strip_prefix(".preview-")
        .is_some_and(|suffix| !suffix.is_empty() && suffix.bytes().all(|c| c.is_ascii_digit()))
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "invalid preview directory name",
        ));
    }
    let marker = directory.join("owner.lock");
    let owner = match crate::preview_lock::acquire_exclusive(&marker) {
        Ok(owner) => owner,
        Err(error)
            if matches!(
                error.kind(),
                io::ErrorKind::WouldBlock
                    | io::ErrorKind::NotFound
                    | io::ErrorKind::InvalidData
                    | io::ErrorKind::InvalidInput
            ) =>
        {
            return Ok(false)
        }
        Err(error) => return Err(error),
    };
    let renders = pictsumu_renderer_core::work::render_recovery::recover_render_stores(directory)?;
    let outputs = pictsumu_renderer_core::work::output_recovery::recover(directory)?;
    if renders.errors != 0 || outputs.errors != 0 {
        return Err(io::Error::other("failed to recover preview renderer files"));
    }
    if renders.skipped != 0 || outputs.skipped != 0 {
        return Ok(false);
    }
    let mut preview = None;
    for entry in fs::read_dir(directory)? {
        let entry = entry?;
        let name = entry.file_name();
        if name == "owner.lock" || name == "preview.webp" {
            if !matches!(entry.file_type(), Ok(kind) if kind.is_file() && !kind.is_symlink()) {
                return Ok(false);
            }
            if name == "preview.webp" {
                preview = Some(entry.path());
            }
        } else {
            return Ok(false);
        }
    }
    if let Some(path) = preview {
        fs::remove_file(path)?;
    }
    fs::remove_file(marker)?;
    // Windows keeps a deleted marker pending until its last handle is closed.
    // Its name can no longer be opened; an earlier open handle keeps directory
    // removal from succeeding until that handle also closes.
    #[cfg(windows)]
    drop(owner);
    fs::remove_dir(directory)?;
    #[cfg(not(windows))]
    drop(owner);
    Ok(true)
}
