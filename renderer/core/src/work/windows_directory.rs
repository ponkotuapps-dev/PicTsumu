//! Windows で staging 自体の識別情報を開いたハンドルから取得する。
use super::output_journal::StageIdentity;
use std::{
    fs::{File, OpenOptions},
    io,
    os::windows::{fs::OpenOptionsExt, io::AsRawHandle},
    path::Path,
};

use windows_sys::Win32::Foundation::{ERROR_NO_MORE_FILES, GENERIC_READ};
use windows_sys::Win32::Storage::FileSystem::{
    FileIdBothDirectoryInfo, FileIdBothDirectoryRestartInfo, GetFileInformationByHandle,
    GetFileInformationByHandleEx, BY_HANDLE_FILE_INFORMATION, DELETE, FILE_ATTRIBUTE_DIRECTORY,
    FILE_ATTRIBUTE_REPARSE_POINT, FILE_FLAG_BACKUP_SEMANTICS, FILE_FLAG_OPEN_REPARSE_POINT,
    FILE_ID_BOTH_DIR_INFO, FILE_SHARE_READ, FILE_SHARE_WRITE,
};

/// 保持中のハンドルから列挙し、指定された通常ファイル以外がないか確認する。
pub(crate) fn has_only_files(directory: &File, allowed: &[&str]) -> io::Result<bool> {
    use std::{ffi::OsString, os::windows::ffi::OsStringExt};
    let mut buffer = [0u64; 2048];
    let bytes = buffer.len() * std::mem::size_of::<u64>();
    let header = std::mem::offset_of!(FILE_ID_BOTH_DIR_INFO, FileName);
    let mut restart = true;
    loop {
        let class = if restart {
            FileIdBothDirectoryRestartInfo
        } else {
            FileIdBothDirectoryInfo
        };
        let result = unsafe {
            GetFileInformationByHandleEx(
                directory.as_raw_handle().cast(),
                class,
                buffer.as_mut_ptr().cast(),
                bytes as u32,
            )
        };
        if result == 0 {
            let error = io::Error::last_os_error();
            return if error.raw_os_error() == Some(ERROR_NO_MORE_FILES as i32) {
                Ok(true)
            } else {
                Err(error)
            };
        }
        restart = false;
        let mut offset = 0usize;
        loop {
            if offset
                .checked_add(std::mem::size_of::<FILE_ID_BOTH_DIR_INFO>())
                .is_none_or(|end| end > bytes)
            {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "invalid directory entry header",
                ));
            }
            let entry = unsafe {
                &*(buffer
                    .as_ptr()
                    .cast::<u8>()
                    .add(offset)
                    .cast::<FILE_ID_BOTH_DIR_INFO>())
            };
            let length = entry.FileNameLength as usize;
            let end = offset
                .checked_add(header)
                .and_then(|v| v.checked_add(length));
            if !length.is_multiple_of(2) || end.is_none_or(|end| end > bytes) {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "invalid directory entry name",
                ));
            }
            let name = unsafe {
                std::slice::from_raw_parts(
                    buffer
                        .as_ptr()
                        .cast::<u8>()
                        .add(offset + header)
                        .cast::<u16>(),
                    length / 2,
                )
            };
            let name = OsString::from_wide(name);
            if name != "."
                && name != ".."
                && (!allowed.iter().any(|value| name == *value)
                    || entry.FileAttributes
                        & (FILE_ATTRIBUTE_DIRECTORY | FILE_ATTRIBUTE_REPARSE_POINT)
                        != 0)
            {
                return Ok(false);
            }
            let next = entry.NextEntryOffset as usize;
            if next == 0 {
                break;
            }
            if next < header + length
                || !next.is_multiple_of(8)
                || offset.checked_add(next).is_none_or(|v| v >= bytes)
            {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "invalid directory entry offset",
                ));
            }
            offset += next;
        }
    }
}

/// 末尾が reparse point なら拒否する。親要素の安全な解決は別途必要。
pub(crate) fn open_with_identity(path: &Path) -> io::Result<(File, StageIdentity)> {
    open_directory(path, false, false)
}

/// 各親の最終要素を検査し、名前変更・削除を許可しないハンドルを保持する。
pub(crate) fn open_guarded_path(path: &Path) -> io::Result<(Vec<File>, StageIdentity)> {
    if !path.is_absolute() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "directory path must be absolute",
        ));
    }
    let mut directories = Vec::new();
    let mut identity = None;
    for ancestor in path.ancestors().collect::<Vec<_>>().into_iter().rev() {
        let (file, current) = open_directory(ancestor, true, ancestor == path)?;
        directories.push(file);
        identity = Some(current);
    }
    Ok((
        directories,
        identity.ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "empty path"))?,
    ))
}

