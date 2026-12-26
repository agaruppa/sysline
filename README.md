English | [Русский](README.ru.md)

<p align="center">
  <img src="res/mipmap-xxhdpi/ic_launcher.png" width="96" height="96" alt="SysLine icon" />
</p>

<h1 align="center">SysLine</h1>

<p align="center">
  A tiny home-screen widget with live system numbers — RAM, storage, CPU, battery, uptime, traffic<br />
  <sub>Six bundled fonts · follows the Minis Launcher font · no Gradle, no AndroidX, no dependencies, no permissions</sub>
</p>

<p align="center">
  <a href="https://github.com/agaruppa/sysline/releases/latest"><img src="https://img.shields.io/github/v/release/agaruppa/sysline?label=Release&color=111111" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue.svg" alt="License: GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0+" />
</p>

> **Not in the official F-Droid store**
>
> These apps are free and non-commercial — I only wanted to share them. They are not in the official F-Droid catalog: it requires at least six months of public development, and I'm not playing that game. I will not submit them again. They are distributed only from my repository: install from there if you want them, or just move on.
>
> Add the repository: https://agaruppa.github.io/fdroid/

A tiny home-screen widget that shows a few lines of live system numbers — RAM, free memory,
storage, CPU load and frequency, battery, uptime, next alarm, traffic — in the font and
alignment you like. No Gradle, no AndroidX, no dependencies, no permissions.

- Package: `com.minis.sysline`
- Version: 4.7 (versionCode 11)
- Min Android: 8.0 (API 26), targetSdk 34
- License: GPL-3.0-only
- Size: ~1.7 MB (six bundled fonts)

![SysLine widget on the home screen](docs/screenshot-home.png)

## What it does

The widget is a compact text block (default 250×56 dp, resizable). Each line is one field
you can switch on or off by tapping it in the settings screen:

| Group | Fields |
|---|---|
| Memory | RAM used / total, RAM free, phone storage free, memory card free |
| Processor | CPU load, CPU frequency |
| Battery | battery level, battery temperature |
| Network and time | traffic since boot (↓/↑), uptime, current time, next alarm |

Everything is read from values the system exposes without extra permissions — the app
requests **no permissions at all** and has no internet access.

### Settings screen

- **What to show** — grouped list of fields with switches, plus a live preview.
- **Appearance** — font (**Inter** by default; Nunito, Jost, Poppins, Literata,
  Atkinson Hyperlegible), each row in the picker previews its own font; while Minis Launcher
  is installed its font wins (see below), text size (12–20 sp),
  alignment (left / center / right),
  horizontal shift (−24…+24 dp, 0 = default), theme (Minis Launcher / light / dark).
- **On tap** — single tap action: refresh values, open settings, or open a chosen app
  (with an app picker and search). Double tap always opens settings; the right edge of the
  widget opens settings too.
- **About** — version, source link, license, font credit, and "Reset settings".

Values refresh every minute while the screen is on.

### Font from Minis Launcher (4.2, hint added in 4.3, URI fixed in 4.5)

SysLine follows the launcher's typeface the same way Minis Weather follows its colours —
the **family only, never the size**:

- On every widget update, when the settings screen opens and whenever the launcher notifies a
  change (`ContentObserver` on `content://io.github.agaruppa.minislauncher.theme` and
  `.../v1/font`), SysLine reads `font_id / font_name / font_hash` from
  `content://io.github.agaruppa.minislauncher.theme/v1/font`.
- If `font_hash` differs from the cached one, the TTF is streamed from
  `.../v1/font/file`, verified against `font_hash` (SHA-256) and copied to
  `filesDir/launcher_font.ttf`; the widget and the settings screen are then redrawn.
- `font_id="system"` means the system default typeface. If the launcher is not installed or the
  file cannot be read, SysLine falls back to its own bundled fonts (the picker above).
- The widget text is drawn into a `Bitmap` with `Canvas.drawText`/`StaticLayout` using that
  `Typeface` (a `RemoteViews` `TextView` cannot carry a typeface); sizes, colours, alignment,
  padding and the two-line ellipsis stay exactly as before.
- While the launcher font is active, the font section of the settings screen shows one line
  under the picker: **"Font follows Minis Launcher"**. Without the launcher the line is hidden.
