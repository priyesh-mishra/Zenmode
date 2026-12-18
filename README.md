# Zen Mode

A focus-lock app for Android. Start a session and leaving the Zen screen locks the
phone. Incoming calls still come through. Ambient sound plays for the duration.

Builds to a debug APK today: `./gradlew assembleDebug`.

## Requirements

JDK 21 (LTS), Android SDK platform 36.

Do not "upgrade" to a newer JDK without also moving Gradle. Gradle 8.13 supports
Java up to 23; Java 24 needs Gradle 8.14 and Java 25 needs Gradle 9.1. AGP 8.x
requires Java 17 as a floor. JDK 21 sits comfortably inside both bounds and is
what Android Studio itself ships as its bundled runtime.

## How enforcement works

The mechanism is `DevicePolicyManager.lockNow()`, backed by the `force-lock`
device-admin policy. When the user leaves the Zen screen, the app does not try to
draw over what they went to — it turns the screen off and drops them at the
keyguard. Getting anywhere costs a PIN entry, and returning lands back on the Zen
screen.

Two lifecycle signals drive it, and they catch different escapes:

| Signal | Catches |
| --- | --- |
| `onPause()` | Home, Recents, app switch — another activity came forward |
| `onWindowFocusChanged(false)` | Notification shade, quick settings — a *system* window took focus without pausing us |

The second is the important one. Third-party overlays draw beneath the status
bar, so an overlay-based blocker cannot cover the shade. This app doesn't try:
pulling the shade is treated as an exit attempt and answered with a screen lock.

Screen pinning (`startLockTask()`) is layered on top. It works without Device
Owner and suppresses Home and Recents at the system level.

Returning to the Zen screen after unlock is not automatic: without pinning, the
task in front after the keyguard is whatever the user escaped to. So for the
length of a session `ZenSessionService` listens for `ACTION_USER_PRESENT` and
relaunches `ZenLockActivity` (skipped during calls). The receiver must be
registered `RECEIVER_EXPORTED` — the broadcast comes from SystemUI's uid, so a
not-exported receiver never hears it — and the relaunch uses the
`SYSTEM_ALERT_WINDOW` background-activity-start exemption.

## Why not an AccessibilityService

The obvious implementation is an accessibility service, and it is a dead end.

Google Play's policy explicitly disqualifies app blockers, screen-time managers,
parental controls and digital wellbeing apps from declaring
`isAccessibilityTool="true"`. Worse, Android 17's Advanced Protection Mode
automatically revokes accessibility permission from non-accessibility apps and
blocks the user from re-granting it. An accessibility-based build would silently
stop working on those devices.

`force-lock` went the other way. When Google deprecated the device-admin API, two
policies were preserved for consumer apps — `wipe-data` and `force-lock` — because
consumer anti-theft apps depend on them. This app builds on the one Google chose
to keep.

`wipe-data` is deliberately **not** requested. It is not needed, and asking for it
would put the listing under far heavier review.

## Permissions

| Permission | Why |
| --- | --- |
| Device admin (`force-lock`) | The entire enforcement mechanism |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keeps the session and audio alive |
| `READ_PHONE_STATE` | Detects calls so enforcement stands down |
| `SYSTEM_ALERT_WINDOW` | Background-activity-start exemption so `BootReceiver` can relaunch the lock screen. Not used to draw anything |
| `RECEIVE_BOOT_COMPLETED` | Resumes an interrupted session |
| `POST_NOTIFICATIONS` | The ongoing session notification |

No accessibility service. No usage-stats access — enforcement is driven by this
app's own activity lifecycle, which is cheaper and needs no extra grant.

## Two ordering constraints that fail silently

**Start the service from a visible activity.** A `mediaPlayback` foreground
service only gets While-In-Use capability if started while the app is in the
foreground. Without WIU, Android 17 *mutes the audio without throwing* —
`AudioTrack.write()` just emits silence and nothing appears in logcat. This is why
`ZenSessionService` is started from `ZenLockActivity.onResume()`, and why
`BootReceiver` launches the activity rather than the service.

Force it to throw instead of muting while testing:

```bash
adb shell cmd audio set-enable-hardening throw
```

**The timer stores remaining time, not an end timestamp.** Without Device Owner
there is no `DISALLOW_CONFIG_DATE_TIME`, so the wall clock is user-mutable and an
end-timestamp scheme would let anyone finish a session by moving the clock
forward. Each tick credits `min(monotonicDelta, wallDelta)`, so clock changes
cannot advance a session. See the comment in `SessionStore` for the reboot
trade-off.

