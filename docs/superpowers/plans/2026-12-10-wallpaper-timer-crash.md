# Plan: wallpaper timer crash (4.5.4)

Spec: [../specs/2026-12-10-wallpaper-timer-crash-design.md](../specs/2026-12-10-wallpaper-timer-crash-design.md)

1. Test first: `BackgroundTest` (live executor runs the work; shut-down, rejecting or missing executor is
   a no-op that returns false). Fails to compile before `Background` exists.
2. Add `Background.run`.
3. `MainActivity`: `homeResumed` set in `onResume`/`onPause`; gate `wallTick` and
   `startWallpaperRotation` on it; `onDestroy` removes `wallTick` before `wallDecoder.shutdownNow()`;
   `showNextWallpaper` returns when destroyed; decoder work goes through `Background.run`.
4. `Backdrop.update` uses `Background.run`.
5. Version 4.5.4 (versionCode 12).
6. CI builds the APK and checks its size.
