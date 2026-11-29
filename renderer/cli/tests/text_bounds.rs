//! 文字境界計測と描画の一致および折返し・入力検証を確認する。

mod support;

use serde_json::json;
use std::{fs, process::Command};

/// Test case: Text bounds matches render and reports errors.
#[test]
fn text_bounds_matches_render_and_reports_errors() {
    let dir = std::env::temp_dir().join(format!("pictsumu-text-bounds-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let font = support::manifest_dir().join("../../tests/fixtures/NotoMono-Regular.ttf");
    let request = dir.join("bounds.json");
    let cli = || Command::new(support::cli_path());
    fs::write(
        &request,
        serde_json::to_vec(&json!({"text":"Hé", "font":font, "fontSize":24})).unwrap(),
    )
    .unwrap();
    let output = cli().arg("textBounds").arg(&request).output().unwrap();
    assert!(
        output.status.success(),
        "{}",
        String::from_utf8_lossy(&output.stderr)
    );
    let text = String::from_utf8(output.stdout).unwrap();
    let bounds: serde_json::Value =
        serde_json::from_str(text.trim().strip_prefix("RESULT ").unwrap()).unwrap();
    assert_eq!(
        bounds,
        json!({"left":0,"top":-19,"right":26,"bottom":0,"lineHeight":28,"lastBaseLine":0,"lineStarts":[0],"lineEnds":[26]})
    );
    assert_eq!(bounds["left"], 0);
    assert!(bounds["top"].as_i64().unwrap() < 0);
    assert!(bounds["right"].as_i64().unwrap() > 0);
    let rendered = dir.join("out.png");
    let draw = json!({"version":1,"output":{"filePath":rendered,"format":"png"},"workDir":dir,
        "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":100,"bottom":60,"color":"#00000000"},
            {"type":"text","text":"Hé","left":10,"top":21,"right":90,"bottom":60,"alignment":"start","color":"#FFFFFFFF","fontSize":24,"fontPath":font}]});
    fs::write(&request, serde_json::to_vec(&draw).unwrap()).unwrap();
    assert!(cli()
        .arg("render")
        .arg(&request)
        .status()
        .unwrap()
        .success());
    let mut image = pictsumu_renderer_core::image::load_png_oriented(
        &fs::File::open(rendered).unwrap(),
        &dir,
        65536,
        400,
        None,
    )
    .unwrap();
    let mut pixels = vec![0; 100 * 60 * 4];
    image
        .get_range(
            pictsumu_renderer_core::image::Rect::new(0, 0, 100, 60).unwrap(),
            &mut pixels,
        )
        .unwrap();
    drop(image);
    let points: Vec<(i64, i64)> = pixels
        .as_chunks::<4>()
        .0
        .iter()
        .enumerate()
        .filter(|(_, p)| p[3] != 0)
        .map(|(i, _)| ((i % 100) as i64 - 10, (i / 100) as i64 - 40))
        .collect();
    assert!(!points.is_empty());
    assert!(points
        .iter()
        .all(|(x, y)| *x >= bounds["left"].as_i64().unwrap()
            && *x < bounds["right"].as_i64().unwrap()
            && *y >= bounds["top"].as_i64().unwrap()
            && *y < bounds["bottom"].as_i64().unwrap()));
    fs::write(
        &request,
        serde_json::to_vec(&json!({"text":"g", "font":font, "fontSize":24})).unwrap(),
    )
    .unwrap();
    let descender = cli().arg("textBounds").arg(&request).output().unwrap();
    assert!(descender.status.success());
    let descender_text = String::from_utf8(descender.stdout).unwrap();
    let descender_bounds: serde_json::Value =
        serde_json::from_str(descender_text.trim().strip_prefix("RESULT ").unwrap()).unwrap();
    assert!(descender_bounds["bottom"].as_i64().unwrap() > 0);
    fs::write(
        &request,
        serde_json::to_vec(&json!({"text":" ", "font":font, "fontSize":24})).unwrap(),
    )
    .unwrap();
    let result = cli().arg("text-bounds").arg(&request).output().unwrap();
    assert!(result.status.success());
    assert_eq!(
        String::from_utf8(result.stdout).unwrap().trim(),
        "RESULT {\"left\":0,\"top\":0,\"right\":0,\"bottom\":0,\"lineHeight\":28,\"lastBaseLine\":0,\"lineStarts\":[0],\"lineEnds\":[0]}"
    );
    fs::write(
        &request,
        serde_json::to_vec(&json!({"text":"H", "font":font, "fontSize":0})).unwrap(),
    )
    .unwrap();
    let result = cli().arg("textBounds").arg(&request).output().unwrap();
    assert!(!result.status.success());
    assert!(result.stdout.is_empty());
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Wraps character by character and always places one character.
#[test]
fn wraps_character_by_character_and_always_places_one_character() {
    let dir = std::env::temp_dir().join(format!("pictsumu-wrap-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let font = support::manifest_dir().join("../../tests/fixtures/NotoMono-Regular.ttf");
    let request = dir.join("request.json");
    let measure = |text: &str, max_width: serde_json::Value| -> serde_json::Value {
        fs::write(
            &request,
            serde_json::to_vec(
                &json!({"text":text,"font":font,"fontSize":24,"maxWidth":max_width}),
            )
            .unwrap(),
        )
        .unwrap();
        let result = Command::new(support::cli_path())
            .arg("textBounds")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        serde_json::from_str(
            String::from_utf8(result.stdout)
                .unwrap()
                .trim()
                .strip_prefix("RESULT ")
                .unwrap(),
        )
        .unwrap()
    };
    let unwrapped = measure("HéH", json!(null));
    let wide = measure("HéH", json!(u64::MAX));
    assert_eq!(unwrapped, wide);
    assert_eq!(unwrapped["lastBaseLine"], 0);
    let wrapped = measure("HéH", json!(0));
    let line_height = wrapped["lineHeight"].as_u64().unwrap();
    assert!(line_height > 0);
    assert_eq!(wrapped["lastBaseLine"].as_u64().unwrap(), 2 * line_height);
    assert_eq!(wrapped["top"], -17);
    assert_eq!(
        wrapped["bottom"].as_i64().unwrap(),
        (2 * line_height) as i64
    );
    assert_eq!(wrapped["lineStarts"], json!([0, 0, 0]));
    assert_eq!(wrapped["lineEnds"].as_array().unwrap().len(), 3);
    let combined = measure("e\u{301}e", json!(0));
    assert_eq!(combined["lastBaseLine"].as_u64().unwrap(), line_height);
    assert_eq!(combined["lineStarts"], json!([0, 0]));
    let with_space = measure("H H", json!(0));
    assert_eq!(
        with_space["lastBaseLine"].as_u64().unwrap(),
        2 * line_height
    );
    assert_eq!(with_space["lineEnds"][1], 0);
    let one_too_wide = measure("H", json!(1));
    assert_eq!(one_too_wide["lastBaseLine"], 0);
    assert!(one_too_wide["right"].as_u64().unwrap() > 1);
    let two = measure("HHH", json!(30));
    assert_eq!(two["lastBaseLine"].as_u64().unwrap(), line_height);
    fs::remove_dir_all(dir).unwrap();
}