## Disarming a build you are developing

Read this before installing on a device you care about.

**`adb shell dpm remove-active-admin` does not work on a normal build.** It fails
with "Attempt to remove non-test admin". `adb uninstall` also fails, with
`DELETE_FAILED_DEVICE_POLICY_MANAGER`, for as long as the admin is active. On a
release-style install the *only* way out is Settings → Security → Device admin
apps → deactivate, and reaching Settings during a session trips enforcement and
locks the screen.

Two things make development sane:

1. `app/src/debug/AndroidManifest.xml` marks debug builds `testOnly`, which
   restores the ADB escape:

   ```bash
   adb shell dpm remove-active-admin com.urbanmonk.zenmode/.admin.ZenDeviceAdminReceiver
   ```

2. Force-stop disarms enforcement immediately without touching device admin —
   the app cannot lock anything if it is not running:

   ```bash
   adb shell am force-stop com.urbanmonk.zenmode
   ```

To end a stuck session outright, `adb shell pm clear com.urbanmonk.zenmode` wipes the
persisted countdown.

## Testing on the emulator

More of this is testable on an emulator than expected — `lockNow()`, keyguard,
screen pinning and simulated calls all behave correctly. Provision an AVD without
touching the UI:

```bash
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb shell locksettings set-pin 1234
adb shell dpm set-active-admin com.urbanmonk.zenmode/.admin.ZenDeviceAdminReceiver
adb shell pm grant com.urbanmonk.zenmode android.permission.READ_PHONE_STATE
adb shell pm grant com.urbanmonk.zenmode android.permission.POST_NOTIFICATIONS
adb shell appops set com.urbanmonk.zenmode SYSTEM_ALERT_WINDOW allow
```

Useful probes while a session runs:

| What | Command |
| --- | --- |
| Did the screen lock? | `adb shell dumpsys power \| grep mWakefulness` |
| Is pinning engaged? | `adb shell dumpsys activity activities \| grep mLockTaskModeState` |
| Is the ambient track live? | `adb shell dumpsys audio \| grep -A2 AudioPlaybackConfiguration` |
| Simulate a call | `adb emu gsm call 5551234567` then `adb emu gsm cancel 5551234567` |

Note that pinning masks the `lockNow()` path: while `mLockTaskModeState=PINNED`
the system swallows Home and the shade, so nothing reaches the enforcer. Run
`adb shell am task lock stop` first to test the layer underneath.

## Testing checklist

Verified on an Android 14 emulator:

- Home with pinning off → `mWakefulness=Asleep`, keyguard shown
- Home and shade expansion while pinned → both suppressed by the system
- Clock moved forward 1 hour → session advanced only by real elapsed time
- Incoming call → no lock even with the Zen activity backgrounded
- Ambient `AudioTrack` reaches `state:started` with audio focus granted
- Force-stop → enforcement stops, Settings stays reachable
- Timer expiry → session inactive, service stopped, pinning released, audio stopped
- Sound preview in Settings plays and the choice persists
- Live wallpaper renders on the lock screen

Still needs real hardware:

- Reboot mid-session → Zen screen returns after unlock, audio still plays
- Android 17 audio hardening (API 34 does not exercise it — see above)
- OEM battery-manager survival on MIUI / Oppo / Vivo / Realme
- Deactivating device admin in Settings ends the session cleanly

## Known limits

These are inherent to shipping outside Device Owner, not bugs to fix.

- **Escapable in under a minute.** Unlock, reach Settings → Apps → force stop.
  This has to remain possible: Play policy prohibits apps that prevent the user
  from disabling or uninstalling them. The product is friction, not a cage.
- **No lock without a secure keyguard.** If there is no PIN or biometric the
  keyguard is one swipe. Setup refuses to start a session without one.
- **Hardware power-off cannot be blocked.** Holding power for ~10 seconds cuts
  power at the PMIC, below the OS. `BootReceiver` makes it cost a reboot rather
  than ending the session.
- **Safe mode disables the app entirely.** `DISALLOW_SAFE_BOOT` is Device Owner
  only.
