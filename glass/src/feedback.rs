//! Request feedback on activation, never during layout or touch-down.
//! Rune delivers these to the host, which applies the user's haptic preferences.
use rune::{Haptic, ImpactStrength, Tx};

pub(crate) const ACTIVATE: Haptic = Haptic::Impact(ImpactStrength::Light);
pub(crate) const CONTEXT: Haptic = Haptic::Impact(ImpactStrength::Rigid);

pub(crate) fn action<S: 'static>(
    press: impl Fn(&mut S) + 'static,
) -> impl Fn(&mut S, &mut Tx) + 'static {
    move |s, tx| {
        press(s);
        tx.haptic(ACTIVATE);
    }
}

/// Rune already signals the full-swipe threshold. Only a direct press on
/// a revealed tray button needs an additional activation request.
pub(crate) fn swipe_action<S: 'static>(
    press: impl Fn(&mut S) + 'static,
) -> impl Fn(&mut S, &mut Tx) + 'static {
    move |s, tx| {
        press(s);
        if tx.press_point().is_some() {
            tx.haptic(ACTIVATE);
        }
    }
}

pub(crate) fn toggle(checked: bool) -> Haptic {
    if checked { ACTIVATE } else { Haptic::Selection }
}
