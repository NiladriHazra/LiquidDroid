SM-S721B · Android API 37 · 1080×2340 · 120 Hz target · 4 measured 700 ms gestures per page per build

Before APK `b847898c47af4d7485556e538c9eedec7939a7f0d7ed498243c7120e0a6e8d65`

After APK `27f28bd98f2a33fb0642ca63697bed0238eeedf83035121cd6afe9a623c4a4d6`

| Page | Intervals | Presented/s | Rate ratio | p50 ms | p95 ms | p99 ms | Est. missed slots % |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Glass | 28 → 153 | 13.9 → 89.2 | 6.42× | 70.802 → 8.338 | 133.314 → 20.402 | 266.657 → 25.246 | 88.43 → 25.73 |
| Catalog | 38 → 150 | 18.5 → 78.3 | 4.22× | 50.025 → 8.336 | 83.342 → 24.960 | 149.995 → 149.962 | 84.55 → 34.78 |
| Adaptive | 202 → 205 | 118.9 → 120.1 | 1.01× | 8.329 → 8.328 | 8.413 → 8.386 | 8.535 → 8.777 | 0.98 → 0.00 |

Before → after. Display refresh snapshots included 60 Hz, 120 Hz.
Rate ratios use unrounded pooled presentation rates over the 100–520 ms motion window.
Percentiles describe presentation intervals. Lower is better.
