# Stability audit remediation

## Changes

- Central schema preserves existing keys, defaults and ranges. Invalid stored values are safely normalized; recognized invalid imported fields reject the entire document before an editor is created.
- New versioned snapshots contain all 29 handle settings, including defaults. Legacy MIUI Extra array backups retain sparse-merge semantics. Launcher icon preference is excluded from both imports and snapshots.
- Document IO and JSON work run off the UI thread, with a 256 KiB byte limit and strict UTF-8 decoding. Successful restore notifies SystemUI even if the initiating Activity was destroyed.
- Offline settings are explicitly read-only; service-bound edits refuse writes after disconnect rather than falling back to local storage. No automatic local-to-remote overwrite.
- Alpha animator listeners are cleared on retargeting; effective blur mode consistently controls values and rendering. Unsupported/failed blur falls back to alpha.
- Module-owned zero alpha/scale no longer automatically blocks press handling. External setter hiding is tracked separately, with reconciliation after external property-animation restoration.
- Input proxies implement Object methods safely; partial initialization disposes resources. Core hook failures roll back collected handles; optional groups fail independently with diagnostics.
- UI callbacks are dispatched to the main thread with failure boundaries. Layout rebuild cancels stale animations/tasks; generation checks reject obsolete work.
- Partial signing configuration reports missing field names without values. KEY_PASSWORD and legacy KEY_PWD are supported.

## Verification

Full debug build and JVM tests passed: 27 tests, 0 failures/errors. Independent static review found two additional boundary issues (stale hide latch and restore notification after Activity destruction); both were corrected before the final build.

Final tested APK SHA-256: `af979ab3fe725ab8e45f203d2c79f1304ba778c1050794a91aa621fce8920ae1`.

The debug APK was installed in place on the user's K50. SystemUI was restarted (PID 5788 -> 29368); LSPosed logs for the new process confirmed API 102 initialization, HomeHandleHooker installation and input monitor registration. A subsequent rightward horizontal-follow event was logged. The new SystemUI PID remained running during follow-up checks; sampled logs did not show a new module crash.

## Limits

This is not exhaustive UI/ROM acceptance. API 101, Android T legacy input registration, advanced-material switching, rotation, all zero-size press combinations, SAF lifecycle/disconnect races, and global View-setter hook performance need further runtime coverage. The physical screen was in use by another application, so no additional interactive test sequence was forced. No formal Release was published.
