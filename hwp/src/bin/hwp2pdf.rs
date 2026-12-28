fn main() {
    let a: Vec<String> = std::env::args().collect();
    let data = std::fs::read(&a[1]).expect("파일"); let t = std::time::Instant::now();
    match itdahwp::convert(&data, a.get(6).map(|p| p.as_bytes()), vec![a[3].clone().into()], &a[4], &a[5]) {
        Ok((pdf, n)) => { std::fs::write(&a[2], &pdf).unwrap(); println!("{} {}쪽 {}KB {}ms", a[1], n, pdf.len() / 1024, t.elapsed().as_millis()) }
        Err(e) => println!("{} 실패 {e}", a[1]),
    }
}
