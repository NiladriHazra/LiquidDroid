//! Nearest-rank percentiles over the unrounded monotonic-clock samples.
pub fn percentiles(mut ns: Vec<u128>) -> [u128; 3] {
    assert!(!ns.is_empty());
    ns.sort_unstable();
    [50, 95, 100].map(|p| ns[(ns.len() * p).div_ceil(100) - 1])
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn nearest_rank_keeps_tails_and_ties() {
        assert_eq!(percentiles(vec![1]), [1; 3]);
        assert_eq!(percentiles((1..=32).rev().collect()), [16, 31, 32]);
        let mut times = vec![9; 96];
        times[..4].fill(100);
        assert_eq!(percentiles(times), [9, 9, 100]);
    }
}