/// Windows ディレクトリを再解析ポイントの検査付きで開く。
fn open_directory(
    path: &Path,
    guard_name: bool,
    delete: bool,
) -> io::Result<(File, StageIdentity)> {
    let mut options = OpenOptions::new();
    options
        .read(true)
        .custom_flags(FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OPEN_REPARSE_POINT);
    if guard_name {
        options.share_mode(FILE_SHARE_READ | FILE_SHARE_WRITE);
    }
    if delete {
        options.access_mode(GENERIC_READ | DELETE);
    }
    let file = options.open(path)?;
    let info = file_information(&file)?;
    if info.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT != 0
        || info.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY == 0
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "staging is not a real directory",
        ));
    }
    Ok((file, identity_from_info(&info)))
}

/// 開いたファイルのボリュームとファイル識別子を取得する。
pub(crate) fn file_identity(file: &File) -> io::Result<StageIdentity> {
    Ok(identity_from_info(&file_information(file)?))
}

/// Windows ファイルハンドルの属性と識別情報を取得する。
fn file_information(file: &File) -> io::Result<BY_HANDLE_FILE_INFORMATION> {
    let mut info: BY_HANDLE_FILE_INFORMATION = unsafe { std::mem::zeroed() };
    if unsafe { GetFileInformationByHandle(file.as_raw_handle().cast(), &mut info) } == 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(info)
}

/// 取得済みファイル情報から作業領域の識別子を組み立てる。
fn identity_from_info(info: &BY_HANDLE_FILE_INFORMATION) -> StageIdentity {
    StageIdentity {
        device: u64::from(info.dwVolumeSerialNumber),
        inode: (u64::from(info.nFileIndexHigh) << 32) | u64::from(info.nFileIndexLow),
    }
}

#[cfg(test)]
mod tests {
    //! Windows ディレクトリハンドルの名前変更防止・識別と再解析ポイントを検証する。
    use super::*;
    use std::fs;

    /// Test case: Guarded directories cannot be renamed until handles close.
    #[test]
    fn guarded_directories_cannot_be_renamed_until_handles_close() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-windows-guard-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let parent = root.join("parent");
        let stage = parent.join("stage");
        fs::create_dir(&parent).unwrap();
        fs::create_dir(&stage).unwrap();
        let (guards, identity) = open_guarded_path(&stage).unwrap();
        let (_, actual) = open_with_identity(&stage).unwrap();
        assert_eq!(
            (identity.device, identity.inode),
            (actual.device, actual.inode)
        );
        assert!(fs::rename(&parent, root.join("moved")).is_err());
        assert!(fs::rename(&stage, parent.join("other")).is_err());
        drop(guards);
        fs::rename(&parent, root.join("moved")).unwrap();
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Guarded empty stage can be deleted by its handle.
    #[test]
    fn guarded_empty_stage_can_be_deleted_by_its_handle() {
        let root = std::env::temp_dir().join(format!(
            "pictsumu-windows-stage-delete-{}",
            std::process::id()
        ));
        fs::create_dir(&root).unwrap();
        let stage = root.join("stage");
        fs::create_dir(&stage).unwrap();
        let (mut guards, _) = open_guarded_path(&stage).unwrap();
        let stage_handle = super::super::windows_delete::DeletionHandle::from_guarded_directory(
            guards.pop().unwrap(),
        )
        .unwrap();
        stage_handle.delete().unwrap();
        assert!(!stage.exists());
        drop(guards);
        fs::remove_dir(root).unwrap();
    }

    /// Test case: Marker and parent reparse points are not followed.
    #[test]
    #[ignore = "requires Windows symlink creation permission; run explicitly"]
    fn marker_and_parent_reparse_points_are_not_followed() {
        use std::os::windows::fs::{symlink_dir, symlink_file};
        let root =
            std::env::temp_dir().join(format!("pictsumu-windows-links-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let real = root.join("real");
        fs::create_dir(&real).unwrap();
        let stage = real.join("stage");
        fs::create_dir(&stage).unwrap();
        let target = root.join("target");
        fs::write(&target, b"preserve").unwrap();
        let marker = stage.join("marker");
        symlink_file(&target, &marker).expect("test requires Windows symlink creation permission");
        assert!(super::super::windows_delete::DeletionHandle::open_marker(&marker).is_err());
        fs::remove_file(&marker).unwrap();
        let link = root.join("link");
        symlink_dir(&real, &link).unwrap();
        assert!(open_guarded_path(&link.join("stage")).is_err());
        assert_eq!(fs::read(&target).unwrap(), b"preserve");
        fs::remove_dir(link).unwrap();
        fs::remove_dir_all(root).unwrap();
    }
}
