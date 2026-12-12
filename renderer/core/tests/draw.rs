//! 座標付き描画命令の寸法・画素・重ね順・出力追跡を検証する。

use pictsumu_renderer_core::{
    image::load_png,
    image::Argb,
    image::Rect,
    render::draw::{self, Bounds, Command},
    CancelToken,
};

/// The file (JNI) and byte (CLI) request paths report completion once, only on success.
#[test]
fn render_request_terminal_events() {
    use pictsumu_renderer_core::render::execute::{
        render_request, render_request_bytes, RenderEvent,
    };
    use serde_json::json;
    let dir = std::env::temp_dir().join(format!("pictsumu-draw-events-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let request = dir.join("request.json");
    let output = dir.join("output.png");
    let bytes = serde_json::to_vec(&json!({
        "version": 1,
        "output": {"filePath": output, "format": "png"},
        "workDir": dir,
        "drawCommands": [{"type":"rectFill","left":0,"top":0,"right":2,"bottom":2,"color":"#FFFF0000"}]
    }))
    .unwrap();
    for from_file in [true, false] {
        for (input, cancelled) in [
            (bytes.as_slice(), false),
            (b"invalid JSON".as_slice(), false),
            (bytes.as_slice(), true),
        ] {
            std::fs::write(&request, input).unwrap();
            let token = CancelToken::new();
            if cancelled {
                token.cancel();
            }
            let mut events = Vec::new();
            let event = |event: RenderEvent<'_>| match event {
                RenderEvent::Log(message) => {
                    if message == "Render completed" {
                        assert!(output.is_file());
                    }
                    events.push(message.to_owned());
                }
                RenderEvent::Error(message) => events.push(message.to_owned()),
                RenderEvent::Progress { row, total } => {
                    events.push(format!("PROGRESS {row} {total}"))
                }
                RenderEvent::Warning(_) => {}
            };
            let result = if from_file {
                render_request(&request, &token, event)
            } else {
                render_request_bytes(input, &token, event)
            };
            if input == bytes && !cancelled {
                result.unwrap();
                assert_eq!(
                    events,
                    [
                        "Render started",
                        "PROGRESS 1 2",
                        "PROGRESS 2 2",
                        "Render completed"
                    ]
                );
                std::fs::remove_file(&output).unwrap();
            } else {
                assert!(result.is_err());
                assert_eq!(events.first().unwrap(), "Render started");
                assert!(events.last().unwrap().starts_with("Render failed:"));
                assert!(!events.iter().any(|message| message == "Render completed"));
                assert!(!output.exists());
            }
        }
    }
    std::fs::remove_dir_all(dir).unwrap();
}

/// 位置と幅・高さから描画命令用の矩形を構築する。
fn rect(left: f64, top: f64, width: f64, height: f64) -> Bounds {
    Bounds {
        left,
        top,
        right: left + width,
        bottom: top + height,
    }
}

/// Test case: Rounded dimensions and validation.
#[test]
fn rounded_dimensions_and_validation() {
    let fill = |width, height| Command::Fill {
        bounds: rect(0.0, 0.0, width, height),
        color: Argb(0xff000000),
    };
    assert_eq!(draw::output_size(&[fill(3.49, 2.5)]).unwrap(), (3, 3));
    assert_eq!(draw::output_size(&[fill(3.5, 2.49)]).unwrap(), (4, 2));
    assert_eq!(
        draw::output_size(&[Command::Fill {
            bounds: Bounds {
                left: 2.0,
                top: -1.0,
                right: 3.5,
                bottom: 2.5
            },
            color: Argb(0)
        }])
        .unwrap(),
        (4, 3)
    );
    assert!(draw::output_size(&[Command::Fill {
        bounds: Bounds {
            left: 3.0,
            top: 0.0,
            right: 2.0,
            bottom: 1.0
        },
        color: Argb(0)
    }])
    .is_err());
    assert!(draw::output_size(&[fill(f64::NAN, 2.0)]).is_err());
    assert!(draw::output_size(&[fill(0.0, 2.0)]).is_err());
    assert!(draw::output_size(&[]).is_err());
}

/// Test case: Positioned commands render images in order and cleanup.
#[test]
fn positioned_commands_render_images_in_order_and_cleanup() {
    let dir = std::env::temp_dir().join(format!("pictsumu-draw-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let input = dir.join("input.png");
    let file = std::fs::OpenOptions::new()
        .read(true)
        .write(true)
        .create_new(true)
        .open(&input)
        .unwrap();
    let mut encoder = pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 2, 1).unwrap();
    encoder
        .write_row(&[255, 0, 0, 255, 0, 255, 0, 255])
        .unwrap();
    encoder.finish().unwrap();
    drop(file);
    let commands = vec![
        Command::Fill {
            bounds: rect(0.0, 0.0, 3.4, 2.0),
            color: Argb(0xff0000ff),
        },
        Command::Image {
            clip_bounds: None,
            bounds: rect(0.0, 0.0, 2.0, 1.0),
            path: input.clone(),
        },
        Command::Fill {
            bounds: rect(1.0, 0.0, 1.0, 1.0),
            color: Argb(0xffff00ff),
        },
    ];
    let output = dir.join("output.png");
    let mut progress = Vec::new();
    draw::render_png(
        &commands,
        &output,
        &dir,
        16384,
        12,
        &CancelToken::new(),
        |y, h| progress.push((y, h)),
    )
    .unwrap();
    assert_eq!(progress, [(1, 2), (2, 2)]);
    let file = std::fs::File::open(&output).unwrap();
    let mut image = load_png(&file, &dir, 16384, 12, None).unwrap();
    let mut pixels = [0; 24];
    image
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 3,
                bottom: 2,
            },
            &mut pixels,
        )
        .unwrap();
    assert_eq!(
        pixels,
        [
            255, 0, 0, 255, 255, 0, 255, 255, 0, 0, 255, 255, 0, 0, 255, 255, 0, 0, 255, 255, 0, 0,
            255, 255
        ]
    );
    drop(image);
    drop(file);
    let failed = dir.join("failed.png");
    assert!(draw::render_png(
        &commands,
        &failed,
        &dir,
        7,
        12,
        &CancelToken::new(),
        |_, _| {}
    )
    .is_err());
    assert!(!failed.exists());
    let token = CancelToken::new();
    token.cancel();
    assert_eq!(
        draw::render_png(&commands, &failed, &dir, 8, 12, &token, |_, _| {})
            .unwrap_err()
            .kind(),
        std::io::ErrorKind::Interrupted
    );
    assert!(!failed.exists());
    std::fs::remove_file(input).unwrap();
    std::fs::remove_file(output).unwrap();
    assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 0);
    std::fs::remove_dir(dir).unwrap();
}

