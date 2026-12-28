//! 한글 파일(hwp, hwpx)을 PDF로 바꾼다. 읽고 그리는 일은 rhwp(MIT)가 한다.
//! 기기 안에서만 돌고 인터넷에 닿지 않는다. 파일 이름과 내용을 기록에 남기지 않는다.
use rhwp::{paint::RenderProfile, renderer::pdf::PdfExportOptions, DocumentCore};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::{Path, PathBuf};

/// 앱에 알리는 까닭. 0 이상은 쪽수다
pub const BROKEN: i32 = -1;
pub const LOCKED: i32 = -2;
pub const EMPTY: i32 = -3;

/// 글꼴 이름은 [fonts] 안에 있는 것이어야 한다
pub fn convert(data: &[u8], password: Option<&[u8]>, fonts: Vec<PathBuf>, serif: &str, sans: &str) -> Result<(Vec<u8>, i32), i32> {
    let doc = match password {
        Some(p) => DocumentCore::from_bytes_with_password(data, p),
        None => DocumentCore::from_bytes(data),
    }
    .map_err(|e| {
        let t = format!("{e:?} {e}").to_lowercase();
        if t.contains("password") || t.contains("encrypt") || t.contains("암호") { LOCKED } else { BROKEN }
    })?;
    let n = doc.page_count();
    if n == 0 { return Err(EMPTY); }
    let options = PdfExportOptions { fallback_serif: serif.into(), fallback_sans: sans.into(), fallback_mono: sans.into(), equation_font: None, font_paths: fonts, embed_text: true };
    let pages: Vec<u32> = (0..n).collect();
    let made = doc.render_pages_pdf_native_with_report(&pages, RenderProfile::Print, &options).map_err(|_| BROKEN)?;
    Ok((made.bytes, n as i32))
}

/// 나눔글꼴에 없는 한자와 기호(㎡)는 휴대폰의 글꼴로 적는다. 폴더째 주면 시계 숫자 같은 엉뚱한 글꼴이 골라지므로
/// 쓸 것만 [room]에 이어 두고 나눔글꼴 뒤에 붙인다
pub fn with_phone(own: PathBuf, system: &Path, room: &Path) -> Vec<PathBuf> {
    let at = |n: &&str| Some(system.join(n)).filter(|p| p.is_file());
    let mut found: Vec<PathBuf> = ["NotoSansCJK-Regular.ttc", "SECCJK-Regular.ttc", "DroidSansFallback.ttf"].iter().find_map(at).into_iter().collect();
    found.extend(["NotoSansSymbols-Regular-Subsetted.ttf", "NotoSansSymbols-Regular-Subsetted2.ttf"].iter().filter_map(at));
    let mut all = vec![own];
    if found.is_empty() || std::fs::create_dir_all(room).is_err() { return all; }
    for f in &found { let to = room.join(f.file_name().unwrap_or_default()); if !to.exists() { let _ = std::os::unix::fs::symlink(f, to); } }
    all.push(room.into());
    all.extend(found);
    all
}

/// 잘못된 파일을 만나도 앱이 꺼지지 않게 막는다
pub fn safely(data: &[u8], password: Option<&[u8]>, fonts: Vec<PathBuf>, serif: &str, sans: &str) -> Result<(Vec<u8>, i32), i32> {
    std::panic::set_hook(Box::new(|_| {}));
    catch_unwind(AssertUnwindSafe(|| convert(data, password, fonts, serif, sans))).unwrap_or(Err(BROKEN))
}

/// 앱에서 부르는 문. 자리만 받고 결과 PDF는 [out]에 쓴다
#[no_mangle]
pub extern "system" fn Java_kr_ocrnote_pdf_Hwp_native<'a>(mut env: jni::JNIEnv<'a>, _c: jni::objects::JClass<'a>, from: jni::objects::JString<'a>, out: jni::objects::JString<'a>, fonts: jni::objects::JString<'a>) -> jni::sys::jint {
    let mut text = |s: &jni::objects::JString<'a>| -> Option<String> { env.get_string(s).ok().map(|t| t.into()) };
    let (Some(from), Some(out), Some(fonts)) = (text(&from), text(&out), text(&fonts)) else { return BROKEN };
    // 표 안의 표가 깊은 문서도 읽도록 앱의 작은 스택 대신 넉넉한 스택에서 돌린다
    let work = move || {
        let Ok(data) = std::fs::read(&from) else { return BROKEN };
        let room = Path::new(&out).with_file_name("hwp-fonts");
        match safely(&data, None, with_phone(fonts.into(), Path::new("/system/fonts"), &room), "NanumMyeongjo", "NanumGothic") {
            Ok((pdf, n)) => if std::fs::write(&out, pdf).is_ok() { n } else { BROKEN },
            Err(e) => e,
        }
    };
    std::thread::Builder::new().stack_size(64 << 20).spawn(work).ok().and_then(|t| t.join().ok()).unwrap_or(BROKEN)
}
