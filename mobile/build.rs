fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let dir = std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap());
        let system = std::path::PathBuf::from(std::env::var_os("SystemRoot").unwrap());
        std::fs::copy(
            system.join("System32/winsqlite3.dll"),
            dir.join("sqlite3.dll"),
        )
        .expect("SQLite do Windows para os testes locais");
        println!("cargo:rustc-link-search=native={}", dir.display());
    }
}
