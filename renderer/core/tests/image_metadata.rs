//! PNG の透過・色宣言などのメタデータとデコード結果を確認する。

/// テストPNGをデコードして画素の検証に使用する。
fn decode_test_png(
    input: &std::fs::File,
    mut output: &std::fs::File,
    width: u64,
    height: u64,
) -> std::io::Result<()> {
    use pictsumu_renderer_core::image::{load_any_image, Rect};
    use std::io::Write;
    let mut image = load_any_image(input, &std::env::temp_dir(), 1_000_000, width * 4, None)?;
    assert_eq!(image.dimensions(), (width, height));
    let mut pixels = vec![0; (width * height * 4) as usize];
    image.get_range(
        Rect {
            left: 0,
            top: 0,
            right: width.try_into().unwrap(),
            bottom: height.try_into().unwrap(),
        },
        &mut pixels,
    )?;
    output.write_all(&pixels)
}

/// Test case: RGB PNG transparency is decoded instead of discarded.
#[test]
fn rgb_png_transparency_is_decoded_instead_of_discarded() {
    // Independently assembled PNG: red is transparent; green, blue and yellow opaque.
    let png = [
        137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 2, 0, 0, 0, 2, 8, 2,
        0, 0, 0, 253, 212, 154, 115, 0, 0, 0, 6, 116, 82, 78, 83, 0, 255, 0, 0, 0, 0, 164, 194,
        192, 29, 0, 0, 0, 20, 73, 68, 65, 84, 120, 156, 99, 248, 207, 192, 192, 0, 194, 12, 255,
        255, 255, 103, 0, 0, 30, 239, 4, 252, 163, 200, 180, 247, 0, 0, 0, 0, 73, 69, 78, 68, 174,
        66, 96, 130,
    ];
    let path = std::env::temp_dir().join(format!("pictsumu-trns-{}", std::process::id()));
    let raw_path = path.with_extension("raw");
    std::fs::write(&path, png).unwrap();
    let raw = std::fs::File::create(&raw_path).unwrap();
    decode_test_png(&std::fs::File::open(&path).unwrap(), &raw, 2, 2).unwrap();
    drop(raw);
    assert_eq!(
        std::fs::read(&raw_path).unwrap(),
        [255, 0, 0, 0, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 0, 255]
    );
    std::fs::remove_file(path).unwrap();
    std::fs::remove_file(raw_path).unwrap();
}

