//! CLI 描画・サムネイルの画素、警告、形式、中止と終了コードを検証する。

mod support;

use serde_json::json;
use std::{fs, process::Command};

/// Test case: Render and thumbnail accept JSON5 and reject invalid requests.
#[test]
fn render_and_thumbnail_accept_json5_and_reject_invalid_requests() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-json5-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json5");
    let output = dir.join("output.png");
    let work = serde_json::to_string(&dir.to_string_lossy()).unwrap();
    let output_json = serde_json::to_string(&output.to_string_lossy()).unwrap();
    let cli = || Command::new(support::cli_path());
    let draw = |right: &str| {
        format!(
            r##"{{
        // JSON5: unquoted keys, single quotes, hexadecimal and trailing commas
        version: 1, output: {{filePath: {output_json}, format: 'png',}}, workDir: {work},
        drawCommands: [{{type:'rectFill', left:0, top:0, right:{right}, bottom:0x2, color:'#FF123456',}},],
    }}"##
        )
    };
    fs::write(&request, draw("0x2")).unwrap();
    let result = cli().args(["render"]).arg(&request).output().unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(fs::read(&output).unwrap().starts_with(b"\x89PNG"));
    fs::remove_file(&output).unwrap();
    fs::write(
        &request,
        draw("2").replace("format: 'png'", "format: 'webp', quality: 0x64"),
    )
    .unwrap();
    assert!(cli()
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    assert_eq!(&fs::read(&output).unwrap()[8..12], b"WEBP");
    fs::remove_file(&output).unwrap();
    for invalid in [
        draw("NaN"),
        draw("Infinity"),
        "{ broken:".into(),
        draw("2").replace(
            "format: 'png'",
            &format!(
                "format: 'webp', quality: {}0{}",
                "[".repeat(129),
                "]".repeat(129)
            ),
        ),
        " ".repeat(1024 * 1024 + 1),
    ] {
        fs::write(&request, invalid).unwrap();
        assert!(!cli()
            .arg("render")
            .arg(&request)
            .output()
            .unwrap()
            .status
            .success());
        assert!(!output.exists());
    }
    fs::write(&request, [0xff, 0xfe]).unwrap();
    assert!(!cli()
        .arg("render")
        .arg(&request)
        .output()
        .unwrap()
        .status
        .success());
    for quality in ["NaN", "Infinity", "'NaN'", "'Infinity'"] {
        let request_text = draw("2").replace(
            "format: 'png'",
            &format!("format: 'webp', quality: {quality}"),
        );
        fs::write(&request, request_text).unwrap();
        assert!(
            !cli()
                .arg("render")
                .arg(&request)
                .output()
                .unwrap()
                .status
                .success(),
            "accepted {quality}"
        );
        assert!(!output.exists());
    }
    let input = support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input.png");
    let in_json = serde_json::to_string(&input.to_string_lossy()).unwrap();
    fs::write(
        &request,
        format!(
            "{{inFile:{in_json}, outFile:{output_json}, maxWidth:0x1, maxHeight:1, // bounds\n}}"
        ),
    )
    .unwrap();
    let result = cli().arg("thumbnail").arg(&request).output().unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert_eq!(&fs::read(&output).unwrap()[8..12], b"WEBP");
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Thumbnail command reports dimensions and writes WebP.
#[test]
fn thumbnail_command_reports_dimensions_and_writes_webp() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-thumbnail-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input.png");
    let output = dir.join("image.thum");
    let request = dir.join("request.json");
    fs::write(
        &request,
        serde_json::to_vec(&json!({
            "inFile": input, "outFile": output, "maxWidth": 1, "maxHeight": 1
        }))
        .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    let stdout = String::from_utf8(result.stdout).unwrap();
    let result_line = stdout
        .lines()
        .find_map(|line| line.strip_prefix("RESULT "))
        .unwrap();
    let dimensions: serde_json::Value = serde_json::from_str(result_line).unwrap();
    assert_eq!(
        dimensions,
        json!({"sourceWidth":2,"sourceHeight":2,"thumbnailWidth":1,"thumbnailHeight":1})
    );
    let bytes = fs::read(&output).unwrap();
    assert_eq!(&bytes[..4], b"RIFF");
    assert_eq!(&bytes[8..12], b"WEBP");
    fs::remove_dir_all(dir).unwrap();
}

/// 短時間の複数行サムネイルは最初の行と後処理開始だけ通知し、結果は通常通り返す。
#[test]
fn thumbnail_progress_is_throttled() {
    let dir = std::env::temp_dir().join(format!(
        "pictsumu-cli-thumb-throttle-{}",
        std::process::id()
    ));
    fs::create_dir(&dir).unwrap();
    let input = support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input.png");
    let output = dir.join("image.thum");
    let request = dir.join("request.json");
    fs::write(
        &request,
        serde_json::to_vec(&json!({
            "inFile": input, "outFile": output, "maxWidth": 2, "maxHeight": 2
        }))
        .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    let stdout = String::from_utf8(result.stdout).unwrap();
    assert_eq!(
        stdout
            .lines()
            .filter(|line| line.starts_with("PROGRESS "))
            .collect::<Vec<_>>(),
        ["PROGRESS 1 2", "PROGRESS 2 2"]
    );
    assert!(stdout.lines().any(|line| line.starts_with("RESULT ")));
    assert!(output.is_file());
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Output formats and quality reach the shared renderer.
#[test]
fn output_formats_and_quality_reach_the_shared_renderer() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-formats-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json");
    for (name, format, quality) in [("jpeg", "jpeg", json!("100")), ("webp", "webp", json!(100))] {
        let output = dir.join(name);
        let spec = json!({"version":1,"output":{"filePath":output,"format":format,"quality":quality},"workDir":dir,
            "drawCommands":[{"type":"rectFill","left":0,"top":0,"right":8,"bottom":8,"color":"#80C82814"}]});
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
        let bytes = fs::read(&output).unwrap();
        if name == "jpeg" {
            assert!(bytes.starts_with(&[0xff, 0xd8]));
        } else {
            assert_eq!(&bytes[8..12], b"WEBP");
            if name == "webp" {
                assert!(bytes.windows(4).any(|chunk| chunk == b"VP8L"));
            } else {
                assert!(bytes.windows(4).any(|chunk| chunk == b"VP8 "));
            }
        }
        let file = fs::File::open(&output).unwrap();
        let mut image =
            pictsumu_renderer_core::image::load_any_image(&file, &dir, 16384, 32, None).unwrap();
        assert_eq!(image.dimensions(), (8, 8));
        let mut pixel = [0; 4];
        image
            .get_range(
                pictsumu_renderer_core::image::Rect {
                    left: 2,
                    top: 2,
                    right: 3,
                    bottom: 3,
                },
                &mut pixel,
            )
            .unwrap();
        if name == "jpeg" {
            for (a, b) in pixel.into_iter().zip([227, 147, 137, 255]) {
                assert!((i16::from(a) - b).abs() <= 3);
            }
        } else if name == "webp" {
            assert_eq!(pixel, [200, 40, 20, 128]);
        }
    }
    let output = dir.join("invalid");
    let spec = json!({"version":1,"output":{"filePath":output,"format":"jpeg","quality":101},"workDir":dir,"drawCommands":[{"type":"rectFill","left":0,"top":0,"right":1,"bottom":1,"color":"#FFFFFFFF"}]});
    fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
    assert!(!Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .status()
        .unwrap()
        .success());
    assert!(!output.exists());
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Single shot render emits rows and rejects bad requests.
#[test]
fn single_shot_render_emits_rows_and_rejects_bad_requests() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-draw-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("request.json");
    let output = dir.join("output.png");
    let mut spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
    "drawCommands":[
      {"type":"rectFill","left":-1.5,"top":-1,"right":2.5,"bottom":2,"color":"#FFFF0000"}
    ]});
    fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
    let result = Command::new(support::cli_path())
        .arg("render")
        .arg(&input)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert_eq!(
        String::from_utf8(result.stdout).unwrap(),
        "Render started\nPROGRESS 1 2\nPROGRESS 2 2\nRender completed\n"
    );
    let mut pixels = [0; 24];
    let file = fs::File::open(&output).unwrap();
    let mut view = pictsumu_renderer_core::image::load_png(&file, &dir, 16384, 12, None).unwrap();
    assert_eq!(view.dimensions(), (3, 2));
    view.get_range(
        pictsumu_renderer_core::image::Rect {
            left: 0,
            top: 0,
            right: 3,
            bottom: 2,
        },
        &mut pixels,
    )
    .unwrap();
    assert_eq!(&pixels[..12], &[255, 0, 0, 255, 255, 0, 0, 255, 0, 0, 0, 0]);
    drop(view);
    drop(file);
    fs::remove_file(&output).unwrap();
    spec["maxRowBytes"] = json!(16);
    fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
    let old_request = Command::new(support::cli_path())
        .arg("render")
        .arg(&input)
        .output()
        .unwrap();
    assert!(!old_request.status.success());
    assert!(!output.exists());
    spec.as_object_mut().unwrap().remove("maxRowBytes");
    spec["drawCommands"] = json!([{ "type":"rectStroke", "left":0, "top":0, "right":3, "bottom":2,
        "color":"#80FF0000", "strokeTop":1, "strokeBottom":0, "strokeLeft":1, "strokeRight":1 }]);
    fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
    let result = Command::new(support::cli_path())
        .arg("render")
        .arg(&input)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    let file = fs::File::open(&output).unwrap();
    let mut view = pictsumu_renderer_core::image::load_png(&file, &dir, 16384, 12, None).unwrap();
    let mut pixels = [0; 24];
    view.get_range(
        pictsumu_renderer_core::image::Rect {
            left: 0,
            top: 0,
            right: 3,
            bottom: 2,
        },
        &mut pixels,
    )
    .unwrap();
    assert_eq!(
        &pixels[..12],
        &[255, 0, 0, 128, 255, 0, 0, 128, 255, 0, 0, 128]
    );
    assert_eq!(&pixels[12..], &[255, 0, 0, 128, 0, 0, 0, 0, 255, 0, 0, 128]);
    drop(view);
    drop(file);
    fs::remove_file(&output).unwrap();
    spec["drawCommands"][0]["color"] = json!("#bad");
    fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
    let result = Command::new(support::cli_path())
        .arg("render")
        .arg(&input)
        .output()
        .unwrap();
    assert!(!result.status.success());
    assert!(!output.exists());
    assert!(String::from_utf8_lossy(&result.stderr).contains("#AARRGGBB"));
    fs::remove_file(input).unwrap();
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: PNG without color profile does not warn.
#[test]
fn png_without_color_profile_does_not_warn() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-warning-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("request.json");
    let output = dir.join("output.png");
    let image = support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input.png");
    let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
    "drawCommands":[
      {"type":"image","filePath":image,"left":0,"top":0,"right":2,"bottom":2}
    ]});
    fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
    let result = Command::new(support::cli_path())
        .arg("render")
        .arg(&input)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(!String::from_utf8_lossy(&result.stdout)
        .lines()
        .any(|line| line.starts_with("WARNING ")));
    fs::remove_file(input).unwrap();
    fs::remove_file(output).unwrap();
    fs::remove_dir(dir).unwrap();
}

