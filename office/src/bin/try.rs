fn main() {
    let a: Vec<String> = std::env::args().collect(); // 파일, 나올 PDF, 글꼴 폴더
    let data = std::fs::read(&a[1]).expect("파일"); let t = std::time::Instant::now(); let kind = if a[1].ends_with(".xlsx") { 1 } else if a[1].ends_with(".pptx") { 2 } else { 0 }; let own = a[3].clone().into();
    let r = std::thread::Builder::new().stack_size(64 << 20).spawn(move || itdaoffice::convert(&data, kind, vec![own], "NanumGothic")).unwrap().join().unwrap();
    match r { Ok(pdf) => { std::fs::write(&a[2], &pdf).unwrap(); println!("{} {}KB {}ms", a[1], pdf.len() / 1024, t.elapsed().as_millis()) } Err(e) => println!("{} 실패 {e}", a[1]) }
}
