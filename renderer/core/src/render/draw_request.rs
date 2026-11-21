//! 描画要求の JSON5 契約。
use serde::Deserialize;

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
    },
}

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum TextAlignment {
    Start,
    Center,
    End,
}