/// Test case: Unsupported PNG color declaration warns for render and thumbnail.
#[test]
fn unsupported_png_color_declaration_warns_for_render_and_thumbnail() {
    let dir =
        std::env::temp_dir().join(format!("pictsumu-cli-color-warning-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input =
        support::manifest_dir().join("../../appAndroid/src/androidTest/assets/input-gamma.png");
    let request = dir.join("request.json");
    let output = dir.join("output");
    for command in ["render", "thumbnail"] {
        let spec = if command == "render" {
            json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
        } else {
            json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
        };
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .arg(command)
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        assert!(String::from_utf8_lossy(&result.stdout)
            .lines()
            .any(|line| line
                == "WARNING PNG has an unsupported color profile; RGB values are unchanged"));
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Embedded sRGB ICC is silent and preserves decoded pixels.
#[test]
fn embedded_srgb_icc_is_silent_and_preserves_decoded_pixels() {
    use pictsumu_renderer_core::image::{load_any_image, Rect};
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-icc-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json");
    let output = dir.join("output");
    for (name, bytes) in [
        (
            "jpeg",
            include_bytes!("../../../tests/fixtures/tile-icc.jpg").as_slice(),
        ),
        (
            "webp",
            include_bytes!("../../../tests/fixtures/tile-icc.webp").as_slice(),
        ),
    ] {
        let input = dir.join(name);
        fs::write(&input, bytes).unwrap();
        let source = fs::File::open(&input).unwrap();
        let mut decoded = load_any_image(&source, &dir, 16384, 8, None).unwrap();
        let mut expected = [0; 16];
        decoded
            .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut expected)
            .unwrap();
        drop(decoded);
        for command in ["render", "thumbnail"] {
            let spec = if command == "render" {
                json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                    "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
            } else {
                json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
            };
            fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
            let result = Command::new(support::cli_path())
                .arg(command)
                .arg(&request)
                .output()
                .unwrap();
            assert!(
                result.status.success(),
                "{name} {command}: {}",
                String::from_utf8_lossy(&result.stderr)
            );
            assert!(!String::from_utf8_lossy(&result.stdout)
                .lines()
                .any(|line| line.starts_with("WARNING ")));
            let result_file = fs::File::open(&output).unwrap();
            let mut image = load_any_image(&result_file, &dir, 16384, 8, None).unwrap();
            let mut actual = [0; 16];
            image
                .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut actual)
                .unwrap();
            assert_eq!(actual, expected, "{name} {command}");
            drop(image);
            drop(result_file);
            fs::remove_file(&output).unwrap();
        }
        drop(source);
        fs::remove_file(input).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: EXIF color warning is preserved with ICC and orientation.
#[test]
fn exif_color_warning_is_preserved_with_icc_and_orientation() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-exif-color-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json");
    let output = dir.join("output");
    for endian in ["le", "be"] {
        for ext in ["png", "jpg", "webp"] {
            let input = support::manifest_dir()
                .join(format!("../../tests/fixtures/color-exif-{endian}.{ext}"));
            for command in ["render", "thumbnail"] {
                let spec = if command == "render" {
                    json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                        "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
                } else {
                    json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
                };
                fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
                let result = Command::new(support::cli_path())
                    .arg(command)
                    .arg(&request)
                    .output()
                    .unwrap();
                assert!(
                    result.status.success(),
                    "{endian} {ext} {command}: {}",
                    String::from_utf8_lossy(&result.stderr)
                );
                let stdout = String::from_utf8(result.stdout).unwrap();
                assert!(
                    !stdout.contains("JPEG may contain an HDR gain map"),
                    "{stdout}"
                );
                assert!(
                    stdout.lines().any(|line| line
                        == "WARNING EXIF color space is not sRGB; RGB values are unchanged"),
                    "{stdout}"
                );
                assert!(!stdout.contains("WARNING Embedded ICC profile"), "{stdout}");
                fs::remove_file(&output).unwrap();
            }
        }
    }
    for ext in ["png", "jpg", "webp"] {
        let input =
            support::manifest_dir().join(format!("../../tests/fixtures/color-exif-srgb.{ext}"));
        let spec = json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2});
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .arg("thumbnail")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{ext}: {}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        assert!(
            !stdout.contains("WARNING EXIF color space"),
            "{ext}: {stdout}"
        );
        fs::remove_file(&output).unwrap();
    }
    let input = support::manifest_dir().join("../../tests/fixtures/color-exif-invalid.jpg");
    fs::write(
        &request,
        serde_json::to_vec(&json!({
            "inFile":input, "outFile":output, "maxWidth":2, "maxHeight":2
        }))
        .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(String::from_utf8(result.stdout).unwrap().lines().any(
        |line| line == "WARNING EXIF color space cannot be verified; RGB values are unchanged"
    ));
    fs::remove_file(&output).unwrap();
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG gain map warning does not hide ICC and EXIF warnings.
#[test]
fn jpeg_gain_map_warning_does_not_hide_icc_and_exif_warnings() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-gainmap-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.jpg");
    let source = include_bytes!("../../../tests/fixtures/color-exif-le.jpg");
    let mut packet = b"http://ns.adobe.com/xap/1.0/\0".to_vec();
    // Namespace uses a deliberately different XML prefix.
    packet.extend_from_slice(
        b"<x:xmpmeta xmlns:gm='http://ns.adobe.com/hdr-gain-map/1.0/' gm:Version='1.0'/>",
    );
    let mut apple_packet = b"http://ns.adobe.com/xap/1.0/\0".to_vec();
    apple_packet
        .extend_from_slice(b"<x:xmpmeta>urn:com:apple:photo:2020:aux:hdrgainmap</x:xmpmeta>");
    let request = dir.join("request.json");
    let output = dir.join("output.thum");
    fs::write(
        &request,
        serde_json::to_vec(&json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2}))
            .unwrap(),
    )
    .unwrap();

    for (marker, metadata) in [
        (0xe1, packet.as_slice()),
        (0xe1, apple_packet.as_slice()),
        (0xe2, b"urn:iso:std:iso:ts:21496:-1\0\0\0\0\0".as_slice()),
    ] {
        let mut jpeg = source[..2].to_vec();
        jpeg.extend([0xff, marker]);
        jpeg.extend(u16::try_from(metadata.len() + 2).unwrap().to_be_bytes());
        jpeg.extend(metadata);
        jpeg.extend(&source[2..]);
        fs::write(&input, jpeg).unwrap();
        let result = Command::new(support::cli_path())
            .arg("thumbnail")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        for warning in [
            "WARNING JPEG may contain an HDR gain map; HDR is not reproduced",
            "WARNING EXIF color space is not sRGB; RGB values are unchanged",
        ] {
            assert!(stdout.lines().any(|line| line == warning), "{stdout}");
        }
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG missing referenced extended XMP warns in both commands.
#[test]
fn jpeg_missing_referenced_extended_xmp_warns_in_both_commands() {
    let dir = std::env::temp_dir().join(format!("pictsumu-missing-xmp-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.jpg");
    let source = include_bytes!("../../../tests/fixtures/icc-absent.jpg");
    let mut payload = b"http://ns.adobe.com/xap/1.0/\0".to_vec();
    payload.extend_from_slice(
        br#"<rdf:Description xmpNote:HasExtendedXMP="0123456789ABCDEF0123456789ABCDEF"/>"#,
    );
    let mut jpeg = source[..2].to_vec();
    jpeg.extend_from_slice(&[0xff, 0xe1]);
    jpeg.extend_from_slice(&((payload.len() + 2) as u16).to_be_bytes());
    jpeg.extend_from_slice(&payload);
    jpeg.extend_from_slice(&source[2..]);
    fs::write(&input, jpeg).unwrap();
    let output = dir.join("output.png");
    let request = dir.join("request.json");
    for command in ["render", "thumbnail"] {
        let spec = if command == "render" {
            json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
        } else {
            json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
        };
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .arg(command)
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{command}: {}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        assert!(
            stdout.lines().any(|line| {
                line ==
            "WARNING JPEG extended XMP cannot be fully inspected; HDR may not be reproduced"
            }),
            "{command}: {stdout}"
        );
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG gain map after scan is reported.
#[test]
fn jpeg_gain_map_after_scan_is_reported() {
    let dir = std::env::temp_dir().join(format!("pictsumu-jpeg-post-scan-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let source = include_bytes!("../../../tests/fixtures/color-exif-le.jpg");
    assert_eq!(&source[source.len() - 2..], &[0xff, 0xd9]);
    let mut jpeg = source[..source.len() - 2].to_vec();
    let packet = b"http://ns.adobe.com/xap/1.0/\0<x:xmpmeta xmlns:gm='http://ns.adobe.com/hdr-gain-map/1.0/'/>";
    jpeg.extend([0xff, 0xe1]);
    jpeg.extend(((packet.len() + 2) as u16).to_be_bytes());
    jpeg.extend(packet);
    jpeg.extend([0xff, 0xd9]);
    let input = dir.join("input.jpg");
    let output = dir.join("output.webp");
    let request = dir.join("request.json");
    fs::write(&input, jpeg).unwrap();
    fs::write(
        &request,
        serde_json::to_vec(&json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2}))
            .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(String::from_utf8(result.stdout)
        .unwrap()
        .contains("WARNING JPEG may contain an HDR gain map"));
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG extended XMP warning and incomplete packet warning reach CLI.
#[test]
fn jpeg_extended_xmp_warning_and_incomplete_packet_warning_reach_cli() {
    let dir = std::env::temp_dir().join(format!("pictsumu-extended-xmp-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.jpg");
    let output = dir.join("output.webp");
    let request = dir.join("request.json");
    fs::write(
        &request,
        serde_json::to_vec(&json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2}))
            .unwrap(),
    )
    .unwrap();
    let source = include_bytes!("../../../tests/fixtures/color-exif-le.jpg");
    let namespace = b"http://ns.adobe.com/hdr-gain-map/1.0/";
    let chunk = |offset: usize, bytes: &[u8]| {
        let mut payload = b"http://ns.adobe.com/xmp/extension/\0".to_vec();
        payload.extend(b"0123456789ABCDEF0123456789ABCDEF");
        payload.extend((namespace.len() as u32).to_be_bytes());
        payload.extend((offset as u32).to_be_bytes());
        payload.extend(bytes);
        let mut segment = vec![0xff, 0xe1];
        segment.extend(((payload.len() + 2) as u16).to_be_bytes());
        segment.extend(payload);
        segment
    };
    for complete in [true, false] {
        let mut jpeg = source[..2].to_vec();
        jpeg.extend(chunk(12, &namespace[12..]));
        if complete {
            jpeg.extend(chunk(0, &namespace[..12]));
        }
        jpeg.extend(&source[2..]);
        fs::write(&input, jpeg).unwrap();
        let result = Command::new(support::cli_path())
            .arg("thumbnail")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        let warning = if complete {
            "JPEG may contain an HDR gain map"
        } else {
            "JPEG extended XMP cannot be fully inspected"
        };
        assert!(stdout.contains(warning), "{stdout}");
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Signals cancel render without publishing output.
#[cfg(unix)]
#[test]
fn signals_cancel_render_without_publishing_output() {
    use std::io::{BufRead, BufReader};
    use std::process::Stdio;
    use std::time::{Duration, Instant};

    for signal in ["INT", "TERM"] {
        let dir = std::env::temp_dir().join(format!(
            "pictsumu-cli-signal-{}-{signal}",
            std::process::id()
        ));
        fs::create_dir(&dir).unwrap();
        let input = dir.join("request.json");
        let output = dir.join("output.png");
        let spec = json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
            "drawCommands":[
            {"type":"rectFill","left":0,"top":0,"right":2048,"bottom":50000,"color":"#FFFF0000"}
        ]});
        fs::write(&input, serde_json::to_vec(&spec).unwrap()).unwrap();
        let mut child = Command::new(support::cli_path())
            .arg("render")
            .arg(&input)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        let mut lines = BufReader::new(child.stdout.take().unwrap());
        let mut line = String::new();
        loop {
            line.clear();
            assert_ne!(
                lines.read_line(&mut line).unwrap(),
                0,
                "renderer exited before progress"
            );
            if line.starts_with("PROGRESS ") {
                break;
            }
        }
        assert!(Command::new("kill")
            .args([format!("-{signal}"), child.id().to_string()])
            .status()
            .unwrap()
            .success());
        // Continue draining stdout so the writer cannot block on a full pipe.
        let drainer = std::thread::spawn(move || {
            let mut line = String::new();
            while lines.read_line(&mut line).unwrap_or(0) > 0 {
                line.clear();
            }
        });
        let deadline = Instant::now() + Duration::from_secs(20);
        let status = loop {
            if let Some(status) = child.try_wait().unwrap() {
                break status;
            }
            if Instant::now() >= deadline {
                let _ = child.kill();
                let _ = child.wait();
                panic!("renderer did not stop after {signal}");
            }
            std::thread::sleep(Duration::from_millis(10));
        };
        drainer.join().unwrap();
        assert!(!status.success());
        assert!(
            !output.exists(),
            "partial output was published after {signal}"
        );
        fs::remove_file(input).unwrap();
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
        fs::remove_dir(dir).unwrap();
    }
}

/// Test case: Signal interrupts WebP decode without publishing output.
#[cfg(target_os = "linux")]
#[test]
fn signal_interrupts_webp_decode_without_publishing_output() {
    use pictsumu_renderer_core::codecs::{ImageEncoder, OutputFormat};
    use pictsumu_renderer_core::CancelToken;
    use std::io::Read;
    use std::process::Stdio;
    use std::time::{Duration, Instant};

    let dir = std::env::temp_dir().join(format!(
        "pictsumu-webp-decode-cancel-{}",
        std::process::id()
    ));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.webp");
    let output = dir.join("output.png");
    let request = dir.join("request.json");
    for lossless in [true, false] {
        let file = fs::File::create(&input).unwrap();
        let token = CancelToken::new();
        let mut encoder = ImageEncoder::new(
            &file,
            1024,
            1024,
            OutputFormat::WebP {
                quality: 100.0,
                lossless,
            },
            &token,
        )
        .unwrap();
        let mut random = 0x1234_5678u32;
        for _ in 0..1024 {
            let mut row = [0u8; 1024 * 4];
            for pixel in row.as_chunks_mut::<4>().0 {
                for channel in &mut pixel[..3] {
                    random ^= random << 13;
                    random ^= random >> 17;
                    random ^= random << 5;
                    *channel = random as u8;
                }
                pixel[3] = 255;
            }
            encoder.write_row(&row).unwrap();
        }
        encoder.finish().unwrap();
        drop(file);
        let len = fs::metadata(&input).unwrap().len();
        assert!(len > 1024 * 1024);
        for command in ["render", "thumbnail"] {
            let spec = if command == "render" {
                json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                       "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":1024,"bottom":1024}]})
            } else {
                json!({"inFile":input,"outFile":output,"maxWidth":64,"maxHeight":64})
            };
            fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
            let mut child = Command::new(support::cli_path())
                .arg(command)
                .arg(&request)
                .stdout(Stdio::piped())
                .stderr(Stdio::null())
                .spawn()
                .unwrap();
            let deadline = Instant::now() + Duration::from_secs(20);
            let fd_dir = format!("/proc/{}/fd", child.id());
            let reached = loop {
                let decoding = fs::read_dir(&fd_dir)
                    .ok()
                    .into_iter()
                    .flatten()
                    .flatten()
                    .any(|entry| {
                        if fs::read_link(entry.path()).ok().as_deref() != Some(input.as_path()) {
                            return false;
                        }
                        let info = format!(
                            "/proc/{}/fdinfo/{}",
                            child.id(),
                            entry.file_name().to_string_lossy()
                        );
                        let pos = fs::read_to_string(info).ok().and_then(|text| {
                            text.lines().find_map(|line| {
                                line.strip_prefix("pos:")
                                    .and_then(|value| value.trim().parse::<u64>().ok())
                            })
                        });
                        pos.is_some_and(|pos| pos >= 512 * 1024 && pos < len - 256 * 1024)
                    });
                if decoding {
                    break true;
                }
                if child.try_wait().unwrap().is_some() || Instant::now() >= deadline {
                    break false;
                }
                std::thread::sleep(Duration::from_millis(1));
            };
            if reached {
                assert!(Command::new("kill")
                    .args(["-TERM", &child.id().to_string()])
                    .status()
                    .unwrap()
                    .success());
            } else {
                let _ = child.kill();
            }
            let stop_deadline = Instant::now() + Duration::from_secs(20);
            let status = loop {
                if let Some(status) = child.try_wait().unwrap() {
                    break status;
                }
                if Instant::now() >= stop_deadline {
                    let _ = child.kill();
                    let _ = child.wait();
                    panic!("renderer did not stop after SIGTERM during WebP decode");
                }
                std::thread::sleep(Duration::from_millis(10));
            };
            assert!(
                reached,
                "{command} did not reach WebP decode (lossless={lossless})"
            );
            assert!(!status.success());
            assert!(!output.exists());
            let mut stdout = String::new();
            child
                .stdout
                .take()
                .unwrap()
                .read_to_string(&mut stdout)
                .unwrap();
            assert!(!stdout
                .lines()
                .any(|line| line.starts_with("RESULT ") || line.starts_with("PROGRESS ")));
            assert_eq!(fs::read_dir(&dir).unwrap().count(), 2);
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Signal interrupts JPEG metadata scan without publishing output.
#[cfg(target_os = "linux")]
#[test]
fn signal_interrupts_jpeg_metadata_scan_without_publishing_output() {
    use std::io::{Read, Seek, SeekFrom, Write};
    use std::process::Stdio;
    use std::time::{Duration, Instant};

    let dir =
        std::env::temp_dir().join(format!("pictsumu-jpeg-scan-cancel-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.jpg");
    let output = dir.join("output.png");
    let request = dir.join("request.json");
    let source = include_bytes!("../../../tests/fixtures/icc-absent.jpg");
    assert!(source.ends_with(&[0xff, 0xd9]));
    // Artificial scan tail: the sparse hole avoids writing a large fixture.
    // This test cancels while scanning and does not claim the JPEG can decode.
    let mut file = fs::File::create(&input).unwrap();
    file.write_all(&source[..source.len() - 2]).unwrap();
    file.seek(SeekFrom::Current(512 * 1024 * 1024)).unwrap();
    file.write_all(&[0xff, 0xd9]).unwrap();
    drop(file);
    for command in ["render", "thumbnail"] {
        let spec = if command == "render" {
            json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
            "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
        } else {
            json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
        };
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let mut child = Command::new(support::cli_path())
            .arg(command)
            .arg(&request)
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .unwrap();
        let deadline = Instant::now() + Duration::from_secs(20);
        let proc_io = format!("/proc/{}/io", child.id());
        let reached = loop {
            if let Ok(io) = fs::read_to_string(&proc_io) {
                let read = io
                    .lines()
                    .find_map(|line| line.strip_prefix("rchar: "))
                    .and_then(|value| value.parse::<u64>().ok())
                    .unwrap_or(0);
                if read >= 8 * 1024 * 1024 {
                    break true;
                }
            }
            if child.try_wait().unwrap().is_some() || Instant::now() >= deadline {
                break false;
            }
            std::thread::sleep(Duration::from_millis(1));
        };
        if reached {
            assert!(Command::new("kill")
                .args(["-TERM", &child.id().to_string()])
                .status()
                .unwrap()
                .success());
        } else {
            let _ = child.kill();
        }
        let stop_deadline = Instant::now() + Duration::from_secs(20);
        let status = loop {
            if let Some(status) = child.try_wait().unwrap() {
                break status;
            }
            if Instant::now() >= stop_deadline {
                let _ = child.kill();
                let _ = child.wait();
                panic!("renderer did not stop after SIGTERM during JPEG scan");
            }
            std::thread::sleep(Duration::from_millis(10));
        };
        assert!(reached, "renderer did not reach JPEG scan before exiting");
        assert!(!status.success());
        assert!(!output.exists());
        let mut stdout = String::new();
        child
            .stdout
            .take()
            .unwrap()
            .read_to_string(&mut stdout)
            .unwrap();
        assert!(!stdout.lines().any(|line| line.starts_with("RESULT ")));
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 2);
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Signals cancel thumbnail without publishing output.
#[cfg(unix)]
#[test]
fn signals_cancel_thumbnail_without_publishing_output() {
    use pictsumu_renderer_core::codecs::PngEncoder;
    use std::io::{BufRead, BufReader};
    use std::process::Stdio;
    use std::time::{Duration, Instant};

    let dir =
        std::env::temp_dir().join(format!("pictsumu-thumbnail-signal-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let image_path = dir.join("source.png");
    let source = fs::File::create(&image_path).unwrap();
    let mut encoder = PngEncoder::new_srgb(&source, 2048, 2048).unwrap();
    let row = vec![128; 2048 * 4];
    for _ in 0..2048 {
        encoder.write_row(&row).unwrap();
    }
    encoder.finish().unwrap();
    drop(source);
    let request = dir.join("request.json");
    let output = dir.join("output.thum");
    fs::write(
        &request,
        serde_json::to_vec(&json!({
            "inFile":image_path, "outFile":output, "maxWidth":2048, "maxHeight":2048
        }))
        .unwrap(),
    )
    .unwrap();
    for signal in ["INT", "TERM"] {
        let mut child = Command::new(support::cli_path())
            .arg("thumbnail")
            .arg(&request)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        let mut lines = BufReader::new(child.stdout.take().unwrap());
        let mut line = String::new();
        loop {
            line.clear();
            assert_ne!(
                lines.read_line(&mut line).unwrap(),
                0,
                "thumbnail exited before progress"
            );
            if line.starts_with("PROGRESS ") {
                break;
            }
        }
        assert!(Command::new("kill")
            .args([format!("-{signal}"), child.id().to_string()])
            .status()
            .unwrap()
            .success());
        let drainer = std::thread::spawn(move || {
            let mut line = String::new();
            while lines.read_line(&mut line).unwrap_or(0) > 0 {
                line.clear();
            }
        });
        let deadline = Instant::now() + Duration::from_secs(20);
        let status = loop {
            if let Some(status) = child.try_wait().unwrap() {
                break status;
            }
            if Instant::now() >= deadline {
                let _ = child.kill();
                let _ = child.wait();
                panic!("thumbnail did not stop after {signal}");
            }
            std::thread::sleep(Duration::from_millis(10));
        };
        drainer.join().unwrap();
        assert_eq!(status.code(), Some(4));
        assert!(
            !output.exists(),
            "partial thumbnail was published after {signal}"
        );
        assert_eq!(
            fs::read_dir(&dir).unwrap().count(),
            2,
            "temporary files were left after {signal}"
        );
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: WebP HDR XMP warns without sRGB ICC warning.
#[test]
fn webp_hdr_xmp_warns_without_srgb_icc_warning() {
    use pictsumu_renderer_core::image::{load_any_image, Rect};
    let dir = std::env::temp_dir().join(format!("pictsumu-webp-xmp-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.webp");
    let request = dir.join("request.json");
    let output = dir.join("output");
    let mut webp = include_bytes!("../../../tests/fixtures/tile-icc.webp").to_vec();
    webp[20] |= 0x04; // VP8X XMP metadata flag.
    let mut xmp = vec![b' '; 16 * 1024 - 8];
    xmp.extend_from_slice(b"http://ns.adobe.com/hdr-gain-map/1.0/");
    webp.extend_from_slice(b"XMP ");
    webp.extend_from_slice(&(xmp.len() as u32).to_le_bytes());
    webp.extend_from_slice(&xmp);
    if !xmp.len().is_multiple_of(2) {
        webp.push(0);
    }
    let riff_size = (webp.len() - 8) as u32;
    webp[4..8].copy_from_slice(&riff_size.to_le_bytes());
    fs::write(&input, webp).unwrap();
    let source = fs::File::open(&input).unwrap();
    let mut original = load_any_image(&source, &dir, 16384, 8, None).unwrap();
    let mut expected = [0; 16];
    original
        .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut expected)
        .unwrap();
    drop(original);
    drop(source);
    for command in ["render", "thumbnail"] {
        let spec = if command == "render" {
            json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
        } else {
            json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
        };
        fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
        let result = Command::new(support::cli_path())
            .arg(command)
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        assert!(!stdout.contains("WARNING Embedded ICC profile"), "{stdout}");
        assert!(
            stdout.contains("WARNING WebP XMP may describe an HDR gain map"),
            "{stdout}"
        );
        let output_file = fs::File::open(&output).unwrap();
        let mut actual_image = load_any_image(&output_file, &dir, 16384, 8, None).unwrap();
        let mut actual = [0; 16];
        actual_image
            .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut actual)
            .unwrap();
        assert_eq!(actual, expected, "{command}");
        drop(actual_image);
        drop(output_file);
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: ICC color profile policy is consistent in three formats.
#[test]
fn icc_color_profile_policy_is_consistent_in_three_formats() {
    use pictsumu_renderer_core::image::{load_any_image, Rect};
    let dir = std::env::temp_dir().join(format!("pictsumu-icc-policy-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json");
    let output = dir.join("output");
    let root = support::manifest_dir().join("../../tests/fixtures");
    for (name, warning) in [
        ("icc-absent.png", false),
        ("icc-absent.jpg", false),
        ("icc-absent.webp", false),
        ("icc-v4.png", false),
        ("icc-v4.jpg", false),
        ("icc-v4.webp", false),
        ("icc-v4-display.png", false),
        ("icc-v4-display.jpg", false),
        ("icc-v4-display.webp", false),
        ("icc-v4-appearance.png", false),
        ("icc-v4-appearance.jpg", false),
        ("icc-v4-appearance.webp", false),
        ("icc-generated-lut.png", false),
        ("icc-srgb.png", false),
        ("tile-icc.jpg", false),
        ("tile-icc.webp", false),
        ("icc-nonsrgb.png", true),
        ("icc-nonsrgb.jpg", true),
        ("icc-nonsrgb.webp", true),
        ("icc-cicp-pq.png", true),
        ("icc-cicp-pq.jpg", true),
        ("icc-cicp-pq.webp", true),
    ] {
        let input = root.join(name);
        let source = fs::File::open(&input).unwrap();
        let mut image = load_any_image(&source, &dir, 16384, 8, None).unwrap();
        let mut expected = [0; 16];
        image
            .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut expected)
            .unwrap();
        drop(image);
        drop(source);
        for command in ["render", "thumbnail"] {
            let spec = if command == "render" {
                json!({"version":1,"output":{"filePath":output,"format":"png"},"workDir":dir,
                    "drawCommands":[{"type":"image","filePath":input,"left":0,"top":0,"right":2,"bottom":2}]})
            } else {
                json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2})
            };
            fs::write(&request, serde_json::to_vec(&spec).unwrap()).unwrap();
            let result = Command::new(support::cli_path())
                .arg(command)
                .arg(&request)
                .output()
                .unwrap();
            assert!(
                result.status.success(),
                "{name} {command}: {}",
                String::from_utf8_lossy(&result.stderr)
            );
            let stdout = String::from_utf8(result.stdout).unwrap();
            assert_eq!(
                stdout.lines().any(|line| line.starts_with("WARNING ")),
                warning,
                "{name} {command}: {stdout}"
            );
            let file = fs::File::open(&output).unwrap();
            let mut image = load_any_image(&file, &dir, 16384, 8, None).unwrap();
            let mut actual = [0; 16];
            image
                .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut actual)
                .unwrap();
            assert_eq!(actual, expected, "{name} {command}");
            // These fixtures use the same independently specified 2x2 pattern.
            // The appearance JPEG/WebP and CICP fixtures use different pixels.
            if name.starts_with("icc-")
                && !name.starts_with("icc-cicp-")
                && !(name.starts_with("icc-v4-appearance.") && !name.ends_with(".png"))
            {
                let reference = [
                    245u8, 0, 0, 255, 0, 245, 0, 255, 0, 0, 245, 255, 180, 180, 180, 255,
                ];
                let tolerance = if name.ends_with(".jpg") { 2 } else { 0 };
                for (component, (&value, &reference)) in actual.iter().zip(&reference).enumerate() {
                    assert!(
                        value.abs_diff(reference) <= tolerance,
                        "{name} {command}, component {component}: expected {reference}, got {value}"
                    );
                }
            }
            drop(image);
            drop(file);
            fs::remove_file(&output).unwrap();
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Fragmented JPEG sRGB ICC is silent and duplicates warn.
#[test]
fn fragmented_jpeg_srgb_icc_is_silent_and_duplicates_warn() {
    let dir = std::env::temp_dir().join(format!("pictsumu-icc-fragments-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let original = include_bytes!("../../../tests/fixtures/tile-icc.jpg");
    let signature = b"ICC_PROFILE\0";
    let payload = original
        .windows(signature.len())
        .position(|v| v == signature)
        .unwrap();
    let start = payload - 4;
    assert_eq!(&original[start..start + 2], &[0xff, 0xe2]);
    let segment_len =
        u16::from_be_bytes(original[start + 2..start + 4].try_into().unwrap()) as usize;
    let end = start + 2 + segment_len;
    let icc = &original[payload + 14..end];
    let split = icc.len() / 2;
    let segment = |index: u8, bytes: &[u8]| {
        let mut data = vec![0xff, 0xe2];
        data.extend_from_slice(&((bytes.len() + 16) as u16).to_be_bytes());
        data.extend_from_slice(signature);
        data.extend([index, 2]);
        data.extend_from_slice(bytes);
        data
    };
    let first = segment(1, &icc[..split]);
    let second = segment(2, &icc[split..]);
    let input = dir.join("input.jpg");
    let request = dir.join("request.json");
    let output = dir.join("output.webp");
    fs::write(
        &request,
        serde_json::to_vec(&json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2}))
            .unwrap(),
    )
    .unwrap();
    for duplicate in [false, true] {
        let mut jpeg = original[..start].to_vec();
        jpeg.extend_from_slice(&second);
        jpeg.extend_from_slice(&first);
        if duplicate {
            jpeg.extend_from_slice(&first);
        }
        jpeg.extend_from_slice(&original[end..]);
        fs::write(&input, jpeg).unwrap();
        let result = Command::new(support::cli_path())
            .arg("thumbnail")
            .arg(&request)
            .output()
            .unwrap();
        assert!(
            result.status.success(),
            "{}",
            String::from_utf8_lossy(&result.stderr)
        );
        let stdout = String::from_utf8(result.stdout).unwrap();
        assert_eq!(
            stdout.contains("WARNING Embedded ICC profile"),
            duplicate,
            "{stdout}"
        );
        fs::remove_file(&output).unwrap();
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Quantized sRGB LUT is silent on thumbnail.
#[test]
fn quantized_srgb_lut_is_silent_on_thumbnail() {
    let dir = std::env::temp_dir().join(format!("pictsumu-icc-lut-cli-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut jpeg = include_bytes!("../../../tests/fixtures/icc-v4.jpg").to_vec();
    let signature = b"ICC_PROFILE\0";
    let pos = jpeg
        .windows(signature.len())
        .position(|part| part == signature)
        .unwrap();
    let profile = pos + signature.len() + 2;
    let be32 = |bytes: &[u8], at: usize| {
        u32::from_be_bytes(bytes[at..at + 4].try_into().unwrap()) as usize
    };
    let count = be32(&jpeg, profile + 128);
    let entry = (0..count)
        .map(|i| profile + 132 + i * 12)
        .find(|&i| &jpeg[i..i + 4] == b"A2B0")
        .unwrap();
    let lut = profile + be32(&jpeg, entry + 4);
    let clut = lut + be32(&jpeg, lut + 24);
    let center = clut + 20 + (8 * 17 * 17 + 8 * 17 + 8) * 6;
    jpeg[center] ^= 1;
    let input = dir.join("input.jpg");
    let output = dir.join("output.webp");
    let request = dir.join("request.json");
    fs::write(&input, jpeg).unwrap();
    fs::write(
        &request,
        serde_json::to_vec(&json!({"inFile":input,"outFile":output,"maxWidth":2,"maxHeight":2}))
            .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    let stdout = String::from_utf8(result.stdout).unwrap();
    assert!(!stdout.contains("WARNING"), "{stdout}");
    assert!(stdout.contains("RESULT "), "{stdout}");
    assert!(output.exists());
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Identity thumbnail preserves invisible RGB at rounding boundary.
#[test]
fn identity_thumbnail_preserves_invisible_rgb_at_rounding_boundary() {
    use pictsumu_renderer_core::image::{load_any_image, Rect};
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-identity-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = support::manifest_dir().join("../../tests/fixtures/identity-transparent-11.png");
    let output = dir.join("output.webp");
    let request = dir.join("request.json");
    fs::write(
        &request,
        serde_json::to_vec(
            &json!({"inFile": input, "outFile": output, "maxWidth": 11, "maxHeight": 1}),
        )
        .unwrap(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    let file = fs::File::open(&output).unwrap();
    let mut image = load_any_image(&file, &dir, 16384, 64, None).unwrap();
    let mut pixel = [0; 4];
    image
        .get_range(Rect::new(7, 0, 8, 1).unwrap(), &mut pixel)
        .unwrap();
    assert_eq!(pixel, [13, 37, 91, 0]);
    drop(image);
    drop(file);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Codec diagnostic is a log before thumbnail failure.
#[test]
fn codec_diagnostic_is_a_log_before_thumbnail_failure() {
    let dir = std::env::temp_dir().join(format!("pictsumu-cli-codec-log-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("invalid.png");
    fs::write(
        &input,
        include_bytes!("../../../appAndroid/src/androidTest/assets/invalid-codec-data.png"),
    )
    .unwrap();
    let output = dir.join("output.webp");
    let request = dir.join("request.json");
    fs::write(
        &request,
        json!({"inFile":input, "outFile":output, "maxWidth":1, "maxHeight":1}).to_string(),
    )
    .unwrap();
    let result = Command::new(support::cli_path())
        .arg("thumbnail")
        .arg(&request)
        .output()
        .unwrap();
    assert!(!result.status.success());
    let stdout = String::from_utf8_lossy(&result.stdout);
    let stderr = String::from_utf8_lossy(&result.stderr);
    assert!(
        stdout.contains("IDAT:"),
        "stdout: {stdout}, stderr: {stderr}"
    );
    assert!(stderr.contains("image decoding failed"), "stderr: {stderr}");
    assert!(!output.exists());
    let draw = json!({"version":1, "output":{"filePath": output, "format":"png"}, "workDir":dir,
        "drawCommands":[{"type":"image", "filePath":input, "left":0, "top":0, "right":1, "bottom":1}]});
    fs::write(&request, draw.to_string()).unwrap();
    let result = Command::new(support::cli_path())
        .arg("render")
        .arg(&request)
        .output()
        .unwrap();
    assert!(!result.status.success());
    assert!(String::from_utf8_lossy(&result.stdout).contains("IDAT:"));
    assert!(String::from_utf8_lossy(&result.stderr).contains("Render failed"));
    assert!(!output.exists());
    fs::remove_dir_all(dir).unwrap();
}
