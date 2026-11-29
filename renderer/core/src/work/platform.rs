//! OS ごとのファイルハンドルとパス変換。
#[cfg(unix)]
use std::os::fd::AsRawFd;
#[cfg(windows)]
use std::os::windows::io::AsRawHandle;
use std::{fs::File, io, path::Path};

#[cfg(unix)]
pub(crate) type NativeChar = std::ffi::c_char;
#[cfg(windows)]
pub(crate) type NativeChar = u16;

/// 借用中の File からネイティブ API に渡すハンドルを取得する。所有権は移さない。
#[cfg(unix)]
pub(crate) fn raw_handle(file: &File) -> isize {
    file.as_raw_fd() as isize
}
/// 借用中の File からネイティブ API に渡すハンドルを取得する。所有権は移さない。
#[cfg(windows)]
pub(crate) fn raw_handle(file: &File) -> isize {
    file.as_raw_handle() as isize
}

/// OS固有の形式へパスを変換し、埋込み NUL などの無効入力を拒否する。
#[cfg(unix)]
pub(crate) fn native_path(path: &Path) -> io::Result<std::ffi::CString> {
    use std::os::unix::ffi::OsStrExt;
    Ok(std::ffi::CString::new(path.as_os_str().as_bytes())?)
}

/// OS固有の形式へパスを変換し、埋込み NUL などの無効入力を拒否する。
#[cfg(windows)]
pub(crate) fn native_path(path: &Path) -> io::Result<Vec<u16>> {
    use std::os::windows::ffi::OsStrExt;
    let mut units: Vec<u16> = path.as_os_str().encode_wide().collect();
    if units.contains(&0) {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "path contains NUL",
        ));
    }
    units.push(0);
    Ok(units)
}
