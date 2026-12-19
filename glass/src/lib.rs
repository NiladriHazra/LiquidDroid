//! RuneDroid controls render in a single Rune scene.
pub mod controls;
mod typography;
pub use typography::TextRole;
mod interaction;
pub use interaction::{ControlMotion, Controls};
pub mod dynamics;
pub mod inputs;
mod material;
mod optics;
mod quality;
pub use quality::AdaptiveQuality;
pub mod overlays;
pub use material::{Glass, Material, Quality};
pub use optics::GlassCompositor;
pub mod detents;
pub use controls::{ButtonSize, Emphasis, Track, label};
pub use rune;
pub use rune_kit;
pub mod gallery;
pub mod lists;
pub mod navigation;
pub mod symbols;
#[cfg(target_os = "android")]
rune::android_main!(gallery::launch);
