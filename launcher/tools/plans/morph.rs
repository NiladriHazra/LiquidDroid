// Evaluate the same Rune revision as LiquidDroid. Sample a short, critically
// damped layout entrance, quantized to thousandths for consistent Android builds.
fn main() {
    let spring = rune_motion::Spring::new(0.29, 0.);
    for step in 0..=24 {
        let (x, _) = spring.sample(0., 0., 1., step as f32 / 60.);
        print!("{} ", (x * 1000.).round() as i32);
    }
}
