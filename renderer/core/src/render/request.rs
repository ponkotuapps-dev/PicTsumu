//! CLI と JNI が共有する、サイズ制限付き JSON5 要求の読込み。
use serde::de::DeserializeOwned;
use std::{
    fs::File,
    io::{self, Read},
    path::Path,
};

// 構文の検証自体は json5 に任せ、再帰解析の前に深さだけを制限する。
/// JSON5 の文字列とコメントを除外し、再帰解析前に入れ子の深さを制限する。
fn check_depth(text: &str, cancel: Option<&crate::CancelToken>) -> io::Result<()> {
    enum State {
        Normal,
        String(char),
        LineComment,
        BlockComment,
    }
    let mut state = State::Normal;
    let mut chars = text.chars().peekable();
    let mut depth = 0usize;
    let mut scanned = 0usize;
    while let Some(c) = chars.next() {
        if scanned.is_multiple_of(4096) {
            if let Some(token) = cancel {
                token.check()?;
            }
        }
        scanned += 1;
        match state {
            State::Normal => match c {
                '\'' | '"' => state = State::String(c),
                '/' if chars.peek() == Some(&'/') => {
                    chars.next();
                    state = State::LineComment;
                }
                '/' if chars.peek() == Some(&'*') => {
                    chars.next();
                    state = State::BlockComment;
                }
                '{' | '[' => {
                    depth += 1;
                    if depth > 128 {
                        return Err(io::Error::new(
                            io::ErrorKind::InvalidData,
                            "request nesting exceeds limit",
                        ));
                    }
                }
                '}' | ']' => depth = depth.saturating_sub(1),
                _ => {}
            },
            State::String(quote) => match c {
                '\\' => {
                    chars.next();
                }
                c if c == quote => state = State::Normal,
                _ => {}
            },
            State::LineComment if matches!(c, '\n' | '\r' | '\u{2028}' | '\u{2029}') => {
                state = State::Normal
            }
            State::BlockComment if c == '*' && chars.peek() == Some(&'/') => {
                chars.next();
                state = State::Normal;
            }
            _ => {}
        }
    }
    Ok(())
}

/// 要求ファイルをサイズ上限付きで読み込み、中止を確認して解析する。
pub(super) fn read<T: DeserializeOwned>(path: &Path, cancel: &crate::CancelToken) -> io::Result<T> {
    cancel.check()?;
    let mut bytes = Vec::new();
    let mut input = File::open(path)?.take((super::MAX_REQUEST_BYTES + 1) as u64);
    let mut buffer = [0; 16 * 1024];
    loop {
        cancel.check()?;
        match input.read(&mut buffer) {
            Ok(0) => break,
            Ok(count) => bytes.extend_from_slice(&buffer[..count]),
            Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
            Err(error) => return Err(error),
        }
    }
    parse(&bytes, cancel)
}

/// サイズ・UTF-8・入れ子深さを検査し、JSON5 を指定型へ変換する。
pub(super) fn parse<T: DeserializeOwned>(
    bytes: &[u8],
    cancel: &crate::CancelToken,
) -> io::Result<T> {
    cancel.check()?;
    if bytes.len() > super::MAX_REQUEST_BYTES {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "request exceeds size limit",
        ));
    }
    let text = std::str::from_utf8(bytes)
        .map_err(|error| io::Error::new(io::ErrorKind::InvalidData, error))?;
    check_depth(text, Some(cancel))?;
    let parsed =
        json5::from_str(text).map_err(|error| io::Error::new(io::ErrorKind::InvalidData, error));
    cancel.check()?;
    parsed
}

#[cfg(test)]
mod tests {
    //! JSON5 の入れ子制限と要求読込みの中止を検証する。
    use super::check_depth;

    /// Test case: Cancelled request is interrupted before opening input.
    #[test]
    fn cancelled_request_is_interrupted_before_opening_input() {
        let token = crate::CancelToken::new();
        token.cancel();
        let result =
            super::read::<serde_json::Value>(std::path::Path::new("missing-request.json"), &token);
        assert_eq!(result.unwrap_err().kind(), std::io::ErrorKind::Interrupted);
        assert_eq!(
            check_depth("{}", Some(&token)).unwrap_err().kind(),
            std::io::ErrorKind::Interrupted
        );
    }

    /// Test case: Nesting limit ignores strings and comments.
    #[test]
    fn nesting_limit_ignores_strings_and_comments() {
        assert!(check_depth(&format!("{{x: [{}]}}", "[".repeat(127)), None).is_err());
        assert!(check_depth(
            &format!("{{x: '{}' /* {} */}}", "[".repeat(200), "{".repeat(200)),
            None
        )
        .is_ok());
        assert!(check_depth(&format!("// {}\u{2028}{{x: 1}}", "[".repeat(200)), None).is_ok());
    }
}