/// Test case: Asymmetric stroke composites corners only once.
#[test]
fn asymmetric_stroke_composites_corners_only_once() {
    let dir = std::env::temp_dir().join(format!("pictsumu-stroke-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let output = dir.join("stroke.png");
    let stroke = Command::Stroke {
        bounds: rect(0.0, 0.0, 4.0, 4.0),
        color: Argb(0x80ff0000),
        top: 1.0,
        bottom: 0.0,
        left: 1.0,
        right: 2.0,
    };
    draw::render_png(
        &[stroke],
        &output,
        &dir,
        0,
        16,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    let file = std::fs::File::open(&output).unwrap();
    let mut image = load_png(&file, &dir, 16384, 16, None).unwrap();
    let mut pixels = [0; 64];
    image
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 4,
                bottom: 4,
            },
            &mut pixels,
        )
        .unwrap();
    for (i, pixel) in pixels.as_chunks::<4>().0.iter().enumerate() {
        let expected = if i / 4 == 0 || i % 4 != 1 {
            [255, 0, 0, 128]
        } else {
            [0, 0, 0, 0]
        };
        assert_eq!(*pixel, expected, "pixel {i}");
    }
    drop(image);
    drop(file);
    std::fs::remove_file(output).unwrap();
    let invalid = Command::Stroke {
        bounds: rect(0.0, 0.0, 1.0, 1.0),
        color: Argb(0xffffffff),
        top: -1.0,
        bottom: 0.0,
        left: 0.0,
        right: 0.0,
    };
    assert!(draw::output_size(&[invalid]).is_err());
    assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 0);
    std::fs::remove_dir(dir).unwrap();
}

