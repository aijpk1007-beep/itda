fn main() {
    let a: Vec<String> = std::env::args().collect();
    let data = std::fs::read(&a[1]).expect("파일"); // ITDA_SYSTEM에 폴더를 주면 휴대폰의 글꼴 폴더인 것처럼 쓴다
    let own = std::path::PathBuf::from(&a[3]);
    let fonts = match std::env::var("ITDA_SYSTEM") { Ok(d) => itdahwp::with_phone(own, d.as_ref(), &std::path::Path::new(&a[2]).with_file_name("hwp-fonts")), _ => vec![own] };
    let t = std::time::Instant::now();
    match itdahwp::convert(&data, a.get(6).map(|p| p.as_bytes()), fonts, &a[4], &a[5]) {
        Ok((pdf, n)) => { std::fs::write(&a[2], &pdf).unwrap(); println!("{} {}쪽 {}KB {}ms", a[1], n, pdf.len() / 1024, t.elapsed().as_millis()) }
        Err(e) => println!("{} 실패 {e}", a[1]),
    }
}
