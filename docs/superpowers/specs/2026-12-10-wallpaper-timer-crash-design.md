# Wallpaper timer crash after Home closes (4.5.4)

## Problem

The Shield logged `RejectedExecutionException` in `MainActivity.showNextWallpaper` twice on 2026-12-08.
`showNextWallpaper` hands the decode to `wallDecoder`, and `onDestroy` shuts that executor down, but
nothing stopped the wallpaper timer (`wallTick`) first:

- `onDestroy` removed the aerial tick but not `wallTick`.
- `wallTick` re-posts itself on the shared main-looper `Handler`, so once posted it outlives the activity.
- The places and online-wallpaper downloads finish on a background thread and call
  `startWallpaperRotation()` when `hasWindowFocus()` is true. Focus loss reaches the activity after
  `onPause`, so a download landing in that gap re-posted `wallTick` after `onPause` had removed it.
  When the activity was then destroyed (a `recreate()` from settings, or Android reclaiming Home), the
  timer fired into the shut-down decoder.

## Fix

- `homeResumed`, true only between `onResume` and `onPause`, gates the timer: `startWallpaperRotation`
  posts nothing unless Home is resumed, and `wallTick` stops itself if it runs when Home is not resumed
  or is destroyed.
- `onDestroy` clears `homeResumed` and removes `wallTick` before it shuts the decoder down.
- `showNextWallpaper` returns at once when the activity is destroyed.
- Work for the decoder goes through `Background.run(executor, work)`, which does nothing (and returns
  false) for a missing or shut-down executor instead of throwing. Used for the wallpaper decode, the
  glass blur (`Backdrop.update`) and the CPU reading.
- A recreated activity gets a new `wallDecoder` (it is a per-instance field) and starts the timer again
  from its own `onResume`, so nothing needs to be rebuilt by hand.

No new threads, services or permissions; one small class.
