//! Describe a single, immutable Direct2D Gaussian blur to the Windows
//! compositor. The only input is the OS-owned host backdrop. The effect
//! exposes parameters through the documented graphics-effects COM interface.
use super::Stage;
use windows::{
    Foundation::{IPropertyValue, PropertyValue},
    Graphics::Effects::{
        IGraphicsEffect, IGraphicsEffect_Impl, IGraphicsEffectSource, IGraphicsEffectSource_Impl,
    },
    UI::Composition::{CompositionEffectBrush, CompositionEffectSourceParameter, Compositor},
    Win32::{
        Foundation::{E_BOUNDS, E_NOTIMPL},
        Graphics::Direct2D::{
            CLSID_D2D1GaussianBlur, Common::D2D1_BORDER_MODE_HARD,
            D2D1_GAUSSIANBLUR_OPTIMIZATION_BALANCED,
        },
        System::WinRT::Graphics::Direct2D::{
            GRAPHICS_EFFECT_PROPERTY_MAPPING, IGraphicsEffectD2D1Interop,
            IGraphicsEffectD2D1Interop_Impl,
        },
    },
    core::{GUID, HSTRING, Interface, PCWSTR, Result, h, implement},
};

#[implement(IGraphicsEffect, IGraphicsEffectSource, IGraphicsEffectD2D1Interop)]
struct Frost {
    input: IGraphicsEffectSource,
}
impl IGraphicsEffectSource_Impl for Frost_Impl {}
impl IGraphicsEffect_Impl for Frost_Impl {
    fn Name(&self) -> Result<HSTRING> {
        Ok("BackdropFrost".into())
    }
    fn SetName(&self, _: &HSTRING) -> Result<()> {
        Err(E_NOTIMPL.into())
    }
}
impl IGraphicsEffectD2D1Interop_Impl for Frost_Impl {
    fn GetEffectId(&self) -> Result<GUID> {
        Ok(CLSID_D2D1GaussianBlur)
    }
    fn GetNamedPropertyMapping(
        &self,
        _: &PCWSTR,
        _: *mut u32,
        _: *mut GRAPHICS_EFFECT_PROPERTY_MAPPING,
    ) -> Result<()> {
        // No animated effect properties. Geometry is animated separately.
        Err(E_NOTIMPL.into())
    }
    fn GetSourceCount(&self) -> Result<u32> {
        Ok(1)
    }
    fn GetSource(&self, index: u32) -> Result<IGraphicsEffectSource> {
        if index != 0 {
            return Err(E_BOUNDS.into());
        }
        Ok(self.input.clone())
    }
    fn GetPropertyCount(&self) -> Result<u32> {
        Ok(3)
    }
    fn GetProperty(&self, index: u32) -> Result<IPropertyValue> {
        // D2D1_GAUSSIANBLUR_PROP order. Hard edges prevent transparent seams.
        match index {
            0 => PropertyValue::CreateSingle(7.5)?,
            1 => PropertyValue::CreateUInt32(D2D1_GAUSSIANBLUR_OPTIMIZATION_BALANCED.0 as u32)?,
            2 => PropertyValue::CreateUInt32(D2D1_BORDER_MODE_HARD.0 as u32)?,
            _ => return Err(E_BOUNDS.into()),
        }
        .cast()
    }
}
fn graph(input: IGraphicsEffectSource) -> IGraphicsEffect {
    Frost { input }.into()
}

pub fn brush(c: &Compositor) -> super::Result<CompositionEffectBrush> {
    use windows::UI::Composition::CompositionEffectFactoryLoadStatus as Load;
    let key = h!("WindowScene");
    let source = CompositionEffectSourceParameter::Create(key)
        .at("CompositionEffectSourceParameter.Create")?;
    let input = source.cast().at("QueryInterface(IGraphicsEffectSource)")?;
    let factory = c
        .CreateEffectFactory(&graph(input))
        .at("CreateEffectFactory(GaussianBlur)")?;
    let output = factory
        .CreateBrush()
        .at("CompositionEffectFactory.CreateBrush")?;
    let status = factory
        .LoadStatus()
        .at("CompositionEffectFactory.LoadStatus")?;
    // Pending is a nonterminal state. A successfully created brush can be
    // bound while the compositor finishes loading the graph.
    if status != Load::Success && status != Load::Pending {
        let stage = if status == Load::EffectTooComplex {
            "CompositionEffectFactory.EffectTooComplex"
        } else {
            "CompositionEffectFactory.Other"
        };
        factory
            .ExtendedError()
            .at("CompositionEffectFactory.ExtendedError")?
            .ok()
            .at(stage)?;
        return Err(super::failure(stage));
    }
    let scene = c.CreateHostBackdropBrush().at("CreateHostBackdropBrush")?;
    output
        .SetSourceParameter(key, &scene)
        .at("SetSourceParameter(WindowScene)")?;
    Ok(output)
}

#[cfg(test)]
pub(super) fn exercise_graph(count: usize) {
    // A real COM source pin allows the same graph to be queried without
    // creating a compositor, host brush, desktop or graphics device.
    #[implement(IGraphicsEffectSource)]
    struct Pin;
    impl IGraphicsEffectSource_Impl for Pin_Impl {}
    for i in 0..count {
        let input: IGraphicsEffectSource = Pin.into();
        let description = graph(input.clone());
        assert_eq!(description.Name().unwrap(), "BackdropFrost");
        // Query the WinRT/COM ABI exactly as Composition would. Keep the
        // interface alive past the original description to exercise AddRef.
        let effect = description.cast::<IGraphicsEffectD2D1Interop>().unwrap();
        drop(description);
        unsafe {
            assert_eq!(effect.GetEffectId().unwrap(), CLSID_D2D1GaussianBlur);
            assert_eq!(effect.GetPropertyCount().unwrap(), 3);
            assert_eq!(effect.GetSourceCount().unwrap(), 1);
            assert_eq!(effect.GetSource(0).unwrap(), input);
            let sigma = effect.GetProperty(0).unwrap();
            let mode = effect.GetProperty(1).unwrap();
            let edge = effect.GetProperty(2).unwrap();
            assert_eq!(
                effect.GetProperty(3 + i as u32).unwrap_err().code(),
                E_BOUNDS
            );
            assert_eq!(effect.GetSource(1 + i as u32).unwrap_err().code(), E_BOUNDS);
            drop(effect);
            assert_eq!(sigma.GetSingle().unwrap(), 7.5);
            assert_eq!(
                mode.GetUInt32().unwrap(),
                D2D1_GAUSSIANBLUR_OPTIMIZATION_BALANCED.0 as u32
            );
            assert_eq!(edge.GetUInt32().unwrap(), D2D1_BORDER_MODE_HARD.0 as u32);
        }
    }
}
