//! Ordered min/max envelope for RuneDroid Liquid Glass. No allocation in the Rust core.

#[derive(Debug, PartialEq)]
pub enum Error {
    InvalidInput,
    Unsorted,
}

fn emit(out: &mut [i32], first: usize, low: usize, high: usize, last: usize) -> usize {
    let mut n = 1;
    out[0] = first as i32;
    let (a, b) = (low.min(high), high.max(low));
    if a != first && a != last {
        out[n] = a as i32;
        n += 1;
    }
    if b != a && b != first && b != last {
        out[n] = b as i32;
        n += 1;
    }
    if last != first {
        out[n] = last as i32;
        n += 1;
    }
    n
}

/// Returns the number of indices written. Non-finite runs become one gap marker each.
/// On error, discard all output. Indices of equal extrema select the first occurrence.
pub fn decimate(
    times: &[i64],
    values: &[f64],
    columns: i32,
    out: &mut [i32],
) -> Result<usize, Error> {
    let len = times.len();
    if len != values.len() || len > i32::MAX as usize || out.len() < len || columns <= 0 {
        return Err(Error::InvalidInput);
    }
    if len == 0 {
        return Ok(0);
    }
    let start = times[0];
    let span = times[len - 1].wrapping_sub(start) as u64;
    let mut used = 0;
    let (mut first, mut low, mut high) = (None, 0, 0);
    let mut previous_column = -1;
    for (i, (&time, &value)) in times.iter().zip(values).enumerate() {
        if i > 0 && time < times[i - 1] {
            return Err(Error::Unsorted);
        }
        let offset = time.wrapping_sub(start) as u64;
        let column = if !value.is_finite() {
            -1
        } else if span == 0 {
            0
        } else if offset >= span {
            columns - 1
        } else if let Some(product) = offset.checked_mul(columns as u64) {
            (product / span) as i32
        } else {
            (offset as u128 * columns as u128 / span as u128) as i32
        };
        if i > 0 && column == previous_column {
            if column >= 0 {
                if value < values[low] {
                    low = i;
                }
                if value > values[high] {
                    high = i;
                }
            }
            continue;
        }
        if let Some(begin) = first {
            used += emit(&mut out[used..], begin, low, high, i - 1);
        }
        previous_column = column;
        if column == -1 {
            out[used] = i as i32;
            used += 1;
            first = None;
        } else {
            first = Some(i);
            low = i;
            high = i;
        }
    }
    if let Some(begin) = first {
        used += emit(&mut out[used..], begin, low, high, len - 1);
    }
    Ok(used)
}

/// Negative result indicates invalid input. Never reads or writes Java heap memory.
///
/// # Safety
/// The C bridge must supply aligned, non-overlapping allocations of `len` elements.
/// The first two are initialized and immutable. The last is initialized and writable.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn runedroid_decimate(
    times: *const i64,
    values: *const f64,
    len: i32,
    columns: i32,
    out: *mut i32,
) -> i32 {
    if len <= 0
        || times.is_null()
        || values.is_null()
        || out.is_null()
        || len as usize > isize::MAX as usize / 8
    {
        return -1;
    }
    let n = len as usize;
    // SAFETY: lengths checked by JNI and above, arrays borrowed only during the call.
    let (ts, vs, dst) = unsafe {
        (
            std::slice::from_raw_parts(times, n),
            std::slice::from_raw_parts(values, n),
            std::slice::from_raw_parts_mut(out, n),
        )
    };
    decimate(ts, vs, columns, dst).map_or(-1, |n| n as i32)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn spikes_and_gaps_preserve_order() {
        let mut out = [0; 10];
        let vals = [1., 9., -9., 4., 3., f64::NAN, f64::INFINITY, 2., 2., 2.];
        let n = decimate(&[1; 10], &vals, 1, &mut out).unwrap();
        assert_eq!(&out[..n], &[0, 1, 2, 4, 5, 7, 9]);
    }

    #[test]
    fn invalid_inputs_and_empty() {
        assert_eq!(decimate(&[], &[], 1, &mut []), Ok(0));
        assert_eq!(
            decimate(&[2, 1], &[0., 0.], 1, &mut [0; 2]),
            Err(Error::Unsorted)
        );
        assert_eq!(decimate(&[0], &[0.], 1, &mut []), Err(Error::InvalidInput));
        assert_eq!(decimate(&[0], &[], 1, &mut [0]), Err(Error::InvalidInput));
        assert_eq!(decimate(&[], &[], 0, &mut []), Err(Error::InvalidInput));
    }
}
