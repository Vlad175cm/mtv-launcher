# MTV Launcher

**English** | [Русский](README.ru.md)

A strictly black-and-white launcher for **Xiaomi Mi TV Stick 1080p (MDZ-24-AA / `MiTV-AESP0`)** — Android 9, ARMv7, Mali-G31.
No libraries, no settings, no wallpapers: one `Canvas`, big clock, rectangular app tiles.

Built for weak TV boxes where stock launchers feel sluggish.

![screenshot](docs/screenshot.png)

## Features

- Large `HH:MM` clock centred at the top, `DD.MM.YYYY` date underneath.
- Edge-to-edge row of app tiles with monochrome vector icons (white frame + white glyph).
- No app labels on screen.
- Focus is a white bar under the tile; the tile scales slightly.
- Fast animations: staggered entrance, focus transition, smooth scrolling.
- Gear in the top-right corner opens system Settings.
- App list is discovered automatically (`LEANBACK_LAUNCHER`, falling back to `LAUNCHER`).
  Other launchers and the app itself are filtered out.
- Back never closes the launcher (it is the Home screen).

## Tested device

| | |
|---|---|
| Device | Xiaomi Mi TV Stick 1080p |
| Model | MDZ-24-AA |
| Codename | `MiTV-AESP0` |
| OS | Android 9 (API 28) |
| CPU/GPU | ARMv7, Mali-G31 |

Should work on any Android TV 5.0+ device, but the layout and safe margins were tuned for 1080p TV output with overscan.

## Requirements

- Android 5.0+ (target SDK 28, verified on the device above).
- To build: JDK 11+ (tested with 21) and Android SDK with:
  - `platforms;android-28`
  - `build-tools;35.0.0` — important: `d8` from build-tools 34 crashes on classes compiled by JDK 21
  - `platform-tools` (for installing)

## Build

```bash
git clone https://github.com/Vlad175cm/mtv-launcher.git
cd mtv-launcher

export JAVA_HOME=$HOME/.local/opt/jdk-21   # or your JDK
export ANDROID_SDK=$HOME/android-sdk       # path to Android SDK

./build.sh
```

The result is `launcher.apk` (~21 KB). The script builds without Gradle:
`aapt2 → javac → d8 → zipalign → apksigner`, and creates a local `debug.keystore` on first run.

Installing the SDK packages:

```bash
sdkmanager --sdk_root=$HOME/android-sdk "platform-tools" "platforms;android-28" "build-tools;35.0.0"
```

## Install

Enable ADB debugging on the stick and connect over Wi-Fi:

```bash
adb connect 192.168.0.106:5555
adb install -r launcher.apk

# make it the Home screen
adb shell cmd package set-home-activity tv.min.launcher/.MainActivity
```

Verify which activity handles Home:

```bash
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Restore the stock launcher:

```bash
adb shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity
# if it is disabled:
adb shell pm enable com.google.android.tvlauncher
```

Uninstall:

```bash
adb uninstall tv.min.launcher
```

A prebuilt APK is attached to the [latest release](https://github.com/Vlad175cm/mtv-launcher/releases).

## Device preparation (short)

1. Enable **Developer options → USB debugging** on the stick, note its IP.
2. `adb connect <ip>:5555`, confirm the RSA prompt on the TV.
3. Install the launcher and set it as Home (commands above).
4. Optional but recommended for snappier UI: disable animations scales or set them to `0.5`:

```bash
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global animator_duration_scale 0.5
```

Everything here is reversible; no root required.

## Customization

All sizes derive from screen height, so the layout scales between 720p and 1080p.
Tuning knobs live in `LauncherView.layoutMetrics()`:

| Parameter | Effect |
|---|---|
| `sidePad = w * 0.043f` | safe margins (TV overscan) |
| `MAX_COLS = 5` | maximum tiles per row |
| `iconW / iconH` | tile size and elongation |
| `pClock.setTextSize(h * 0.190f)` | clock size |
| `pDate.setTextSize(h * 0.0285f)` | date size |
| `focusAnim.setDuration(200)` | focus animation speed |

### Icons

Icons are drawn in `drawGlyph()`:

- `*youtube*` → Play triangle
- `com.vk.tv` → `VK`
- `ru.kinopoisk*` → `К`
- `su.happ*` → `H`
- anything else → first letter of the label

Add your own app:

```java
} else if (pkg.equals("com.example.app")) {
    text = "EX";                       // or draw anything via Canvas
}
```

Only `#000000` and `#FFFFFF` are used. No rounded corners — everything is rectangles.

## How it works

A single `View` draws everything on a `Canvas`: clock, date, gear, tiles.
No `RecyclerView`, no fragments, no third-party dependencies — hence 21 KB and a stable
~5 ms per frame on Mali-G31 (0% jank, 0 missed vsync).

- App list and icons are loaded on a background thread and cached.
- Animations use `ValueAnimator` + `DecelerateInterpolator`, interpolating from the current value.
- Scrolling appears automatically when there are more rows than fit on screen.
- The clock updates once a minute, on the next minute boundary, not every frame.

## Project layout

```
.
├── app/src/main/
│   ├── AndroidManifest.xml            # HOME + LEANBACK_LAUNCHER
│   ├── java/tv/min/launcher/
│   │   └── MainActivity.java          # the whole launcher (~600 lines)
│   └── res/                           # theme, strings, app icon
└── build.sh                           # Gradle-free build
```

## Limitations

- No custom ordering or hiding of apps — strictly alphabetical.
- No widgets, weather or wallpapers (deliberate: they cost FPS on a weak GPU).
- Icons are monochrome by design; original colored logos are not used.
- `debug.keystore` is generated locally and never committed.

## License

[MIT](LICENSE) © 2026 Vlad175cm

This project is not affiliated with, endorsed by, or sponsored by Xiaomi.
"Mi TV Stick" is a trademark of its respective owner.

Found a bug or want a change? Open an [issue](https://github.com/Vlad175cm/mtv-launcher/issues).
