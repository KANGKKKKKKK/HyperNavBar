# Preview update validation

## Implementation

- Ruin avatar bundled from https://github.com/KANGKKKKKKK.png?size=160 (GitHub returned JPEG).
- Read SystemUI `navigation_home_handle_width` and twice `navigation_handle_radius`, mapped proportionally into the preview viewport. Missing resources explicitly use an AOSP 108dp × 4dp illustration.
- Independent X/Y dimensions, rounded ends, bounded geometry and clipping.
- Slider draft values update the preview immediately; persistence remains on release.
- Existing configuration keys, defaults, ranges, Hook code, package identity and migration are unchanged.

## Automated verification

`testDebugUnitTest` and `assembleDebug` succeeded. 11 tests passed: 5 horizontal tracking tests and 6 geometry tests, including extreme offsets/scales and invalid inputs.

## Device smoke test

Installed debug APK in place on rubens / OS2.0.5.0.ULNCNXM. Settings opened and reported connected LSPosed API 102. SystemUI dimension resources were resolved (no fallback message). Changed NORMAL X/Y scales from 100% to 200%, exercised preview drag and restored both to 100%; settings remained responsive. The sampled crash buffer contained no HyperNavBar crash.

This is a bounded smoke test, not exhaustive acceptance: continuous animation frames, every state/extreme-offset combination, About-page visual inspection and a fresh SystemUI process loading the rebuilt APK were not independently verified. No SystemUI restart or device reboot was performed. No formal Release was created.