/// Test case: Tracked render creates record during draw and cleans it after completion.
#[test]
fn tracked_render_creates_record_during_draw_and_cleans_it_after_completion() {
    use pictsumu_renderer_core::render::execute::RenderEvent;
    let root = std::env::temp_dir().join(format!("pictsumu-tracked-render-{}", std::process::id()));
    std::fs::create_dir(&root).unwrap();
    let work = root.join("work");
    let dest = root.join("dest");
    std::fs::create_dir(&work).unwrap();
    std::fs::create_dir(&dest).unwrap();
    let output = dest.join("image.png");
    let commands = [Command::Fill {
        bounds: rect(0.0, 0.0, 3.0, 2.0),
        color: Argb(0xff000000),
    }];
    let mut progress = 0;
    draw::render_events_with_tracking(
        &commands,
        &output,
        &work,
        pictsumu_renderer_core::codecs::OutputFormat::Png {
            compression_level: None,
        },
        1024 * 1024,
        1024 * 1024,
        &CancelToken::new(),
        true,
        |event| {
            if let RenderEvent::Progress { .. } = event {
                progress += 1;
                let records = std::fs::read_dir(&work).unwrap().count();
                // Linux may use an anonymous temporary output without a journal.
                if cfg!(target_os = "linux") {
                    assert!(records <= 1);
                } else {
                    assert_eq!(records, 1);
                }
            }
        },
    )
    .unwrap();
    assert_eq!(progress, 2);
    assert!(output.is_file());
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    std::fs::remove_dir_all(root).unwrap();
}

