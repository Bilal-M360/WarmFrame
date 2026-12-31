# WarmFrame

A free, private blue-light filter for **Android**. It warms and dims your screen in the evening so it's easier on your eyes before bed: no ads, no tracking and no internet access.

**[⬇ Download the latest APK](https://github.com/Bilal-M360/WarmFrame/releases/latest/download/WarmFrame.apk)** · Android 8.0 or newer · Android only (there's no iPhone version)

## Screenshots

| Colour | Filter on | Settings | Customise |
|---|---|---|---|
| <img src="screenshots/colour-tab.png" width="200"> | <img src="screenshots/filter-on.png" width="200"> | <img src="screenshots/settings.png" width="200"> | <img src="screenshots/customise.png" width="200"> |

On/off controls stay in your notifications:

<img src="screenshots/notification.png" width="420">

## What it does

WarmFrame lays a warm tint over everything on your screen, cutting the blue light screens give off. You choose how warm, how strong and how dim, and switch it on or off from the app, your notifications or a Quick Settings tile.

## Features

- **Colour temperature, intensity and screen dim**: dimming is separate from your phone's brightness. A live readout shows how much blue light is blocked.
- **Presets**: Evening, Night, Bedtime and Max block (pure red), plus your own custom presets. You can save, rename, reorder (drag in Edit mode) and back them up to a file.
- **Quick control**: a notification with Off / Weaker / Stronger buttons, a Quick Settings tile and a snooze. If your phone clears the notification overnight, it comes back when you unlock.
- **Schedules**: sunset to sunrise worked out on your phone from a postcode or town (no GPS), or fixed times.
- **Pause in chosen apps** *(optional, off by default)*: the filter switches off while apps you pick are open, such as Photos or YouTube. It only asks for Usage Access if you turn it on.
- **Accessibility mode** *(optional)*: also tints the status bar, notifications and lock screen, and blocks up to about 95% of blue light instead of 80%.
- **Customise** *(palette icon, top right)*: pick an accent colour (or match your wallpaper on Android 12+), a pure black background for AMOLED screens, smooth fades and one of 8 app icons.
- **Light on battery**: no background polling unless you use "Pause in apps", and no third-party libraries.

## Privacy

WarmFrame has **no internet permission**, so it can't send anything anywhere. Settings stay on your phone. It doesn't use location, contacts, photos, the microphone or the camera. Everything optional is off until you switch it on.

## Install

1. **[Download WarmFrame.apk](https://github.com/Bilal-M360/WarmFrame/releases/latest/download/WarmFrame.apk)** on your Android phone and open it.
2. If asked, allow your browser or Files app to **install unknown apps**.
3. **Google Play Protect will show a warning** that it doesn't recognise the app. That's expected for any app installed from outside the Play Store. Tap **Install anyway** (or *More details → Install anyway*), or let it scan the app first.
4. Open WarmFrame and follow the three-step setup.

Not sure about installing an app from GitHub? That's reasonable. **All the source code is in this repository**, so you, or someone you trust, can read exactly what it does before installing. Every APK in Releases is built from this code by GitHub Actions, and you can see each build log under the **Actions** tab.

**Updating:** in the app, tap **ⓘ → Get the latest version on GitHub**, or download the new APK from Releases, and open it. It installs over the old version and keeps your settings.

## Building it yourself

Every push to `main` builds the APK with GitHub Actions and publishes it as the single **latest** release. The build needs a repository secret named `WARMFRAME_KEYSTORE` (the signing key, base64-encoded). To build locally, open the project in Android Studio and choose **Build → Build APK(s)**.

---

Made by Bilal.

The logo uses the Rubik Mono One font, under the SIL Open Font License (see `licenses/`).
