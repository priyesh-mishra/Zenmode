# Handover: running and testing Zen Mode on the Android emulator

A practical guide for an AI assistant (or anyone) driving the emulator from a terminal on this Windows machine. It covers what works, the exact commands, and the traps that cost time.

## 0. Ground rules

- **Only ever install debug builds on the emulator.** Always pass `-s emulator-5554` to adb, so a phone plugged in by USB can never receive one. If `adb devices` lists anything besides `emulator-5554`, leave it alone.
- Don't commit test videos or screenshots: the repo is public. Save them under `%USERPROFILE%\Downloads\` or a temp folder.
- Don't change the app's signing files (`keystore.properties`, `*.jks`). Debug builds don't need them.

## 1. Facts

| What | Value |
|---|---|
| Project folder | `C:\Users\<you>\OneDrive\Documents\zen mode` (note the space: always quote it) |
| Android SDK | `%LOCALAPPDATA%\Android\Sdk` |
| adb | `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe` |
| emulator | `%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe` |
| AVD to use | `Pixel_9` (others listed, `checkmate*`, belong to another project) |
| Device serial | `emulator-5554` |
| Screen | 1080 × 2424 px (all tap coordinates below are in these pixels) |
| Package | `com.urbanmonk.zenmode` (minSdk 31, targetSdk 36) |
| Debug APK | `app\build\outputs\apk\debug\app-debug.apk` |

In PowerShell, set these once per session:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$emu = "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe"
Set-Location "C:\Users\<you>\OneDrive\Documents\zen mode"
```

## 2. Start the emulator

The emulator never exits on its own, so **start it in the background** (a separate terminal, or your tool's background mode). Running it in the foreground blocks your shell forever.

```powershell
Start-Process $emu -ArgumentList "-avd Pixel_9 -no-snapshot-save -no-boot-anim"
```

Then wait for boot. `adb devices` showing "device" is not enough; wait for `sys.boot_completed`:

```powershell
do { Start-Sleep 5; $b = (& $adb -s emulator-5554 shell getprop sys.boot_completed 2>$null) } until ($b -eq "1")
"booted"
```

A cold boot takes about 30–90 s.

## 3. Build, install, launch

```powershell
.\gradlew.bat :app:assembleDebug -q
& $adb -s emulator-5554 install -r -t app\build\outputs\apk\debug\app-debug.apk
& $adb -s emulator-5554 shell am force-stop com.urbanmonk.zenmode
& $adb -s emulator-5554 shell monkey -p com.urbanmonk.zenmode -c android.intent.category.LAUNCHER 1
```

- `-r` reinstalls and keeps app data (streaks and so on). `-t` allows test builds.
- If install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (a Play-signed build is installed), uninstall first: `& $adb -s emulator-5554 uninstall com.urbanmonk.zenmode`. This wipes app data.
- Use `monkey` as shown to launch. It avoids guessing the activity name.

## 4. Getting past the setup screen

The home screen shows **"Perform the following actions → Set a screen lock"** and "Finish setup first" until the device has a lock. A fresh or cold-booted emulator often has none. Set an **emulator-only** test PIN:

```powershell
& $adb -s emulator-5554 shell locksettings set-pin 1234
```

Relaunch the app afterwards. To remove it later: `locksettings clear --old 1234`.

## 5. Looking at the screen

**Screenshot.** Use `exec-out`, not `shell`, so the PNG isn't mangled by line-ending conversion:

```powershell
cmd /c "`"$adb`" -s emulator-5554 exec-out screencap -p > `"%TEMP%\shot.png`""
```

(PowerShell's `>` re-encodes binary output; going through `cmd /c` keeps the bytes intact. In Git Bash a plain `> file.png` is fine.)

**Screen recording**, up to 180 s:

```powershell
& $adb -s emulator-5554 shell screenrecord --time-limit 15 /sdcard/clip.mp4
& $adb -s emulator-5554 pull /sdcard/clip.mp4 "$env:USERPROFILE\Downloads\clip.mp4"
```

Run the recording in the background if you want to tap during it. Start it, wait about 2 s, then send taps.

**What's on screen, as text** (useful instead of guessing coordinates):

```powershell
& $adb -s emulator-5554 shell uiautomator dump /sdcard/ui.xml
& $adb -s emulator-5554 shell cat /sdcard/ui.xml
```

Compose screens expose text and content descriptions there. The 3D scene does not (it's one surface).

## 6. Taps, swipes and text

```powershell
& $adb -s emulator-5554 shell input tap 540 1200
& $adb -s emulator-5554 shell input swipe 300 1200 800 1200 400   # x1 y1 x2 y2 durationMs
& $adb -s emulator-5554 shell input text "hello"
& $adb -s emulator-5554 shell input keyevent KEYCODE_BACK
```

Coordinates in this app (1080 × 2424 screen; check with a screenshot if the layout changed):

| Target | Tap |
|---|---|
| Bodhi badge on the home screen (opens the 3D island) | `195 405` |
| Bodhi on the island (plays a reaction) | about `580 1150` |
| The blossom tree (shakes, petals fall) | about `450 900` |
| "Close" on the island | top right, about `930 140` |

A one-finger swipe on the island orbits the camera.

## 7. Two-finger pinch (zoom): the hard one

`adb shell input` **cannot do multi-touch**. To pinch, write raw touch events to the touchscreen device. That needs three things:

1. **Root:** `& $adb -s emulator-5554 root`. It works on the Pixel_9 image. Without it you get "Permission denied" on `/dev/input/...`.
2. **The right device:** the screen is `virtio_input_multi_touch_1`, currently `/dev/input/event2`. Check with `& $adb -s emulator-5554 shell getevent -pl` and look for that name. The other `multi_touch_N` devices are for other displays, and touches sent to them do nothing.
3. **Pressure:** this touchscreen ignores contacts without `ABS_MT_PRESSURE` (code 58). Also send `ABS_MT_TOUCH_MAJOR` (48).

Positions are 0–32767 on both axes, not pixels: `x_raw = x_px * 32767 / 1080`, `y_raw = y_px * 32767 / 2424`.

Event codes: type 3 = ABS. Codes: 47 slot, 57 tracking id, 53 x, 54 y, 58 pressure, 48 touch major. `0 0 0` is SYN. Tracking id `4294967295` (−1) lifts a finger.

This Python script writes a pinch-out shell script (reverse the distances to pinch in). Push it and run it on the device:

```python
# mkpinch.py  usage: python mkpinch.py /dev/input/event2 pinch.sh [rev]
import sys
dev, out_path, rev = sys.argv[1], sys.argv[2], len(sys.argv) > 3
W, H = 1080, 2424
X = lambda x: int(x * 32767 / W); Y = lambda y: int(y * 32767 / H)
cx, cy, steps, lines = 560, 1150, 16, []
ev = lambda t, c, v: lines.append(f"sendevent {dev} {t} {c} {v}")
for i in range(steps + 1):
    d = 80 + i * 380 / steps if not rev else 460 - i * 380 / steps
    for s, (x, y) in enumerate([(cx - d * 0.6, cy - d), (cx + d * 0.6, cy + d)]):
        ev(3, 47, s)
        if i == 0: ev(3, 57, 100 + s); ev(3, 58, 600); ev(3, 48, 8)
        ev(3, 53, X(x)); ev(3, 54, Y(y))
    ev(0, 0, 0)
