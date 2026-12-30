//! One sampling plan for the interactive desktop and the verification views.
//! Distances belong to the display. Recompute them at the actual sample rate
//! so large and compact surfaces can share a decoded picture on each monitor.
use smooth_compose::material::Finish;
use smooth_platform::image::Pixels;

#[derive(Clone, Copy)]
pub struct Plan {
    pub w: u32,
    pub h: u32,
    pub density: f32,
    pub finish: Finish,
}

impl Plan {
    pub fn screen(width: u32, height: u32, dpi: f32, finish: Finish) -> Self {
        let width = width.max(1);
        let height = height.max(1);
        let ratio = if finish == Finish::Clear {
            0.75_f32
        } else {
            0.36
        };
        let scale = ratio.min(1920. / width.max(height) as f32);
        Self {
            w: (width as f32 * scale).round().max(1.) as u32,
            h: (height as f32 * scale).round().max(1.) as u32,
            density: dpi * scale,
            finish,
        }
    }

    /// Cancel between passes if a later settings or display event has
    /// already superseded this job. Nothing here runs on a motion tick.
    pub fn filter(
        self,
        mut pixels: Pixels,
        dark: bool,
        stale: impl Fn() -> bool,
    ) -> Option<(Pixels, Option<Pixels>)> {
        debug_assert_eq!((pixels.w, pixels.h), (self.w, self.h));
        if stale() {
            return None;
        }
        let controls = if self.finish == Finish::Live {
            None
        } else {
            let mut thin = pixels.clone();
            thin.diffuse(smooth_compose::lens::DIFFUSION * self.density);
            Some(thin)
        };
        if stale() {
            return None;
        }
        pixels.diffuse(self.finish.diffusion() * self.density);
        self.finish.grade(&mut pixels.bgra, dark);
        (!stale()).then_some((pixels, controls))
    }
}
