fn main() {
    // O linker GNU usa a tabela de exportações do SQLite distribuído com o Windows.
    // A DLL do sistema permanece no computador, sem redistribuição no pacote.
    let dir = std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap());
    let sistema = std::path::PathBuf::from(std::env::var_os("SystemRoot").unwrap());
    std::fs::copy(
        sistema.join("System32/winsqlite3.dll"),
        dir.join("sqlite3.dll"),
    )
    .expect("SQLite do Windows");
    println!("cargo:rustc-link-search=native={}", dir.display());
    println!("cargo:rerun-if-changed=build.rs");
}