for s in (0, 1): ev(3, 47, s); ev(3, 57, 4294967295)
ev(0, 0, 0)
open(out_path, "w", newline="\n").write("\n".join(lines) + "\n")
```

```powershell
python mkpinch.py /dev/input/event2 pinch.sh
& $adb -s emulator-5554 push pinch.sh /data/local/tmp/pinch.sh
& $adb -s emulator-5554 shell sh /data/local/tmp/pinch.sh
```

- Write the file with **LF** line endings (`newline="\n"`). CRLF breaks `sh` on the device.
- **Git Bash trap:** it rewrites arguments that look like Unix paths, so `/dev/input/event2` becomes `C:/Program Files/Git/dev/input/event2`, and sendevent fails with "Max 4 arguments". Prefix commands with `MSYS_NO_PATHCONV=1`, or use PowerShell.

## 8. Logs and crashes

```powershell
& $adb -s emulator-5554 logcat -c                                  # clear first
# ...reproduce...
& $adb -s emulator-5554 logcat -d -s AndroidRuntime:E Filament:E    # crashes + 3D engine errors
& $adb -s emulator-5554 logcat -d --pid=$(& $adb -s emulator-5554 shell pidof com.urbanmonk.zenmode)
```

`-d` dumps and exits. Without it, logcat streams forever.

## 9. When things go wrong

| Symptom | Fix |
|---|---|
| adb commands hang, then `device offline` | The emulator froze. `& $adb kill-server; & $adb start-server`. If it's still offline, close the emulator process and start it again (section 2), then wait for boot. |
| Every command hangs | Some adb commands never exit. Always use timeouts for scripted runs, and never run `logcat` without `-d`. |
| "Finish setup first" on the home screen | No screen lock: section 4. |
| The app reopens straight into a focus session | A session was left running. Wait for it to end, or tap the avatar on the focus screen to open the island anyway. |
| The 3D island is blank | Wait 3–5 s after opening it (models load and the island rises in). Check `logcat -s Filament:E`. |
| Pinch does nothing | Section 7: root, the right `/dev/input/eventN`, pressure, LF endings. |
| `/sdcard/...` paths come out as `C:/Program Files/Git/sdcard/...` | Git Bash path conversion: `MSYS_NO_PATHCONV=1`. |
| Screenshot PNG won't open | Use `exec-out`, and in PowerShell redirect through `cmd /c` (section 5). |

## 10. A full smoke test

1. Start the emulator and wait for boot (section 2).
2. Build and install, set the test PIN if needed, then launch (sections 3–4).
3. Tap the Bodhi badge `195 405` and wait 5 s. Take a screenshot: Bodhi kneeling and praying on the floating island.
4. Tap Bodhi `580 1150`. Within about 2 s he shrugs, puts a hand on his heart or nods, then prays again.
5. Tap the tree `450 900`: it shakes and petals fall, land and fade.
6. Pinch out (section 7). The camera moves close but never passes through the island.
7. `logcat -d -s AndroidRuntime:E` should be empty.
