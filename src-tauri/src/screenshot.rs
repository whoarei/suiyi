mod picker;

use crate::language::LanguagePair;
use image::{DynamicImage, GrayImage, ImageFormat};
use std::io::Cursor;
use windows::{
    Globalization::Language,
    Graphics::Imaging::{BitmapPixelFormat, SoftwareBitmap},
    Media::Ocr::{OcrEngine, OcrLine},
    Storage::Streams::DataWriter,
    Win32::System::WinRT::{RO_INIT_MULTITHREADED, RoInitialize, RoUninitialize},
    core::HSTRING,
};

pub struct Screenshot {
    pub png: Vec<u8>,
    pub grayscale: GrayImage,
}

pub fn capture() -> Result<Option<Screenshot>, String> {
    let Some(rgb) = picker::pick()? else {
        return Ok(None);
    };
    let image = DynamicImage::ImageRgb8(rgb);
    let mut png = Cursor::new(Vec::new());
    image
        .write_to(&mut png, ImageFormat::Png)
        .map_err(|_| "无法生成截图预览。")?;
    Ok(Some(Screenshot {
        png: png.into_inner(),
        grayscale: image.into_luma8(),
    }))
}

fn engine(pair: LanguagePair) -> windows::core::Result<OcrEngine> {
    // CJK recognizers also handle Latin text in the same screenshot.
    for lang in [pair.primary, pair.secondary] {
        let tag = lang.definition().code;
        if matches!(tag, "zh-Hans" | "zh-Hant" | "ja" | "ko")
            && let Ok(language) = Language::CreateLanguage(&HSTRING::from(tag))
            && let Ok(engine) = OcrEngine::TryCreateFromLanguage(&language)
        {
            return Ok(engine);
        }
    }
    OcrEngine::TryCreateFromUserProfileLanguages().or_else(|_| {
        let language = OcrEngine::AvailableRecognizerLanguages()?.GetAt(0)?;
        OcrEngine::TryCreateFromLanguage(&language)
    })
}

fn ideographic(c: char) -> bool {
    matches!(c as u32, 0x3000..=0x30ff | 0x3400..=0x9fff | 0xf900..=0xfaff
        | 0xff01..=0xff0f | 0xff1a..=0xff20 | 0x20000..=0x323af)
}

fn line_text(line: &OcrLine) -> windows::core::Result<String> {
    let original = line.Text()?.to_string();
    if !original.contains(' ') || !original.chars().any(ideographic) {
        return Ok(original);
    }
    // Windows can return each Han character as a separate word with a synthetic
    // space. Keep the engine's separators when the image has a visible gap.
    let mut rest = original.as_str();
    let mut output = String::with_capacity(original.len());
    let mut previous_right = None;
    for word in line.Words()? {
        let text = word.Text()?.to_string();
        let Some((gap, tail)) = rest.split_once(&text) else {
            return Ok(original);
        };
        let bounds = word.BoundingRect()?;
        let adjacent = previous_right.is_some_and(|right| bounds.X - right < bounds.Height * 0.35);
        if !(gap == " "
            && adjacent
            && output.ends_with(ideographic)
            && text.starts_with(ideographic))
        {
            output.push_str(gap);
        }
        output.push_str(&text);
        previous_right = Some(bounds.X + bounds.Width);
        rest = tail;
    }
    output.push_str(rest);
    Ok(output)
}

pub fn recognize(image: GrayImage, pair: LanguagePair) -> Result<String, String> {
    let error = "文字识别失败，请重新截图。";
    unsafe { RoInitialize(RO_INIT_MULTITHREADED) }.map_err(|_| error)?;
    struct Apartment;
    impl Drop for Apartment {
        fn drop(&mut self) {
            unsafe {
                RoUninitialize();
            }
        }
    }
    let _apartment = Apartment;
    let engine = engine(pair)
        .map_err(|_| "找不到可用的 OCR 语言，请在 Windows 语言设置中安装文字识别组件。")?;
    let read = || -> windows::core::Result<String> {
        let max = OcrEngine::MaxImageDimension()?;
        let image = if image.width().max(image.height()) > max {
            DynamicImage::ImageLuma8(image)
                .resize(max, max, image::imageops::FilterType::Triangle)
                .into_luma8()
        } else {
            image
        };
        let writer = DataWriter::new()?;
        writer.WriteBytes(image.as_raw())?;
        let bitmap = SoftwareBitmap::CreateCopyFromBuffer(
            &writer.DetachBuffer()?,
            BitmapPixelFormat::Gray8,
            image.width() as i32,
            image.height() as i32,
        )?;
        let lines = engine.RecognizeAsync(&bitmap)?.get()?.Lines()?;
        let mut text = Vec::with_capacity(lines.Size()? as usize);
        for line in lines {
            text.push(line_text(&line)?);
        }
        Ok(text.join("\n"))
    };
    let text = read().map_err(|_| error)?;
    if text.trim().is_empty() {
        Err("未识别到文字，请重新框选清晰的文字区域。".into())
    } else {
        Ok(text)
    }
}
