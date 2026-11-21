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

#[cfg(unix)]
pub(crate) fn raw_handle(file: &File) -> isize {
    file.as_raw_fd() as isize
}
#[cfg(windows)]
pub(crate) fn raw_handle(file: &File) -> isize {
    file.as_raw_handle() as isize
}

#[cfg(unix)]
pub(crate) fn native_path(path: &Path) -> io::Result<std::ffi::CString> {
    use std::os::unix::ffi::OsStrExt;
    Ok(std::ffi::CString::new(path.as_os_str().as_bytes())?)
}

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
