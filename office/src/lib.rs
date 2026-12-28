//! 워드(docx), 엑셀(xlsx), 파워포인트(pptx)를 PDF로 바꾼다. 읽고 그리는 일은 office2pdf(Apache-2.0)가 한다.
//! 기기 안에서만 돌고 인터넷에 닿지 않는다. 파일 이름과 내용을 기록에 남기지 않는다.
use office2pdf::config::{ConvertOptions, Format};
use office2pdf::error::ConvertError;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::{Path, PathBuf};

/// 앱에 알리는 까닭. 0은 바꿨다는 뜻이다
pub const BROKEN: i32 = -1;
pub const LOCKED: i32 = -2;

/// [kind]는 0이 워드, 1이 엑셀, 2가 파워포인트다
pub fn convert(data: &[u8], kind: i32, fonts: Vec<PathBuf>, last: &str) -> Result<Vec<u8>, i32> {
    // 줄이 많은 엑셀은 나눠서 그린다. 한꺼번에 그리면 메모리가 모자란다
    let options = ConvertOptions { font_paths: fonts, last_resort_font_family: Some(last.into()), streaming: kind == 1, ..Default::default() };
    office2pdf::convert_bytes(data, match kind { 1 => Format::Xlsx, 2 => Format::Pptx, _ => Format::Docx }, &options).map(|r| r.pdf).map_err(|e| match e { ConvertError::UnsupportedEncryption => LOCKED, _ => BROKEN })
}

/// 나눔글꼴에 없는 한자와 기호는 휴대폰의 글꼴로 적는다. 폴더째 주면 엉뚱한 글꼴이 골라지므로 쓸 것만 [room]에 이어 둔다
pub fn with_phone(own: PathBuf, system: &Path, room: &Path) -> Vec<PathBuf> {
    let at = |n: &&str| Some(system.join(n)).filter(|p| p.is_file());
    let mut found: Vec<PathBuf> = ["NotoSansCJK-Regular.ttc", "SECCJK-Regular.ttc", "DroidSansFallback.ttf"].iter().find_map(at).into_iter().collect();
    found.extend(["NotoSansSymbols-Regular-Subsetted.ttf", "NotoSansSymbols-Regular-Subsetted2.ttf"].iter().filter_map(at));
    let mut all = vec![own];
    if found.is_empty() || std::fs::create_dir_all(room).is_err() { return all; }
    for f in &found { let to = room.join(f.file_name().unwrap_or_default()); if !to.exists() { let _ = std::os::unix::fs::symlink(f, to); } }
    all.push(room.into());
    all
}

/// 잘못된 파일을 만나도 앱이 꺼지지 않게 막는다
pub fn safely(data: &[u8], kind: i32, fonts: Vec<PathBuf>, last: &str) -> Result<Vec<u8>, i32> {
    std::panic::set_hook(Box::new(|_| {}));
    catch_unwind(AssertUnwindSafe(|| convert(data, kind, fonts, last))).unwrap_or(Err(BROKEN))
}

/// 앱에서 부르는 문. 자리만 받고 결과 PDF는 [out]에 쓴다
#[no_mangle]
pub extern "system" fn Java_kr_ocrnote_pdf_Office_native<'a>(mut env: jni::JNIEnv<'a>, _c: jni::objects::JClass<'a>, from: jni::objects::JString<'a>, out: jni::objects::JString<'a>, fonts: jni::objects::JString<'a>, kind: jni::sys::jint) -> jni::sys::jint {
    let mut text = |s: &jni::objects::JString<'a>| -> Option<String> { env.get_string(s).ok().map(|t| t.into()) };
    let (Some(from), Some(out), Some(fonts)) = (text(&from), text(&out), text(&fonts)) else { return BROKEN };
    // 표 안의 표가 깊은 문서도 읽도록 앱의 작은 스택 대신 넉넉한 스택에서 돌린다
    let work = move || {
        let Ok(data) = std::fs::read(&from) else { return BROKEN };
        let room = Path::new(&out).with_file_name("office-fonts");
        match safely(&data, kind, with_phone(fonts.into(), Path::new("/system/fonts"), &room), "NanumGothic") {
            Ok(pdf) => if std::fs::write(&out, pdf).is_ok() { 0 } else { BROKEN },
            Err(e) => e,
        }
    };
    std::thread::Builder::new().stack_size(64 << 20).spawn(work).ok().and_then(|t| t.join().ok()).unwrap_or(BROKEN)
}
