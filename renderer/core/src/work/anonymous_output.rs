//! Linux の名前のない一時出力。製品の保存経路にはまだ接続していない。
use std::{
    ffi::CString,
    fs::File,
    io,
    os::{
        fd::{AsRawFd, FromRawFd},
        unix::ffi::OsStrExt,
    },
    path::Path,
};

extern "C" {
    /// 公開前に名前のない一時出力ファイルを開く C API。
    fn pictsumu_open_anonymous_output(directory: *const std::ffi::c_char) -> std::ffi::c_int;
    /// 一時出力を既存ファイルを置換せず公開する C API。
    fn pictsumu_publish_anonymous_output(
        fd: std::ffi::c_int,
        target: *const std::ffi::c_char,
    ) -> std::ffi::c_int;
}

/// Unix パスを NUL 終端の C 文字列に変換する。
fn native(path: &Path) -> io::Result<CString> {
    CString::new(path.as_os_str().as_bytes())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "path contains NUL"))
}

/// 名前のないファイルを保持する。未公開のまま閉じると OS が回収する。
pub struct AnonymousOutput(File);

impl AnonymousOutput {
    /// 出力先と同じディレクトリのファイルシステムに作る。
    pub fn create(directory: &Path) -> io::Result<Self> {
        let directory = native(directory)?;
        let fd = unsafe { pictsumu_open_anonymous_output(directory.as_ptr()) };
        if fd < 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(Self(unsafe { File::from_raw_fd(fd) }))
    }

    /// 出力の書き込み先。
    pub fn file(&self) -> &File {
        &self.0
    }

    /// 出力を同期し、既存ファイルを置き換えずに公開する。
    pub fn publish(&self, output: &Path) -> io::Result<()> {
        self.0.sync_all()?;
        self.publish_synced(output)
    }

    /// ファイルの同期が済んだ後に名前を公開する。
    pub(crate) fn publish_synced(&self, output: &Path) -> io::Result<()> {
        let output = native(output)?;
        if unsafe { pictsumu_publish_anonymous_output(self.0.as_raw_fd(), output.as_ptr()) } != 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    //! 匿名一時ファイルの未公開性と既存ファイルを置換しない公開を検証する。
    use super::*;
    use std::{fs, io::Write};

    /// Test case: Unpublished file is invisible and release preserves existing target.
    #[test]
    fn unpublished_file_is_invisible_and_release_preserves_existing_target() {
        let root = std::env::temp_dir().join(format!("pictsumu-anonymous-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let output = AnonymousOutput::create(&root).unwrap();
        output.file().write_all(b"partial").unwrap();
        assert_eq!(fs::read_dir(&root).unwrap().count(), 0);
        let target = root.join("existing");
        fs::write(&target, b"original").unwrap();
        assert!(output.publish(&target).is_err());
        drop(output);
        assert_eq!(fs::read(&target).unwrap(), b"original");
        fs::remove_dir_all(root).unwrap();
    }

    /// Test case: Publishes without replacing an existing image.
    #[test]
    #[ignore = "requires a filesystem and execution environment supporting O_TMPFILE publication"]
    fn publishes_without_replacing_an_existing_image() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-anonymous-publish-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let target = root.join("image.png");
        let output = AnonymousOutput::create(&root).unwrap();
        output.file().write_all(b"completed").unwrap();
        output.publish(&target).unwrap();
        drop(output);
        assert_eq!(fs::read(&target).unwrap(), b"completed");
        let second = AnonymousOutput::create(&root).unwrap();
        second.file().write_all(b"replacement").unwrap();
        assert_eq!(
            second.publish(&target).unwrap_err().kind(),
            io::ErrorKind::AlreadyExists
        );
        drop(second);
        assert_eq!(fs::read(&target).unwrap(), b"completed");
        assert_eq!(fs::read_dir(&root).unwrap().count(), 1);
        fs::remove_dir_all(root).unwrap();
    }
}
