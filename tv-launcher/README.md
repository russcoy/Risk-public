# Home Base: a minimal home screen for Fire TV

A small Android TV launcher that replaces the cluttered Fire TV home screen with
a clock and a grid of **only the apps you pick**. No ads, no sponsored rows, no
autoplaying trailers. Built for a Hisense 65" QD6 Fire TV (65QD6SFM), but it
works on any Fire TV stick/TV running Fire OS 7 or 8, and on Google/Android TV.

Inspired by the "vibe-code your own TV OS" wave (The Verge, TechCrunch's
[People are using AI to make their smart TVs dumb again](https://techcrunch.com/2026/10/19/people-are-using-ai-to-make-their-smart-tvs-dumb-again/)).

```
 9:41
 Sunday, December 20

 [ Netflix ] [ YouTube ] [ Prime ] [ Disney+ ] [ Plex ]
 [ Spotify ] [ All apps ] [ Settings ]
```

## What it does

| Screen | Remote |
| --- | --- |
| **Home**: clock, date, weather, your pinned apps, then *Cable (HDMI 3)*, *Art mode*, *Ambient*, *All apps*, *AirPlay*, *Wi-Fi*, *Bluetooth*, *App Store*, *Fire TV home* and *Settings* | D-pad moves, **Select** opens. **Hold Select** or press **☰** on a tile to move it left/right or remove it. Back does nothing (it's home). |
| **Art mode**: full-screen public-domain paintings that change every 3 minutes, like a "frame" TV. Opens from the *Art mode* tile, or by itself after 3 minutes untouched on Home | **◀ ▶** previous/next painting, **Select** shows the title and artist again, any other button goes back to Home. |
| **All apps**: every installed app, pinned ones marked ★ | **Select** opens the app. **Hold Select** or **☰** pins/unpins it. |

On first launch it pins whichever of Netflix, YouTube, Prime Video, Disney+,
SmartTube, YouTube, Prime Video, DAZN, Hulu, Max, Plex and Spotify are installed. Change that list in
[`Pins.kt`](app/src/main/java/dev/tvhome/launcher/Pins.kt) (`DEFAULT_PINS`).

## The catch with Fire OS (read this first)

On stock Android TV you just pick a new default home app. **Fire OS doesn't let
you.** Amazon hard-wires its own launcher (`com.amazon.tv.launcher`) and ignores
other home apps. The tricks people used to get around that (disabling Amazon's
launcher over ADB, the 2025 "system user" exploit used by Launcher Manager) have
been patched: Fire OS 8.1.5.3 and 7.7.0.6 closed the last one
([AFTVnews](https://www.aftvnews.com/amazon-patches-fire-tv-exploit-that-allows-custom-launchers-disabling-updates-and-more/)).

So Home Base uses the approach that doesn't need an exploit: a tiny
**accessibility service** (`HomeWatcherService`) that notices when Amazon's
home screen comes to the front and immediately opens Home Base on top. You may
see Amazon's screen flash for a split second. It only reads the package name of
the window in front and watches for the Home key (it never blocks keys or reads
what's on screen).

On Fire OS 8 the app store, search, Find and Live are tabs *inside* Amazon's
home activity, so the watcher leaves Amazon's screen alone when you got there
from the store, voice search or the keyboard, or opened it from Home Base's
own tiles. Any other time Amazon's home shows up (Home button, backing out of
an app, boot) it swaps Home Base in. `adb logcat -s HomeWatcher` shows each
decision. Home
Base also has **App Store** and **Fire TV home** tiles for getting to Amazon's
screens on purpose.

**Don't** run `pm disable-user com.amazon.tv.launcher` or uninstall Amazon
packages to "force" it. That's the kind of thing that leaves a TV stuck and needing
a factory reset.

> Hisense QD6 sets run Fire OS (Android-based), which can sideload APKs. Check
> *Settings → My Fire TV → About*. If it ever says **Vega OS** instead, Android
> APKs won't install and this approach won't work.

## 1. Get the APK

**Easiest: download it.** Every push to this folder builds the APK in GitHub
Actions. Open the *Actions* tab → **tv-launcher APK** → the latest run →
download the `home-base-apk` artifact and unzip it (`app-release.apk`).

**Or build it yourself:**

- Android Studio: *File → Open* the `tv-launcher/` folder, then *Build → Build APK(s)*.
- Command line (needs JDK 17 and the Android SDK; set `ANDROID_HOME` or put
  `sdk.dir=/path/to/Android/sdk` in `tv-launcher/local.properties`):

  ```sh
  cd tv-launcher
  ./gradlew assembleRelease
  # -> app/build/outputs/apk/release/app-release.apk
  ```

The release build is signed with the debug key on purpose, so it installs with
no keystore setup. Fine for your own TV.

## 2. Turn on ADB on the TV

1. *Settings → My Fire TV → About*: highlight the TV's name and press **Select 7 times**
   until it says you're a developer.
2. *Settings → My Fire TV → Developer options*: turn on **ADB debugging** and
   **Apps from Unknown Sources** (or *Install unknown apps*).
3. *Settings → My Fire TV → About → Network*: note the **IP address**.

On your computer install ADB ([Platform Tools](https://developer.android.com/tools/releases/platform-tools)),
then:

```sh
adb connect 192.168.1.50:5555     # your TV's IP
# Accept the "Allow USB debugging?" prompt on the TV (tick "Always allow")
adb devices                       # should list the TV as "device"
```

## 3. Install

```sh
adb install -r app-release.apk
```

Home Base now shows up in *Your Apps & Channels*. Open it once to check it
looks right and to pin your apps.

## 4. Make it the home screen

Turn on the home-watcher service:

```sh
adb shell settings put secure enabled_accessibility_services \
  dev.tvhome.launcher/dev.tvhome.launcher.HomeWatcherService
adb shell settings put secure accessibility_enabled 1
```

(Heads up: that first command replaces any other accessibility services you
had on. Check with `adb shell settings get secure enabled_accessibility_services`
first and join them with a `:` if needed.)

Press **Home** on the remote. You should land on Home Base. It survives reboots.

**Turn it off / undo:**

```sh
adb shell settings delete secure enabled_accessibility_services
# or remove the app entirely
adb uninstall dev.tvhome.launcher
```

You can also toggle it in *Settings → Accessibility* on the TV if your Fire OS
version lists third-party services there.

## Art mode

Paintings come from the [Art Institute of Chicago's open API](https://api.artic.edu/docs/):
public-domain (CC0) paintings the museum flags as highlights, landscape ones
first so they fill the TV. The list refreshes once a day and the last ~60
images are cached, so a short internet outage doesn't blank the screen. Each
painting gets a caption (title, artist, date) for 12 seconds. A large clock, date and
the weather sit in a top corner, Amazon "ambient" style, and swap corners with each
painting so nothing stays in one spot.

Art mode keeps the screen on for up to 4 hours after the last button press,
then lets the TV's normal sleep timer take over.

Timings: `IDLE_MS` in `MainActivity.kt`, `INTERVAL_MS` in `ArtShow.kt`,
`MAX_ON_MS` in `ArtActivity.kt`.

**Amazon Ambient.** On Fire TVs that ship Amazon's Ambient Experience, an
*Ambient* tile opens Amazon's Ambient settings
(`com.amazon.tv.ftvambient.action.SETTINGS`). Starting Ambient directly needs
an Amazon-only permission, so that's as close as a regular app can get. Art mode and Ambient are
independent; use whichever you like.

**As the system screensaver (optional).** Home Base also ships the slideshow as
an Android screensaver (`ArtDream`), which would show art when the TV idles in
*any* app. Fire OS may or may not honour a third-party screensaver; try:

```sh
adb shell settings get secure screensaver_components   # note the old value to undo
adb shell settings put secure screensaver_components dev.tvhome.launcher/.ArtDream
adb shell settings put secure screensaver_enabled 1
```

Undo by putting the old value back.

## Known gaps

- The *Cable* tile shows the HDMI input inside Home Base (Fire OS blocks apps
  from opening Amazon's own HDMI player). If the TV refuses, it opens Amazon's
  home screen (with its Inputs row) instead. Hold Select on it to pick which
  HDMI port it switches to. Other inputs are still in *Settings → Inputs*.
- Alexa, profiles and Amazon's *Live* tab live inside Amazon's launcher, so
  they're hidden while the watcher is on. Voice search on the remote still works.
- A Fire OS update could change how the Amazon launcher behaves. If Home Base
  stops appearing, run `adb shell dumpsys activity activities | grep -i resumed`
  while on Amazon's home and add that package to `AMAZON_HOME_PACKAGES` in
  [`HomeWatcherService.kt`](app/src/main/java/dev/tvhome/launcher/HomeWatcherService.kt).

## Making it yours

| Change | Where |
| --- | --- |
| Starting apps | `DEFAULT_PINS` in `Pins.kt` |
| Columns | `COLUMNS` in `MainActivity.kt`, tile size in `res/values/dimens.xml` |
| Colours | `res/values/colors.xml`, background in `res/drawable/bg.xml` |
| Weather city | On the TV: press Up to the weather line and Select it (presets, search any city, or switch °F/°C; °F by default). One-click presets: `PRESETS` in `Weather.kt` |
| Clock format | `res/layout/activity_main.xml` (`format12Hour`) |

Ideas for later: your own photos in art mode,
a "continue watching" row.

## Project layout

```
tv-launcher/
├── app/src/main/
│   ├── AndroidManifest.xml          # LEANBACK_LAUNCHER + HOME filters, accessibility service
│   ├── java/dev/tvhome/launcher/
│   │   ├── MainActivity.kt          # home screen
│   │   ├── AppPickerActivity.kt     # all apps + pin/unpin
│   │   ├── TileAdapter.kt           # D-pad focusable grid tiles
│   │   ├── Apps.kt                  # list/launch installed apps
│   │   ├── Pins.kt                  # pinned apps, saved on device
│   │   ├── ArtActivity.kt           # art mode screen
│   │   ├── ArtShow.kt               # slideshow, cross-fade, captions
│   │   ├── ArtSource.kt             # Art Institute of Chicago API + image cache
│   │   ├── ArtDream.kt              # same slideshow as a system screensaver
│   │   └── HomeWatcherService.kt    # swaps Amazon's home for ours
│   └── res/                         # layouts, colours, banner, icons
└── build.gradle.kts, settings.gradle.kts, gradlew
```
