//! One sampling plan for the interactive desktop and the verification views.
//! Distances belong to the display. Recompute them at the actual sample rate
//! so large and compact surfaces can share a decoded picture on each monitor.
use smooth_compose::{lens::Bands, material::Finish};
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
    ) -> Option<(Pixels, Option<Bands<Pixels>>)> {
        debug_assert_eq!((pixels.w, pixels.h), (self.w, self.h));
        if stale() {
            return None;
        }
        let mut thin = if self.finish == Finish::Live {
            None
        } else {
            let mut thin = pixels.clone();
            thin.diffuse(smooth_compose::lens::DIFFUSION * self.density);
            Some(thin)
        };
        if stale() {
            return None;
        }
        // Keep the diffuse layer small. At 12.25 DIPs the extra
        // bandwidth above this limit carries no useful subject detail.
        // For Regular reuse the existing filter before the surface tint.
        let broad = |p: &Pixels| {
            let k = (0.25 / self.density)
                .min(1.)
                .min(720. / self.w.max(self.h) as f32);
            if k >= 1. {
                p.clone()
            } else {
                smooth_platform::wallpaper::crop(
                    p,
                    (self.w as f32 * k).round().max(1.) as u32,
                    (self.h as f32 * k).round().max(1.) as u32,
                )
            }
        };
        let clear = (self.finish == Finish::Clear).then(|| {
            let mut b = broad(&pixels);
            let rate = self.density * b.w as f32 / self.w as f32;
            b.diffuse(Finish::Regular.diffusion() * rate);
            b
        });
        if stale() {
            return None;
        }
        pixels.diffuse(self.finish.diffusion() * self.density);
        // This is a cancellable wallpaper job, never a frame tick.
        // Exposure uses monitor coordinates, independent of panel size.
        if dark && self.finish == Finish::Regular {
            if let Some(thin) = &mut thin {
                if stale() {
                    return None;
                }
                let mut field = pixels.clone();
                field.diffuse(47. * self.density);
                if stale() {
                    return None;
                }
                Finish::expose(&mut pixels.bgra, &mut thin.bgra, &field.bgra);
            }
        }
        let controls = thin.map(|thin| Bands {
            thin,
            broad: clear.unwrap_or_else(|| broad(&pixels)),
        });
        // Return a little of the compact lens's light to the wide
        // reading surface. Both inputs are diffused wallpaper, aligned
        // on the same display grid. Never blend with captured windows.
        if dark && self.finish == Finish::Regular {
            if let Some(bands) = &controls {
                for (broad, thin) in pixels.bgra.iter_mut().zip(&bands.thin.bgra) {
                    *broad = ((5 * *broad as u16 + 3 * *thin as u16 + 4) / 8) as u8;
                }
            }
        }
        self.finish.grade(&mut pixels.bgra, dark);
        (!stale()).then_some((pixels, controls))
    }
}

/// Exactly which physical display and optical grade a decode belongs to.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Key {
    pub w: i32,
    pub h: i32,
    pub dpi: f32,
    pub dark: bool,
    pub finish: Finish,
}

pub struct Ready {
    pub key: Key,
    pub wall: std::rc::Rc<smooth_compose::Bitmap>,
    pub controls: Option<Bands<std::rc::Rc<smooth_compose::Bitmap>>>,
}
