//! Windows のハンドル指定削除。回収経路には未接続。
use std::{
    fs::{File, OpenOptions},
    io,
    os::windows::{
        fs::{MetadataExt, OpenOptionsExt},
        io::AsRawHandle,
    },
    path::Path,
};
use windows_sys::Win32::Foundation::{GENERIC_READ, GENERIC_WRITE};
use windows_sys::Win32::Storage::FileSystem::{
    FileDispositionInfo, SetFileInformationByHandle, DELETE, FILE_ATTRIBUTE_REPARSE_POINT,
    FILE_DISPOSITION_INFO, FILE_FLAG_BACKUP_SEMANTICS, FILE_FLAG_OPEN_REPARSE_POINT,
    FILE_READ_ATTRIBUTES, FILE_SHARE_READ, FILE_SHARE_WRITE,
};

/// 削除対象のハンドル。親パスの保護・所有者照合は呼出し側の責任。
pub struct DeletionHandle(File);

impl DeletionHandle {
    /// 検査済みディレクトリのハンドルを受け取る。DELETE アクセスが必要。
    pub(crate) fn from_guarded_directory(file: File) -> io::Result<Self> {
        let metadata = file.metadata()?;
        if metadata.file_attributes() & FILE_ATTRIBUTE_REPARSE_POINT != 0 || !metadata.is_dir() {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "unexpected deletion directory",
            ));
        }
        Ok(Self(file))
    }
    /// reparse point を拒否し、要求された種類のファイルまたはディレクトリを開く。
    pub fn open(path: &Path, directory: bool) -> io::Result<Self> {
        Self::open_access(path, directory, DELETE | FILE_READ_ATTRIBUTES)
    }

    /// 読込み・排他ロックと削除を同じマーカーハンドルで行う。
    pub fn open_marker(path: &Path) -> io::Result<Self> {
        Self::open_access(path, false, DELETE | GENERIC_READ | GENERIC_WRITE)
    }

    /// マーカーの内容照合やロックに使うハンドル。
    pub fn file(&self) -> &File {
        &self.0
    }

    /// 指定アクセス権で削除対象を開き、ファイル種別を検証する。
    fn open_access(path: &Path, directory: bool, access: u32) -> io::Result<Self> {
        let file = OpenOptions::new()
            .access_mode(access)
            .share_mode(FILE_SHARE_READ | FILE_SHARE_WRITE)
            .custom_flags(FILE_FLAG_BACKUP_SEMANTICS | FILE_FLAG_OPEN_REPARSE_POINT)
            .open(path)?;
        let metadata = file.metadata()?;
        if metadata.file_attributes() & FILE_ATTRIBUTE_REPARSE_POINT != 0
            || (directory && !metadata.is_dir())
            || (!directory && !metadata.is_file())
        {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "unexpected deletion target",
            ));
        }
        Ok(Self(file))
    }

    /// 開いた対象を削除指定し、ハンドルを閉じる。非空ディレクトリは失敗する。
    pub fn delete(self) -> io::Result<()> {
        self.mark_delete()
    }

    /// ハンドルを保持したまま削除指定する。失敗時も対象を保持し続けられる。
    pub(crate) fn mark_delete(&self) -> io::Result<()> {
        let info = FILE_DISPOSITION_INFO { DeleteFile: true };
        let result = unsafe {
            SetFileInformationByHandle(
                self.0.as_raw_handle().cast(),
                FileDispositionInfo,
                (&info as *const FILE_DISPOSITION_INFO).cast(),
                std::mem::size_of::<FILE_DISPOSITION_INFO>() as u32,
            )
        };
        if result == 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    //! Windows の検査済みハンドルによる削除とロック保持を検証する。
    use super::*;
    use std::fs;
    /// Test case: Deletes only opened file and rejects nonempty directory.
    #[test]
    fn deletes_only_opened_file_and_rejects_nonempty_directory() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-windows-delete-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let file = root.join("temporary");
        let keep = root.join("keep");
        fs::write(&file, b"temporary").unwrap();
        fs::write(&keep, b"keep").unwrap();
        assert!(DeletionHandle::open(&root, true).unwrap().delete().is_err());
        let held = DeletionHandle::open(&file, false).unwrap();
        assert!(fs::rename(&file, root.join("renamed")).is_err());
        held.delete().unwrap();
        assert!(!file.exists());
        assert_eq!(fs::read(&keep).unwrap(), b"keep");
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Marker lock and delete share one handle.
    #[test]
    fn marker_lock_and_delete_share_one_handle() {
        let root = std::env::temp_dir().join(format!(
            "pictsumu-windows-marker-delete-{}",
            std::process::id()
        ));
        fs::create_dir(&root).unwrap();
        let marker = root.join("owner.lock");
        fs::write(&marker, b"owner").unwrap();
        let held = DeletionHandle::open_marker(&marker).unwrap();
        held.file().try_lock().unwrap();
        let other = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&marker)
            .unwrap();
        assert!(other.try_lock().is_err());
        drop(other);
        held.delete().unwrap();
        assert!(!marker.exists());
        fs::remove_dir(root).unwrap();
    }
}
