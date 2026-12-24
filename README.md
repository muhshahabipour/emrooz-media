# Emrooz Media for Android TV

Emrooz Media is a Persian-language app for browsing, searching, streaming, and downloading movies and TV shows from the Download Rooz service using a TV remote. The current source version is `0.5.18` and supports **Android TV and Android TV boxes running Android 8.0 or later**.

## Features

- Browse with a cinematic home screen, compact TV navigation rail, poster or detailed list views, advanced search, and season and episode selection.
- Control streaming with a TV remote. Choose video quality, audio tracks, and subtitles when the service provides them. Move between available series episodes from the player.
- Manage favorites, your watchlist, and watched titles with your Download Rooz account.
- Save files to `Downloads/ROOZ TV` and monitor or cancel downloads in the app.
- Install on any compatible TV and receive optional and required updates through GitHub Releases.

## Install on your TV

1. Download the latest APK from [GitHub Releases](https://github.com/muhshahabipour/emrooz-media/releases) and install it on your TV. Android may ask you to allow installs from the app that opened the APK.
2. Open Emrooz Media and sign in to your Download Rooz account. The public APK opens without enrollment or a PIN. Sign-in and playback require service access and a compatible Android System WebView.

## Build the APK

You need Python 3, Node.js, JDK 17 or later, Android SDK Platform 35, Build Tools 35.0.0, and an existing signing keystore. Use the same signing key to install over an existing version.

The following command builds the public APK with updates from this repository. Replace the example paths with your own.

```sh
python3 build_local.py \
  --platform /path/to/sdk/platforms/android-35 \
  --tools /path/to/sdk/build-tools/35.0.0 \
  --keystore /private/rooz.keystore \
  --github-repo muhshahabipour/emrooz-media
```

The public APK is written to `build/Download-Rooz-0.5.18.apk`. For private distribution, build an enrollment APK with `--enrollment`, then build a private APK with `--allowed-device` and the displayed device code. Publish the public APK for the shared update channel.

The build script prompts for the keystore password. For automated builds, set `ROOZ_KEYSTORE_PASSWORD` and, if the key has a different password, `ROOZ_KEY_PASSWORD`. If your environment has only a JRE, pass `--ecj /path/to/ecj.jar` to the build and verification scripts.

## Publish an update

Set a public GitHub repository at build time with `--github-repo OWNER/REPO` or `ROOZ_GITHUB_REPO`. Everyone installing the public APK uses the same update source.

- Increase `VERSION_NAME` and `VERSION_CODE` in the [build script](build_local.py).
- Build a new public APK with the same signing key. Match the APK filename and release tag. For example, attach `Download-Rooz-0.5.14.apk` to the stable release tagged `v0.5.14`.
- In the **Publish signed Android APK** workflow, choose **optional** for routine releases or **required** for releases users must install to continue. The workflow writes the mode on the first line of the notes. When publishing manually, start the notes with `Update mode: optional` to allow users to defer. Releases without that line use the required update flow.
- Emrooz Media checks the latest stable release at launch, on return to the foreground, and periodically while open. Optional updates offer **Later**. From v0.5.17, the update button downloads the signed APK directly in the app, checks its package, version, signature, and available SHA-256 digest, and opens the Android system package installer for user confirmation. Android may require permission to install from this source and may block installation under its security policy. Versions v0.5.13–v0.5.16 opened the release page instead, so migration from those versions may require one manual installation. Versions through v0.5.11 treat newer releases as required.

## Tests and verification

```sh
python3 verify_local.py
```

The tests cover data extraction, networking, the app interface, playback controls, device access, and GitHub release selection. APK builds and signing have been verified in the development environment. The current version still needs end-to-end testing on a physical TV with a live account.
