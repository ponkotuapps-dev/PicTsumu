//! 描画要求の JSON5 契約。
use crate::{
    image::Argb,
    render::{
        draw::{Bounds, Command},
        text::Alignment,
    },
};
use serde::Deserialize;
use std::{io, path::PathBuf};

/// Single-shot draw request. Standard JSON is also accepted.
#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct DrawRequest {
    pub version: u32,
    pub output: DrawOutput,
    pub work_dir: String,
    pub draw_commands: Vec<DrawCommand>,
}
#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct DrawOutput {
    pub file_path: String,
    pub format: String,
    #[serde(default)]
    pub quality: Option<serde_json::Value>,
    #[serde(default)]
    pub compression_level: Option<u8>,
    #[serde(default)]
    pub background: Option<String>,
}
/// JSON5 要求に含まれる、位置確定済みの描画命令。
#[derive(Debug, Deserialize)]
#[serde(tag = "type", rename_all = "camelCase", deny_unknown_fields)]
pub enum DrawCommand {
    RectFill {
        left: f64,
        top: f64,
        right: f64,
        bottom: f64,
        color: String,
    },
    RectStroke {
        left: f64,
        top: f64,
        right: f64,
        bottom: f64,
        color: String,
        #[serde(rename = "strokeTop", alias = "storokeTop")]
        stroke_top: f64,
        #[serde(rename = "strokeBottom", alias = "storokeBottom")]
        stroke_bottom: f64,
        #[serde(rename = "strokeLeft", alias = "storokeLeft")]
        stroke_left: f64,
        #[serde(rename = "strokeRight", alias = "storokeRight")]
        stroke_right: f64,
    },
    Text {
        text: String,
        left: f64,
        top: f64,
        right: f64,
        bottom: f64,
        alignment: TextAlignment,
        color: String,
        #[serde(rename = "fontSize")]
        font_size: f64,
        #[serde(rename = "fontPath")]
        font_path: String,
    },
    Image {
        left: f64,
        top: f64,
        right: f64,
        bottom: f64,
        #[serde(rename = "filePath")]
        file_path: String,
        #[serde(rename = "clipBounds")]
        clip_bounds: Option<Bounds>,
    },
}

/// 要求内のテキスト揃え指定。
#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum TextAlignment {
    Start,
    Center,
    End,
}

/// 不正な入力を示すエラーを生成する。
pub(super) fn invalid(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, message)
}
/// 要求のパス文字列を検証し、PathBuf に変換する。
pub(super) fn path(value: &str) -> io::Result<PathBuf> {
    if value.is_empty() || value.len() > 4096 || value.contains('\0') {
        return Err(invalid("invalid path"));
    }
    Ok(PathBuf::from(value))
}

impl DrawOutput {
    /// 形式ごとの品質・圧縮・背景設定を検証し、エンコーダー用の設定に変換する。
    pub(super) fn output_format(&self) -> io::Result<crate::codecs::OutputFormat> {
        let quality = match &self.quality {
            None => None,
            Some(serde_json::Value::Number(n)) => n.as_f64(),
            Some(serde_json::Value::String(s)) => s.parse::<f64>().ok(),
            _ => None,
        };
        if self.quality.is_some() && quality.is_none() {
            return Err(invalid("invalid output quality"));
        }
        let format = match self.format.as_str() {
            "png"
                if quality.is_none()
                    && self.background.is_none()
                    && self.compression_level.is_none_or(|v| v <= 9) =>
            {
                crate::codecs::OutputFormat::Png {
                    compression_level: self.compression_level,
                }
            }
            "jpeg" | "jpg" if self.compression_level.is_none() => {
                let q = quality.unwrap_or(92.0);
                if !(1.0..=100.0).contains(&q) || q.fract() != 0.0 {
                    return Err(invalid("JPEG quality must be an integer from 1 to 100"));
                }
                let color = match self.background.as_deref() {
                    Some(s) => Argb::parse(s)?,
                    None => Argb(0xffffffff),
                };
                if color.0 >> 24 != 255 {
                    return Err(invalid("JPEG background must be opaque"));
                }
                crate::codecs::OutputFormat::Jpeg {
                    quality: q as u8,
                    background: [(color.0 >> 16) as u8, (color.0 >> 8) as u8, color.0 as u8],
                }
            }
            "webp" if self.background.is_none() && self.compression_level.is_none() => {
                let q = quality.unwrap_or(85.0);
                if !(0.0..=100.0).contains(&q) {
                    return Err(invalid("WebP quality must be from 0 to 100"));
                }
                crate::codecs::OutputFormat::WebP {
                    quality: q as f32,
                    lossless: q >= 100.0,
                }
            }
            _ => return Err(invalid("unsupported output format or options")),
        };
        Ok(format)
    }
}

