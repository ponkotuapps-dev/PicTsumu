//! 共有保存先の回収で用いる、リンクをたどらない Linux ディレクトリハンドル。
use std::{
    ffi::CString,
    fs::File,
    io,
    os::{
        fd::{AsRawFd, FromRawFd},
        unix::ffi::OsStrExt,
    },
    path::{Component, Path},
};

extern "C" {
    /// 検証済み staging ディレクトリを開くネイティブ API。
    fn pictsumu_open_staging_directory(path: *const std::ffi::c_char) -> std::ffi::c_int;
    /// シンボリックリンクをたどらずディレクトリを開くネイティブ API。
    fn pictsumu_open_directory_no_symlinks(path: *const std::ffi::c_char) -> std::ffi::c_int;
    /// 親ハンドル相対で子ディレクトリを開くネイティブ API。
    fn pictsumu_open_child_directory(
        parent_fd: std::ffi::c_int,
        name: *const std::ffi::c_char,
    ) -> std::ffi::c_int;
    /// 親ハンドル相対で子ファイルを開くネイティブ API。
    fn pictsumu_open_child_file(
        parent_fd: std::ffi::c_int,
        name: *const std::ffi::c_char,
    ) -> std::ffi::c_int;

}

/// 作成直後のディレクトリを開き、末尾のリンクを拒否する。
pub(crate) fn open_created_directory(path: &Path) -> io::Result<File> {
    let path = CString::new(path.as_os_str().as_bytes())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "directory path contains NUL"))?;
    let fd = unsafe { pictsumu_open_staging_directory(path.as_ptr()) };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(unsafe { File::from_raw_fd(fd) })
}

/// 単一の子要素名を検証し、ネイティブ文字列に変換する。
fn child_name(name: &Path) -> io::Result<CString> {
    let mut components = name.components();
    if !matches!(components.next(), Some(Component::Normal(_))) || components.next().is_some() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "child name must be a single component",
        ));
    }
    CString::new(name.as_os_str().as_bytes())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "child name contains NUL"))
}

/// 開いた親ディレクトリを起点に子ディレクトリを安全に開く。
pub fn open_child_directory(parent: &File, name: &Path) -> io::Result<File> {
    let name = child_name(name)?;
    let fd = unsafe { pictsumu_open_child_directory(parent.as_raw_fd(), name.as_ptr()) };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(unsafe { File::from_raw_fd(fd) })
}

/// 既に開いた親から通常ファイルを開く。リンクや特殊ファイルは受け付けない。
pub fn open_child_file(parent: &File, name: &Path) -> io::Result<File> {
    let name = child_name(name)?;
    let fd = unsafe { pictsumu_open_child_file(parent.as_raw_fd(), name.as_ptr()) };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }
    let file = unsafe { File::from_raw_fd(fd) };
    if !file.metadata()?.is_file() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "child is not a regular file",
        ));
    }
    Ok(file)
}

/// パス中のシンボリックリンクを拒否してディレクトリを開く。
/// `openat2` が利用できない場合もエラーとし、別方式にフォールバックしない。
pub fn open_directory_no_symlinks(path: &Path) -> io::Result<File> {
    if !path.is_absolute() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "directory path must be absolute",
        ));
    }
    let path = CString::new(path.as_os_str().as_bytes())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "directory path contains NUL"))?;
    let fd = unsafe { pictsumu_open_directory_no_symlinks(path.as_ptr()) };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(unsafe { File::from_raw_fd(fd) })
}

#[cfg(test)]
mod tests {
    //! ディレクトリを安全に開き、途中のシンボリックリンクを拒否することを検証する。
    use super::*;
    use std::{
        fs,
        os::unix::fs::{symlink, MetadataExt},
    };

    /// Test case: Opens directory and rejects links in any component.
    #[test]
    fn opens_directory_and_rejects_links_in_any_component() {
        let root =
            std::env::temp_dir().join(format!("pictsumu-safe-directory-{}", std::process::id()));
        fs::create_dir(&root).unwrap();
        let real = root.join("real");
        fs::create_dir(&real).unwrap();
        fs::create_dir(real.join("child")).unwrap();
        fs::write(real.join("marker"), b"marker").unwrap();
        symlink(real.join("marker"), real.join("marker-link")).unwrap();
        let link = root.join("link");
        symlink(&real, &link).unwrap();
        let handle = open_directory_no_symlinks(&real).unwrap();
        let child_inode = fs::metadata(real.join("child")).unwrap().ino();
        let original = handle.metadata().unwrap();
        assert!(original.is_dir());
        assert!(open_directory_no_symlinks(&link).is_err());
        assert!(open_directory_no_symlinks(&link.join("child")).is_err());
        assert!(open_directory_no_symlinks(Path::new("relative")).is_err());
        let renamed = root.join("renamed");
        fs::rename(&real, &renamed).unwrap();
        symlink(&renamed, &real).unwrap();
        fs::create_dir(root.join("replacement")).unwrap();
        symlink(root.join("replacement"), renamed.join("link-child")).unwrap();
        assert_eq!(
            handle.metadata().unwrap().ino(),
            fs::metadata(&renamed).unwrap().ino()
        );
        assert!(open_directory_no_symlinks(&real).is_err());
        assert_eq!(
            open_child_directory(&handle, Path::new("child"))
                .unwrap()
                .metadata()
                .unwrap()
                .ino(),
            child_inode
        );
        assert!(open_child_directory(&handle, Path::new("link-child")).is_err());
        assert!(open_child_directory(&handle, Path::new("../replacement")).is_err());
        assert!(open_child_file(&handle, Path::new("marker"))
            .unwrap()
            .metadata()
            .unwrap()
            .is_file());
        assert!(open_child_file(&handle, Path::new("marker-link")).is_err());
        assert!(open_child_file(&handle, Path::new("child")).is_err());
        fs::remove_dir_all(root).unwrap();
    }
}