/// 2枚の小PNGが同じ行から始まる場合も、画素・予算・失敗時の後始末を維持する。
#[test]
fn paired_png_sources_preserve_pixels_and_disk_budget() {
    let dir = std::env::temp_dir().join(format!("pictsumu-draw-pair-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let work = dir.join("work");
    std::fs::create_dir(&work).unwrap();
    let input_a = dir.join("a.png");
    let input_b = dir.join("b.png");
    for (path, pixel) in [(&input_a, [23, 45, 67, 128]), (&input_b, [12, 34, 56, 255])] {
        let file = std::fs::File::create(path).unwrap();
        let mut encoder =
            pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 1, 1).unwrap();
        encoder.write_row(&pixel).unwrap();
        encoder.finish().unwrap();
    }
    let commands = vec![
        Command::Image {
            clip_bounds: None,
            bounds: rect(0.0, 0.0, 1.0, 1.0),
            path: input_a,
        },
        Command::Image {
            clip_bounds: None,
            bounds: rect(1.0, 0.0, 1.0, 1.0),
            path: input_b.clone(),
        },
    ];
    let out = dir.join("out.png");
    draw::render_png(
        &commands,
        &out,
        &work,
        32768,
        8,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    let mut image = load_png(&std::fs::File::open(&out).unwrap(), &work, 16384, 8, None).unwrap();
    let mut pixels = [0; 8];
    image
        .get_range(Rect::from_u64(0, 0, 2, 1).unwrap(), &mut pixels)
        .unwrap();
    assert_eq!(pixels, [23, 45, 67, 128, 12, 34, 56, 255]);
    drop(image);
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    let failed = dir.join("failed.png");
    assert!(draw::render_png(
        &commands,
        &failed,
        &work,
        16384,
        8,
        &CancelToken::new(),
        |_, _| {}
    )
    .is_err());
    assert!(!failed.exists());
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    // IHDRは残し、デコーダーで失敗させる。
    std::fs::OpenOptions::new()
        .write(true)
        .open(&input_b)
        .unwrap()
        .set_len(32)
        .unwrap();
    assert!(draw::render_png(
        &commands,
        &failed,
        &work,
        32768,
        8,
        &CancelToken::new(),
        |_, _| {}
    )
    .is_err());
    assert!(!failed.exists());
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    std::fs::remove_dir_all(dir).unwrap();
}

/// 離れた開始行の先読みは予算内でのみ行い、失敗・中止時に保持済み画像も回収する。
#[test]
fn prefetch_respects_budget_and_cleanup() {
    let dir = std::env::temp_dir().join(format!("pictsumu-prefetch-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let work = dir.join("work");
    std::fs::create_dir(&work).unwrap();
    let mut commands = Vec::new();
    for y in 0..3 {
        let path = dir.join(format!("{y}.png"));
        let file = std::fs::File::create(&path).unwrap();
        let mut encoder =
            pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 1, 1).unwrap();
        encoder.write_row(&[y as u8, 23, 45, 255]).unwrap();
        encoder.finish().unwrap();
        commands.push(Command::Image {
            clip_bounds: None,
            bounds: rect(0.0, y as f64, 1.0, 1.0),
            path,
        });
    }
    let sequential = dir.join("sequential.png");
    let prefetched = dir.join("prefetched.png");
    for (output, budget) in [(&sequential, 16384), (&prefetched, 3 * 16384)] {
        draw::render_png(
            &commands,
            output,
            &work,
            budget,
            4,
            &CancelToken::new(),
            |_, _| {},
        )
        .unwrap();
        assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    }
    assert_eq!(
        std::fs::read(sequential).unwrap(),
        std::fs::read(prefetched).unwrap()
    );
    let failed = dir.join("failed.png");
    let token = CancelToken::new();
    assert_eq!(
        draw::render_png(&commands, &failed, &work, 3 * 16384, 4, &token, |_, _| {
            token.cancel();
        })
        .unwrap_err()
        .kind(),
        std::io::ErrorKind::Interrupted
    );
    assert!(!failed.exists());
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    // 先読み時に失敗する画像は、本来の開始行で再試行してエラーにする。
    std::fs::OpenOptions::new()
        .write(true)
        .open(dir.join("1.png"))
        .unwrap()
        .set_len(32)
        .unwrap();
    assert!(draw::render_png(
        &commands,
        &failed,
        &work,
        3 * 16384,
        4,
        &CancelToken::new(),
        |_, _| {}
    )
    .is_err());
    assert!(!failed.exists());
    assert_eq!(std::fs::read_dir(&work).unwrap().count(), 0);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn clipped_image_preserves_source_mapping_and_output_size() {
    let dir = std::env::temp_dir().join(format!("pictsumu-clip-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let input = dir.join("input.png");
    let file = std::fs::File::create(&input).unwrap();
    let mut encoder = pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 3, 1).unwrap();
    encoder
        .write_row(&[255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255])
        .unwrap();
    encoder.finish().unwrap();
    drop(file);
    let command = Command::Image {
        bounds: rect(-1.0, 0.0, 3.0, 1.0),
        clip_bounds: Some(rect(0.0, 0.0, 1.0, 1.0)),
        path: input,
    };
    assert_eq!(
        draw::output_size(std::slice::from_ref(&command)).unwrap(),
        (1, 1)
    );
    let out = dir.join("output.png");
    draw::render_png(
        &[command],
        &out,
        &dir,
        16384,
        12,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    let output = std::fs::File::open(out).unwrap();
    let mut image = load_png(&output, &dir, 16384, 12, None).unwrap();
    let mut pixel = [0; 4];
    image
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 1,
                bottom: 1,
            },
            &mut pixel,
        )
        .unwrap();
    assert_eq!(pixel, [0, 255, 0, 255]);
    drop(image);
    drop(output);
    std::fs::remove_dir_all(dir).unwrap();
}