- The provider query is throttled to at most once per second, so a burst of widget refreshes
  does not hammer the launcher's content provider; the launcher's own change notification
  still goes through immediately.

### Day/night from Minis Launcher (4.4)

The theme setting has three segments: **Minis Launcher** (auto), **Light**, **Dark**.

- In auto mode SysLine reads the `dark` column (1/0) from
  `content://io.github.agaruppa.minislauncher.theme/v1/theme` — the same launcher provider that
  supplies the font. Dark → white widget text, light → dark grey.
- The flag is cached in preferences and the provider is queried at most once per second; the
  launcher's `notifyChange` (on the provider root `content://io.github.agaruppa.minislauncher.theme`
  or `.../v1/theme`) goes through immediately and
  repaints the widget.
- The launcher itself usually runs in "follow the system" mode, so night falls by the Android
  schedule. On a system day/night change (`ComponentCallbacks.onConfigurationChanged`) SysLine
  drops the cached flag, re-reads the `dark` column from the launcher and repaints the widget.
- No launcher, no provider, no `dark` column or any error → SysLine falls back to the system
  dark mode (`Configuration.UI_MODE_NIGHT_MASK`).
- Manual **Light** and **Dark** never consult the launcher and behave exactly as before.

## Install

**APK** — take the newest asset from [Releases](https://github.com/agaruppa/sysline/releases/latest):

```
https://github.com/agaruppa/sysline/releases/latest
```

The release page also carries the SHA-256 checksum of the APK.

**F-Droid** — add the author's repository (F-Droid → Settings → Repositories → +):

```
https://agaruppa.github.io/fdroid/repo
```

The repository is signed with the key whose SHA-256 fingerprint is
`5E:EE:D6:29:49:82:2A:EE:D2:70:74:DF:33:27:EC:41:A0:D9:03:10:59:EF:56:C8:E2:16:B6:88:A7:E1:0D:EF`.
SysLine is also submitted to the official F-Droid repository.

## Build

No Gradle. The build is a shell script around the Android SDK command line tools
(`aapt2` → `javac` → `d8` → `zipalign` → `apksigner`):

```sh
SDK=/opt/android-sdk sh build.sh
```

Requirements:

- Android SDK with `build-tools` and one platform (`android.jar`); the script picks the
  newest installed ones, or use `BT=` / `PLATFORM=` to pin them.
- JDK 11+ (JDK 17 recommended). `javac -source 8 -target 8 -bootclasspath android.jar`.
- `zip` in `PATH` (if missing, `classes.dex` is added with `python3`'s `zipfile`).
- `d8` is taken from `$BT/d8` or, in build-tools 36+, from `$BT/lib/d8.jar` via `java -cp`.
- `zipalign` from build-tools, with a `python3` fallback (`ZIPALIGN_PY=`).

The script writes `SysLine-4.5.apk` (unsigned). To sign in the same run:

```sh
KS=/path/sysline-release.p12 KS_PASS_FILE=/path/.keypass KS_ALIAS=sysline \
  NAME=sysline-4.5.apk sh build.sh
```

`KS_PASS` (env) may be given instead of `KS_PASS_FILE`. Signing uses APK Signature Scheme
v1 + v2 + v3. Never commit a keystore or its password — see `.gitignore`.

Version 4.0 was built and signed with build-tools 37.0.0 / platform android-37.0 / OpenJDK 21.
Version 4.1 was built with build-tools 35.0.0 / platform android-37.0 / OpenJDK 21.
Versions 4.2, 4.3, 4.4 and 4.5 were built with build-tools 36.0.0 / platform android-36 / OpenJDK 21 on an
aarch64 Linux host (`d8` via `$BT/lib/d8.jar`).
The 4.1 sources also carry the app icon from the owner's icon set v2 (adaptive icon with a
solid `#13262D` background, a monochrome layer for themed icons on Android 13+, and legacy
PNG launcher icons in all five densities).

### Files

```
AndroidManifest.xml            manifest (versionCode 9, versionName 4.5, minSdk 26, targetSdk 34)
build.sh                       aapt2 + javac + d8 + zipalign (+ optional apksigner)
res/                           layouts, values (en + ru + night), fonts, widget provider info
res/mipmap-anydpi-v26/         adaptive launcher icon (background @color/ic_launcher_background
                               #13262D, foreground + monochrome from the owner's icon set v2)
res/mipmap-{m,h,xh,xxh,xxxh}dpi/  legacy ic_launcher.png / ic_launcher_round.png (48..192 px)
licenses/                      SIL OFL 1.1 texts for every bundled font
src/com/minis/sysline/
  Widget.java                  AppWidgetProvider: render, fields, formatting, tap actions
  LauncherFont.java            Minis Launcher font provider client (sync by font_hash, TTF cache)
  LauncherTheme.java           Minis Launcher day/night flag client (column dark, 1 s throttle)
  SysLineApp.java              Application: ContentObserver on the launcher theme provider
  SettingsActivity.java        settings screen
  M3Slider.java, M3Switch.java, SegmentedControl.java, PrefsOverlay.java, Ui.java
                               small self-drawn Material-3-like controls (no AndroidX)
fastlane/metadata/android/     F-Droid store listing (en-US, ru-RU)
```

## Signing certificate

Release APKs are signed with the SysLine release key (RSA 4096, SHA256withRSA, valid 10000 days):

```
Certificate DN:      CN=SysLine, OU=agaruppa, O=agaruppa, C=US
Certificate SHA-256: c617a62f787b63f2c9d8608613649d006132b0164a3fc93a64f569ba5f294cff
```

The keystore is **not** in this repository. Verify a downloaded APK with:

```sh
apksigner verify --print-certs sysline-4.5.apk
```

## History

Version 4.5 is the current source of truth: the launcher provider root is now `content://io.github.agaruppa.minislauncher.theme` (versions 4.2–4.4 asked `.../theme/v1/...`, which the launcher answers with an empty cursor — so neither the launcher font nor the day/night flag was ever picked up). With that fixed, the launcher font (`.../v1/font`, verified by `font_hash`) and the day/night flag (`.../v1/theme`, column `dark`) work as described below. Version 4.4: in auto mode the widget's day/night follows Minis Launcher (column `dark` from `.../v1/theme`, cached and throttled to one query per second, with the system dark mode as a fallback when the launcher is absent), the theme segment says "Minis Launcher" and the widget repaints on the launcher's change notification and, on a system day/night change, the cached flag is dropped and the launcher re-read (fallback: system dark mode). Version 4.3: the settings preview is redrawn once the preview
box has a real width (so it matches the widget scale), the font section says that the font
follows Minis Launcher while it is active, and the launcher provider is queried at most once a
second. Version 4.2: SysLine takes its typeface from Minis Launcher
(verified by `font_hash`, cached in `filesDir`) for both the widget and the settings screen,
with the bundled fonts as a fallback; the widget text is rendered into a bitmap for that.
Version 4.1 rebuilt the font picker around six bundled families with Inter as the default,
and applied the chosen font both to the widget and to the settings screen itself.
Version 4.0 was the previous release. The original 1.x–3.x sources were lost; the
project was reconstructed by decompiling the author's own installed APK (jadx) and then
extended with a new settings screen and this publication setup. Version 3.0 APKs were
signed with a debug key, so moving to the release key above requires one reinstall.

## License

SysLine is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of
the License, or (at your option) any later version — see [LICENSE](LICENSE) (GPL-3.0-only).

## Credits

Bundled fonts, all licensed under the SIL Open Font License 1.1 (see [OFL.txt](OFL.txt)
and the per-family files in [licenses/](licenses/)):

| Font | Copyright | Source |
|---|---|---|
| **Inter** (default) | © 2020 The Inter Project Authors | <https://github.com/rsms/inter> |
| **Nunito** | © 2014 The Nunito Project Authors | <https://github.com/googlefonts/nunito> |
| **Jost** | © 2020 The Jost Project Authors | <https://github.com/indestructible-type/Jost> |
| **Poppins** | © 2020 The Poppins Project Authors | <https://github.com/itfoundry/Poppins> |
| **Literata** | © 2017 The Literata Project Authors | <https://github.com/googlefonts/literata> |
| **Atkinson Hyperlegible** | © 2020 Braille Institute of America, Inc. | <https://www.brailleinstitute.org/freefont> |

Note: Poppins and Atkinson Hyperlegible ship without Cyrillic glyphs, so with Russian widget
text Android falls back to the system font for those characters. Inter, Nunito, Jost and
Literata cover Cyrillic.

No third-party libraries.