/// Test case: PNG color declarations are checked.
#[test]
fn png_color_declarations_are_checked() {
    use pictsumu_renderer_core::codecs::inspect::{inspect_png_color, PngColorHint};
    use std::io::Cursor;
    /// CRCを含むテスト用PNGチャンクを組み立てる。
    fn chunk(kind: &[u8; 4], data: &[u8]) -> Vec<u8> {
        let mut crc = !0_u32;
        for b in kind.iter().chain(data) {
            crc ^= u32::from(*b);
            for _ in 0..8 {
                crc = (crc >> 1) ^ (0xedb88320 & 0_u32.wrapping_sub(crc & 1));
            }
        }
        let mut out = (data.len() as u32).to_be_bytes().to_vec();
        out.extend_from_slice(kind);
        out.extend_from_slice(data);
        out.extend_from_slice(&(!crc).to_be_bytes());
        out
    }
    /// テスト用PNGに追加チャンクを挿入する。
    fn insert(png: &[u8], extra: &[u8]) -> Vec<u8> {
        [&png[..33], extra, &png[33..]].concat()
    }
    let dir = std::env::temp_dir().join(format!("pictsumu-color-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let path = dir.join("base.png");
    let f = std::fs::File::create(&path).unwrap();
    let mut enc = pictsumu_renderer_core::codecs::PngEncoder::new(&f, 2, 2).unwrap();
    enc.write_row(&[64, 96, 128, 255, 0, 255, 0, 255]).unwrap();
    enc.write_row(&[0, 0, 255, 255, 255, 255, 0, 255]).unwrap();
    enc.finish().unwrap();
    drop(f);
    let base = std::fs::read(&path).unwrap();
    assert_eq!(
        inspect_png_color(Cursor::new(&base)).unwrap(),
        PngColorHint::Unspecified
    );
    let srgb = chunk(b"sRGB", &[0]);
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &srgb))).unwrap(),
        PngColorHint::Srgb
    );
    let gamma = chunk(b"gAMA", &100000_u32.to_be_bytes());
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &gamma))).unwrap(),
        PngColorHint::RequiresConversion
    );
    // A non-sRGB declaration is reported, while its RGB values remain unchanged.
    let gamma_path = dir.join("gamma.png");
    let thumbnail_path = dir.join("gamma.thum");
    std::fs::write(&gamma_path, insert(&base, &gamma)).unwrap();
    let mut warnings = Vec::new();
    pictsumu_renderer_core::render::thumbnail::generate(
        &pictsumu_renderer_core::render::thumbnail::ThumbnailRequest {
            in_file: gamma_path.to_string_lossy().into_owned(),
            out_file: thumbnail_path.to_string_lossy().into_owned(),
            max_width: 2,
            max_height: 2,
        },
        &pictsumu_renderer_core::CancelToken::new(),
        |event| {
            if let pictsumu_renderer_core::render::execute::RenderEvent::Warning(message) = event {
                warnings.push(message.to_owned());
            }
        },
    )
    .unwrap();
    assert_eq!(
        warnings,
        ["PNG has an unsupported color profile; RGB values are unchanged"]
    );
    let thumbnail = std::fs::File::open(&thumbnail_path).unwrap();
    let mut image =
        pictsumu_renderer_core::image::load_any_image(&thumbnail, &dir, 16384, 8, None).unwrap();
    let mut pixel = [0; 4];
    image
        .get_range(
            pictsumu_renderer_core::image::Rect::new(0, 0, 1, 1).unwrap(),
            &mut pixel,
        )
        .unwrap();
    assert_eq!(pixel, [64, 96, 128, 255]);
    drop(image);
    drop(thumbnail);
    let mut hdr_cases: Vec<Vec<u8>> = [16_u8, 18]
        .into_iter()
        .map(|transfer| insert(&base, &chunk(b"cICP", &[9, transfer, 0, 1])))
        .collect();
    for kind in [b"gmAP", b"gdAT", b"gMAP", b"gDAT"] {
        let mut png = base.clone();
        let iend = png.windows(4).rposition(|v| v == b"IEND").unwrap() - 4;
        png.splice(iend..iend, chunk(kind, b"gain map"));
        hdr_cases.push(png);
    }
    for hdr in hdr_cases {
        assert_eq!(
            inspect_png_color(Cursor::new(&hdr)).unwrap(),
            PngColorHint::HdrMetadata
        );
        std::fs::write(&gamma_path, hdr).unwrap();
        std::fs::remove_file(&thumbnail_path).unwrap();
        warnings.clear();
        pictsumu_renderer_core::render::thumbnail::generate(
            &pictsumu_renderer_core::render::thumbnail::ThumbnailRequest {
                in_file: gamma_path.to_string_lossy().into_owned(),
                out_file: thumbnail_path.to_string_lossy().into_owned(),
                max_width: 2,
                max_height: 2,
            },
            &pictsumu_renderer_core::CancelToken::new(),
            |event| {
                if let pictsumu_renderer_core::render::execute::RenderEvent::Warning(message) =
                    event
                {
                    warnings.push(message.to_owned());
                }
            },
        )
        .unwrap();
        assert_eq!(
            warnings,
            ["PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged"]
        );
        let file = std::fs::File::open(&thumbnail_path).unwrap();
        let mut image =
            pictsumu_renderer_core::image::load_any_image(&file, &dir, 16384, 8, None).unwrap();
        let mut pixel = [0; 4];
        image
            .get_range(
                pictsumu_renderer_core::image::Rect::new(0, 0, 1, 1).unwrap(),
                &mut pixel,
            )
            .unwrap();
        assert_eq!(pixel, [64, 96, 128, 255]);
        drop(image);
        drop(file);
    }
    let srgb_icc = include_bytes!("../../../tests/fixtures/icc-srgb.png");
    assert_eq!(
        inspect_png_color(Cursor::new(srgb_icc)).unwrap(),
        PngColorHint::Srgb
    );
    assert_eq!(
        inspect_png_color(Cursor::new(insert(
            srgb_icc,
            &chunk(b"cICP", &[1, 13, 0, 1])
        )))
        .unwrap(),
        PngColorHint::Srgb
    );
    assert_eq!(
        inspect_png_color(Cursor::new(insert(srgb_icc, &gamma))).unwrap(),
        PngColorHint::Srgb
    );
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &chunk(b"cICP", &[1, 13, 0, 1])))).unwrap(),
        PngColorHint::Srgb
    );
    let mut cicp_bad_crc = chunk(b"cICP", &[9, 16, 0, 1]);
    *cicp_bad_crc.last_mut().unwrap() ^= 1;
    assert!(inspect_png_color(Cursor::new(insert(&base, &cicp_bad_crc))).is_err());
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &chunk(b"mDCV", &[0; 24])))).unwrap(),
        PngColorHint::HdrMetadata
    );
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &chunk(b"cLLI", &[0; 8])))).unwrap(),
        PngColorHint::HdrMetadata
    );
    // Android/Skia private chunks and the PNG WG proposal have different
    // capitalization and may occur before or after the image data.
    for kind in [b"gmAP", b"gdAT", b"gMAP", b"gDAT"] {
        let extra = chunk(kind, b"gain map");
        assert_eq!(
            inspect_png_color(Cursor::new(insert(&base, &extra))).unwrap(),
            PngColorHint::HdrMetadata
        );
        let mut trailing = base.clone();
        let iend = trailing.windows(4).rposition(|v| v == b"IEND").unwrap() - 4;
        trailing.splice(iend..iend, extra);
        assert_eq!(
            inspect_png_color(Cursor::new(trailing)).unwrap(),
            PngColorHint::HdrMetadata
        );
    }
    let icc = chunk(b"iCCP", b"profile\0\0invalid");
    assert_eq!(
        inspect_png_color(Cursor::new(insert(&base, &icc))).unwrap(),
        PngColorHint::RequiresConversion
    );
    let mut bad = srgb.clone();
    *bad.last_mut().unwrap() ^= 1;
    assert!(inspect_png_color(Cursor::new(insert(&base, &bad))).is_err());
    assert!(inspect_png_color(Cursor::new(insert(
        &base,
        &[srgb.clone(), srgb.clone()].concat()
    )))
    .is_err());
    assert!(inspect_png_color(Cursor::new(insert(&base, &chunk(b"sRGB", &[4])))).is_err());
    let idat_end = base.len() - 12;
    assert!(inspect_png_color(Cursor::new(
        [&base[..idat_end], &srgb, &base[idat_end..]].concat()
    ))
    .is_err());
    std::fs::remove_dir_all(dir).unwrap();
}
