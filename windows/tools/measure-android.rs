#[path="../src/dynamics.rs"]
mod dynamics;
fn main() -> Result<(), String> {
    dynamics::benchmark(None)
}
