# Pocket Nexus 2.0 — Project Horizon

**Development branch — foundation only.** No stable release yet. This independent fork preserves the original GPL notices and streaming engine. The development APK uses its own package ID with a `.debug` suffix. Do not overwrite the original installation. See [Horizon development notes](docs/HORIZON.md).

*(formerly Artemis Pocket)*

A console-style fork of [Artemis](https://github.com/ClassicOldSong/moonlight-android) (Moonlight for Apollo/Sunshine),
built for the **Retroid Pocket 6** and other Android handhelds. It is a streaming client only: open it, pick
the PC and the game, play. (The launcher it grew into for a while — home screen, retro, cloud, apps, music,
files — was removed; it stays in the git history.)

## What's different

- **PC games**: the games installed on the PC (Steam, Epic, GOG) in a console library, started through Apollo's
  Desktop when Apollo has no entry for them; with a linked Steam account, owned games can be installed on the PC
  remotely (needs Pocket Nexus PC on the PC).
- **Console UI, fully controller-driven**: your PCs on the first screen, a game library with box-art carousel
  and blurred hero art, button hints everywhere (A / B / X / Y / START / L1 / R1).
- **Pinned games on the first screen**: any game of any PC (Y on it in the library → *Pin to Home*), right after
  your PCs. A plays it at once; a sleeping PC is woken first and the game starts when it answers.
- **Streaming over the USB-C cable** — no Wi-Fi, no router, no internet. Plug the cable into the PC and the stream starts.
- **Menu button**: assign any button (e.g. M1/M2 on the back) to open settings, or the quick menu while streaming.
- **Back (and optionally Home) acts as the Xbox Guide button** while streaming.
- **Simple settings + Advanced**: the options you actually use, laid out for a controller; every Artemis option is still under *Advanced*.
- **Retroid Pocket 6 defaults**: 1080p / 120 FPS, HEVC, balanced frame pacing, 80 Mbps over USB-C, Back as Guide.
- English and Arabic UI.
- Removed: AI 3D (OpenCV/LiteRT + 17 MB model), on-screen controller settings, PiP/portrait options. arm64 only.

## Install

Download the APK from **[Releases → latest](../../releases/tag/latest)** on the handheld and install it.
It installs next to the official Artemis (`com.artemispocket`).

## USB-C streaming setup (once)

**Retroid Pocket (USB tethering is turned off in its Android) — USB bridge**
1. Handheld: Settings → About device → tap *Build number* 7 times, then Developer options → **USB debugging** on.
2. PC: install [Apollo](https://github.com/ClassicOldSong/Apollo/releases), download the [`pc-setup`](pc-setup) folder and
   double-click **`ArtemisPocket-USB-Bridge.bat`**. It downloads ADB if needed, can start with Windows, and needs no admin rights.
3. Plug the cable in, allow USB debugging, open Pocket Nexus. First time only, pair with the PIN in Apollo's web page.

The bridge uses `adb reverse` for Apollo's TCP ports and relays the stream's UDP packets (video/control/audio)
through a single ADB tunnel. Roughly 60 Mbps is comfortable.

**Handhelds with USB tethering**: turn on USB tethering and run `ArtemisPocket-USB-Setup.bat` on the PC once.

## Home button as Guide in every app

Android hands the Home key to the launcher before any app sees it, so this needs a system-level remapper:

- **Inside Pocket Nexus (streaming)**: enable the "Pocket Nexus: Home button in the stream" accessibility
  service. It takes keys only while a stream is on screen; in every other app it filters nothing, so
  there is no input delay there (Android waits on a key-filtering service for every key of every app).
- **Everywhere (no root)**: [Key Mapper](https://github.com/keymapperorg/KeyMapper) with *Expert mode* — remap Home → key code `BUTTON_MODE`.
  Expert mode needs Wireless debugging to start (Wi-Fi on once after each reboot).
- **Everywhere (root)**: a Magisk module that maps the Home key to `BUTTON_MODE` in the controller's keylayout file.

## Cocoon

Pocket Nexus keeps every game of every paired PC on [Cocoon](https://cocoon-shell.com/)'s grid:

1. Settings → Libraries → **Games in Cocoon** → pick Cocoon's `moonlight` folder (`ROMs/moonlight`).
   One `.art` file per game goes there, named after the game (Cocoon finds its box art by the name),
   and follows the PCs' game lists on its own. Only files Pocket Nexus wrote are ever changed.
2. In Cocoon: Rescan Games, then set the Moonlight Streaming platform's player to Pocket Nexus.
3. With Cocoon as the Home app, a tap on Home is the Xbox button on the PC and holding it goes back to
   Cocoon while the game keeps running (Settings → Libraries → *Hold Home: back to Cocoon*).

Cocoon launches a game through a player named in its platform list
([`android/moonlight.yaml`](https://github.com/KansoMirai/CocoonFE/blob/main/android/moonlight.yaml)).
Pocket Nexus needs these entries there (the same `.art` files Artemis opens):

```yaml
  - name: Pocket Nexus
    app: com.pocketnexus.console/com.limelight.ShortcutTrampoline
    game: uri
    files: [art]

  - name: Pocket Nexus (development build)
    app: com.pocketnexus.console.debug/com.limelight.ShortcutTrampoline
    game: uri
    files: [art]
```

## Building

Every push builds the APK with GitHub Actions (`.github/workflows/build.yml`) and publishes it as the `latest` release.
Locally: Android Studio + NDK 27, `git submodule update --init --recursive`, then `./gradlew assembleNonRoot_gameRelease`.

Based on Artemis by ClassicOldSong and Moonlight by the Moonlight team (GPLv3). Original README: [README.upstream.md](README.upstream.md).
