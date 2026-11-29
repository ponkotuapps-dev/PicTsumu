//! 文字色・揃え・折返し・クリップと失敗時の CLI 結果を確認する。

mod support;

use pictsumu_renderer_core::image::{load_png_oriented, Rect};
use serde_json::json;
use std::{fs, process::Command};

/// Test case: Text command renders alignment color and reports invalid fonts.
#[test]
fn text_command_renders_alignment_color_and_reports_invalid_fonts() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-text-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let font = support::manifest_dir().join("../../tests/fixtures/NotoMono-Regular.ttf");
    let request = dir.join("request.json");
    let mut spans = Vec::new();
    let mut right_edges = Vec::new();
    for align in ["start", "center", "end"] {
        let output = dir.join(format!("{align}.png"));
        let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
        "drawCommands":[
            {"type":"rectFill","left":0,"top":0,"right":100,"bottom":60,"color":"#00000000"},
            {"type":"text","text":"Hé","left":25,"top":15,"right":75,"bottom":45,"alignment":align,"color":"#80FF0000","fontSize":24,"fontPath":font}
        ]});
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .arg("render")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let mut image =
            load_png_oriented(&fs::File::open(&output).unwrap(), &dir, 65536, 400, None).unwrap();
        let mut pixels = vec![0; 100 * 60 * 4];
        image
            .get_range(Rect::new(0, 0, 100, 60).unwrap(), &mut pixels)
            .unwrap();
        let points: Vec<(usize, usize)> = pixels
            .as_chunks::<4>()
            .0
            .iter()
            .enumerate()
            .filter_map(|(i, p)| {
                if p[3] > 0 {
                    assert_eq!(&p[..3], &[255, 0, 0]);
                    assert!(p[3] <= 128);
                    Some((i % 100, i / 100))
                } else {
                    None
                }
            })
            .collect();
        assert!(!points.is_empty());
        assert!(points.iter().all(|(_, y)| (15..45).contains(y)));
        spans.push(points.iter().map(|(x, _)| *x).min().unwrap());
        right_edges.push(points.iter().map(|(x, _)| *x).max().unwrap() + 1);
    }
    assert!(spans[0] < spans[1] && spans[1] < spans[2], "{spans:?}");
    assert_eq!(spans[0], 25);
    assert_eq!(right_edges[2], 75);
    assert!((spans[1] as i32 + right_edges[1] as i32 - 100).abs() <= 1);
    // A text-only request obtains its output size from actual glyph pixels.
    let only_text = dir.join("only-text.png");
    let spec = json!({"version":1,"output":{"filePath":only_text,"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"text","text":"Hé","left":8,"top":8,"right":100,"bottom":60,"alignment":"start","color":"#FFFFFFFF","fontSize":20,"fontPath":font}]});
    fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
    assert!(Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    let mut only = load_png_oriented(
        &fs::File::open(&only_text).unwrap(),
        &dir,
        65536,
        4096,
        None,
    )
    .unwrap();
    let (w, h) = only.dimensions();
    let mut pix = vec![0; (w * h * 4) as usize];
    only.get_range(Rect::from_u64(0, 0, w, h).unwrap(), &mut pix)
        .unwrap();
    assert!(pix
        .as_chunks::<4>()
        .0
        .iter()
        .enumerate()
        .any(|(i, p)| p[3] > 0 && i % w as usize == w as usize - 1));
    assert!(pix
        .as_chunks::<4>()
        .0
        .iter()
        .enumerate()
        .any(|(i, p)| p[3] > 0 && i / w as usize == h as usize - 1));
    drop(only);

    let output = dir.join("invalid.png");
    let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"text","text":"x","left":10,"top":10,"right":80,"bottom":40,"alignment":"start","color":"#FFFFFFFF","fontSize":12,"fontPath":dir.join("missing.ttf")}]});
    fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
    assert!(!Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    assert!(!output.exists());
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Boxed text wraps aligns and clips.
#[test]
fn boxed_text_wraps_aligns_and_clips() {
    let dir = std::env::temp_dir().join(format!("pictsumu-box-text-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let font = support::manifest_dir().join("../../tests/fixtures/NotoMono-Regular.ttf");
    let request = dir.join("request.json");
    let mut second_line_spans = Vec::new();
    for align in ["start", "center", "end"] {
        let output = dir.join(format!("{align}.png"));
        let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
        "drawCommands":[
            {"type":"rectFill","left":0,"top":0,"right":80,"bottom":70,"color":"#00000000"},
            {"type":"text","text":"HHH","left":10,"top":5,"right":40,"bottom":55,"alignment":align,"color":"#FFFFFFFF","fontSize":24,"fontPath":font}
        ]});
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .args(["render"])
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let mut image =
            load_png_oriented(&fs::File::open(&output).unwrap(), &dir, 65536, 400, None).unwrap();
        let mut pixels = vec![0; 80 * 70 * 4];
        image
            .get_range(Rect::new(0, 0, 80, 70).unwrap(), &mut pixels)
            .unwrap();
        let points: Vec<(usize, usize)> = pixels
            .as_chunks::<4>()
            .0
            .iter()
            .enumerate()
            .filter(|(_, p)| p[3] != 0)
            .map(|(i, _)| (i % 80, i / 80))
            .collect();
        assert!(points
            .iter()
            .all(|&(x, y)| (10..40).contains(&x) && (5..55).contains(&y)));
        assert!(points.iter().any(|&(_, y)| y < 25));
        let second: Vec<usize> = points
            .iter()
            .filter(|(_, y)| *y >= 30)
            .map(|(x, _)| *x)
            .collect();
        assert!(!second.is_empty());
        second_line_spans.push((
            *second.iter().min().unwrap(),
            *second.iter().max().unwrap() + 1,
        ));
    }
    assert_eq!(second_line_spans[0].0, 10);
    assert_eq!(second_line_spans[2].1, 40);
    assert!(
        second_line_spans[0].0 < second_line_spans[1].0
            && second_line_spans[1].0 < second_line_spans[2].0
    );
    // A glyph wider than the box is still placed, and both axes are clipped.
    let clipped_output = dir.join("clipped.png");
    let clipped = json!({"version":1,"output":{"filePath":clipped_output,"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":80,"bottom":70,"color":"#00000000"},
        {"type":"text","text":"HH","left":10,"top":5,"right":13,"bottom":13,"alignment":"start","color":"#FFFFFFFF","fontSize":24,"fontPath":font}]});
    fs::write(&request, serde_json::to_vec(&clipped).unwrap()).unwrap();
    assert!(Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    let mut image = load_png_oriented(
        &fs::File::open(&clipped_output).unwrap(),
        &dir,
        65536,
        400,
        None,
    )
    .unwrap();
    let mut pixels = vec![0; 80 * 70 * 4];
    image
        .get_range(Rect::new(0, 0, 80, 70).unwrap(), &mut pixels)
        .unwrap();
    drop(image);
    let clipped_points: Vec<_> = pixels
        .as_chunks::<4>()
        .0
        .iter()
        .enumerate()
        .filter(|(_, p)| p[3] != 0)
        .map(|(i, _)| (i % 80, i / 80))
        .collect();
    assert!(!clipped_points.is_empty());
    assert!(clipped_points
        .iter()
        .all(|&(x, y)| (10..13).contains(&x) && (5..13).contains(&y)));
    let invalid = json!({"version":1,"output":{"filePath":dir.join("invalid.png"),"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"text","text":"H","x":1,"y":1,"left":0,"top":0,"right":20,"bottom":20,"alignment":"start","color":"#FFFFFFFF","fontSize":24,"fontPath":font}]});
    fs::write(&request, serde_json::to_vec(&invalid).unwrap()).unwrap();
    assert!(!Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    let old_xy = json!({"version":1,"output":{"filePath":dir.join("old.png"),"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"text","text":"H","x":1,"y":1,"alignment":"start","color":"#FFFFFFFF","fontSize":24,"fontPath":font}]});
    fs::write(&request, serde_json::to_vec(&old_xy).unwrap()).unwrap();
    assert!(!Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    fs::remove_dir_all(dir).unwrap();
}
