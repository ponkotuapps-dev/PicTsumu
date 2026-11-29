//! OS の乱数源から出力記録の照合用トークンを取得する。
use std::io;

/// OS の乱数源から所有マーカー用の32バイトのトークンを取得する。
#[cfg(unix)]
pub(super) fn token() -> io::Result<[u8; 32]> {
    use std::{fs::File, io::Read};
    let mut bytes = [0; 32];
    File::open("/dev/urandom")?.read_exact(&mut bytes)?;
    Ok(bytes)
}

/// OS の乱数源から所有マーカー用の32バイトのトークンを取得する。
#[cfg(windows)]
pub(super) fn token() -> io::Result<[u8; 32]> {
    #[link(name = "bcrypt")]
    extern "system" {
        /// Windows のシステム乱数生成 API。
        fn BCryptGenRandom(
            algorithm: *mut std::ffi::c_void,
            buffer: *mut u8,
            size: u32,
            flags: u32,
        ) -> i32;
    }
    let mut bytes = [0; 32];
    // BCRYPT_USE_SYSTEM_PREFERRED_RNG
    let status = unsafe {
        BCryptGenRandom(
            std::ptr::null_mut(),
            bytes.as_mut_ptr(),
            bytes.len() as u32,
            2,
        )
    };
    if status < 0 {
        return Err(io::Error::other(format!(
            "BCryptGenRandom failed: {status:#x}"
        )));
    }
    Ok(bytes)
}
