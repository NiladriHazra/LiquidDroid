//! Describe a single, immutable Direct2D Gaussian blur to the Windows
//! compositor. The only input is the OS-owned host backdrop. The effect
//! exposes parameters through the documented graphics-effects COM interface.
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
    input: CompositionEffectSourceParameter,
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
        self.input.cast()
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
pub fn brush(c: &Compositor) -> Result<CompositionEffectBrush> {
    let key = h!("WindowScene");
    let graph: IGraphicsEffect = Frost {
        input: CompositionEffectSourceParameter::Create(key)?,
    }
    .into();
    let factory = c.CreateEffectFactory(&graph)?;
    let output = factory.CreateBrush()?;
    if factory.LoadStatus()?
        != windows::UI::Composition::CompositionEffectFactoryLoadStatus::Success
    {
        factory.ExtendedError()?.ok()?;
        return Err(windows::Win32::Foundation::E_FAIL.into());
    }
    output.SetSourceParameter(key, &c.CreateHostBackdropBrush()?)?;
    Ok(output)
}