impl DrawCommand {
    /// JSON5 の描画命令を検証し、描画器の型付き命令へ変換する。
    pub(super) fn into_command(self) -> io::Result<Command> {
        match self {
            Self::RectFill {
                left,
                top,
                right,
                bottom,
                color: text,
            } => Ok(Command::Fill {
                bounds: Bounds {
                    left,
                    top,
                    right,
                    bottom,
                },
                color: Argb::parse(&text)?,
            }),
            Self::Text {
                text,
                left,
                top,
                right,
                bottom,
                alignment,
                color: color_text,
                font_size,
                font_path,
            } => Ok(Command::Text {
                text,
                text_box: Bounds {
                    left,
                    top,
                    right,
                    bottom,
                },
                alignment: alignment.into(),
                color: Argb::parse(&color_text)?,
                font_size,
                font_path: path(&font_path)?,
            }),
            Self::Image {
                left,
                top,
                right,
                bottom,
                file_path,
                clip_bounds,
            } => Ok(Command::Image {
                clip_bounds,
                bounds: Bounds {
                    left,
                    top,
                    right,
                    bottom,
                },
                path: path(&file_path)?,
            }),
            Self::RectStroke {
                left,
                top,
                right,
                bottom,
                color: text,
                stroke_top,
                stroke_bottom,
                stroke_left,
                stroke_right,
            } => Ok(Command::Stroke {
                bounds: Bounds {
                    left,
                    top,
                    right,
                    bottom,
                },
                color: Argb::parse(&text)?,
                top: stroke_top,
                bottom: stroke_bottom,
                left: stroke_left,
                right: stroke_right,
            }),
        }
    }
}

impl From<TextAlignment> for Alignment {
    /// プロトコルの文字揃えを描画器の文字揃えに変換する。
    fn from(value: TextAlignment) -> Self {
        match value {
            TextAlignment::Start => Self::Start,
            TextAlignment::Center => Self::Center,
            TextAlignment::End => Self::End,
        }
    }
}

#[cfg(test)]
mod tests {
    //! プロトコルから型付き描画命令とエンコーダー設定への変換を検証する。
    use super::*;
    use crate::codecs::OutputFormat;
    use serde_json::json;

    /// 既定値、品質の文字列／数値表記、形式別の設定制限が変わらないことを確認する。
    #[test]
    fn output_options_keep_defaults_and_validation() {
        let output = |value| {
            serde_json::from_value::<DrawOutput>(value)
                .unwrap()
                .output_format()
        };
        assert!(matches!(
            output(json!({"filePath":"out.png","format":"png"})).unwrap(),
            OutputFormat::Png {
                compression_level: None
            }
        ));
        assert!(matches!(
            output(json!({"filePath":"out.jpg","format":"jpg"})).unwrap(),
            OutputFormat::Jpeg {
                quality: 92,
                background: [255, 255, 255]
            }
        ));
        assert!(matches!(output(json!({"filePath":"out.jpg","format":"jpeg","quality":"31","background":"#FF123456"})).unwrap(), OutputFormat::Jpeg { quality: 31, background: [0x12, 0x34, 0x56] }));
        assert!(matches!(
            output(json!({"filePath":"out.webp","format":"webp","quality":100})).unwrap(),
            OutputFormat::WebP {
                quality: 100.0,
                lossless: true
            }
        ));
        for value in [
            json!({"filePath":"out.png","format":"png","quality":90}),
            json!({"filePath":"out.png","format":"png","compressionLevel":10}),
            json!({"filePath":"out.jpg","format":"jpeg","quality":20.5}),
            json!({"filePath":"out.jpg","format":"jpeg","background":"#80123456"}),
            json!({"filePath":"out.webp","format":"webp","quality":101}),
            json!({"filePath":"out.webp","format":"webp","quality":true}),
        ] {
            assert_eq!(
                output(value).unwrap_err().kind(),
                io::ErrorKind::InvalidInput
            );
        }
    }

    /// 四種類の命令でパス・色・文字揃え・各辺の値をそのまま変換する。
    #[test]
    fn draw_commands_preserve_variant_fields() {
        let command = |value| {
            serde_json::from_value::<DrawCommand>(value)
                .unwrap()
                .into_command()
                .unwrap()
        };
        assert!(matches!(
            command(
                json!({"type":"rectFill","left":-0.5,"top":1,"right":3,"bottom":4,"color":"#80123456"})
            ),
            Command::Fill {
                bounds: Bounds {
                    left: -0.5,
                    top: 1.0,
                    right: 3.0,
                    bottom: 4.0
                },
                color: Argb(0x80123456)
            }
        ));
        assert!(matches!(
            command(
                json!({"type":"rectStroke","left":0,"top":0,"right":8,"bottom":9,"color":"#FF123456","strokeTop":1,"strokeBottom":2,"strokeLeft":3,"strokeRight":4})
            ),
            Command::Stroke {
                top: 1.0,
                bottom: 2.0,
                left: 3.0,
                right: 4.0,
                ..
            }
        ));
        assert!(
            matches!(command(json!({"type":"image","left":0,"top":0,"right":8,"bottom":9,"filePath":"test.png"})), Command::Image { path, .. } if path == std::path::Path::new("test.png"))
        );
        for alignment in ["start", "center", "end"] {
            let result = command(
                json!({"type":"text","text":"a","left":0,"top":0,"right":8,"bottom":9,"alignment":alignment,"color":"#FF123456","fontSize":7,"fontPath":"font.ttf"}),
            );
            assert!(
                matches!(result, Command::Text { alignment: actual, font_size: 7.0, font_path, .. } if matches!((alignment, actual), ("start", Alignment::Start) | ("center", Alignment::Center) | ("end", Alignment::End)) && font_path == std::path::Path::new("font.ttf"))
            );
        }
    }
}
