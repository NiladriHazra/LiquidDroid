// Android 15+ can run with 16 KiB hardware pages. Apply this only at the
// final link so changing the page size doesn't rebuild the dependency graph.
fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("android") {
        println!("cargo:rustc-link-arg-cdylib=-Wl,-z,max-page-size=16384");
    }
}