- **OEM battery managers.** MIUI, Oppo, Vivo and Realme kill background apps and
  need per-app autostart whitelisting. Expect this to be the largest source of
  bug reports. The `mediaPlayback` service type helps but does not eliminate it —
  an onboarding flow that walks users into those OEM settings is still needed.

## Before publishing

- Play Console requires a foreground-service-type declaration for
  `mediaPlayback`: description, user impact, and a demo video showing
  user-initiated, perceptible use.
- Device admin usage will need justification. Keep the framing on locking the
  screen during a user-started session, and keep `wipe-data` out of the manifest.
- Target API 36+ — required for new submissions.
- The ambient audio is synthesised at runtime (brown noise, `AudioTrack`), so
  there are no audio files and no music licensing exposure. If you later ship
  recorded tracks, you need documented rights to every clip, and Media3's
  `MediaSessionService` becomes the better player. If you go that route, strip
  the exposed commands in `MediaSession.Callback.onConnect()` — a default session
  publishes transport controls to the lock screen, which is both a distraction
  and a small escape hatch.

## Layout

```
app/src/main/java/com/urbanmonk/zenmode/
├── admin/ZenDeviceAdminReceiver.kt   device admin, activation intent
├── audio/
│   ├── Dsp.kt                        filters, noise, blip primitives
│   ├── SoundGenerator.kt             rain, stream, wind, forest, ocean, drone
│   ├── AmbientSound.kt               selectable textures + loudness trim
│   └── AmbientPlayer.kt              AudioTrack render loop + audio focus
├── boot/BootReceiver.kt              resumes a session after reboot
├── enforce/LockEnforcer.kt           lockNow() with debounce and guards
├── service/ZenSessionService.kt      foreground service, countdown, notification
├── session/SessionStore.kt           tamper-resistant persisted timer
├── session/ZenState.kt               cross-component enforcement flags
├── settings/ZenPrefs.kt              sound, wallpaper, last duration
├── telephony/CallMonitor.kt          stands down during calls
└── ui/
    ├── MainActivity.kt               dial, setup checks, start
    ├── SettingsActivity.kt           sound picker with preview, wallpaper grid
    ├── ZenLockActivity.kt            the Zen screen; triggers enforcement
    ├── components/Glass.kt           frosted surfaces
    ├── components/DurationDial.kt    clock-face duration picker
    └── wallpaper/ZenWallpaper.kt     static and animated backgrounds
```

## Sound and wallpaper

**Sound defaults to silence.** A focus tool that starts making noise the moment
you commit to it works against the thing it is for. With `NONE` selected the
player takes no audio focus at all, so your own music keeps playing.

All ambience is **synthesised at runtime** rather than played from files:
filtered noise for rain and wind, band-passed noise with pitch-swept blips for
running water, and a wind bed with grouped chirp phrases for forest. This keeps
the APK small, avoids an audible seam at every loop point, and means there is no
music licensing to clear for Play distribution. Textures are trimmed to matched
loudness in `AmbientSound.gain`.

Backgrounds come in two kinds.

**Photographs** — a bundled forest stream, plus any image the user picks from
their own gallery via `PickVisualMedia` (no storage permission required). Photos
get a slow Ken Burns drift over 50 seconds, reversing so there is never a jump
cut, and a darkening scrim. The scrim is not decoration: the countdown is
near-white and sits over whatever the photo contains, which on the bundled image
is the brightest part of the frame. `scrim` is dialled higher on the home and
settings screens, which carry small secondary labels that a photo otherwise
swallows, and left near neutral on the lock screen where a single large numeral
is all that has to survive.

A picked photo is copied into app storage rather than referenced by URI: picker
grants do not survive a reboot, and `BootReceiver` has to redraw the lock screen
with no user interaction.

**Drawn gradients** — the nine abstract backgrounds, five of which animate.
These are Compose canvases, deliberately *not* Android live wallpapers
(`WallpaperService`), since the goal is a backdrop inside a session rather than
replacing the user's home screen, which would outlive the session.

Procedural drawing was tried for a realistic river scene and abandoned. Vector
canvas work renders as clean geometry, so water came out as a wireframe grid and
trees as triangles. Realism needs photographic data; there is no procedural
shortcut at this fidelity.

> **Before publishing:** the bundled `wallpaper_forest_stream.jpg` was supplied
> as an AI-generated image. Confirm you hold distribution rights for it, and
> note that several conventional stock-photo licences specifically prohibit
> wallpaper apps because redistributing the image *is* the product.
