# Rooz for Android TV

Rooz is a Persian-language app for browsing, searching, streaming, and downloading movies and TV shows from the Download Rooz service using a TV remote. The current source version is `0.5.7` and supports **Android TV and Android TV boxes running Android 8.0 or later**.

## Features

- Browse the catalog, use advanced search, view movie details, and select TV seasons and episodes.
- Control streaming with a TV remote. Choose video quality, audio tracks, and subtitles when the service provides them.
- Manage favorites, your watchlist, and watched titles with your Download Rooz account.
- Save files to `Downloads/ROOZ TV` and monitor or cancel downloads in the app.
- Activate the app on one device, protect access with a PIN, and enable required updates through GitHub Releases.

## Installation and activation

1. Install and open `Download-Rooz-0.5.7-enrollment.apk` on your TV. The enrollment screen displays a 32-character device code.
2. Build the activated APK with that code using the instructions below. Install it over the enrollment APK. Uninstalling the app or clearing its data may remove the registered Android Keystore key and require re-enrollment.
3. Set a PIN of 6 to 12 digits when you first open the activated app. The app asks for the PIN again after you return from the background and delays repeated failed attempts.
4. Sign in to your Download Rooz account in the app. Sign-in and playback require service access and a compatible Android System WebView.

## Build the APK

You need Python 3, Node.js, JDK 17 or later, Android SDK Platform 35, Build Tools 35.0.0, and an existing signing keystore. Use the same signing key to install over an existing version.

The following command builds the enrollment APK. Replace the example paths with your own.

```sh
python3 build_local.py \
  --platform /path/to/sdk/platforms/android-35 \
  --tools /path/to/sdk/build-tools/35.0.0 \
  --keystore /private/rooz.keystore
```

To build `Download-Rooz-0.5.7.apk`, add `--allowed-device` followed by the 32-character code. The APK is written to `build/`.

The build script prompts for the keystore password. For automated builds, set `ROOZ_KEYSTORE_PASSWORD` and, if the key has a different password, `ROOZ_KEY_PASSWORD`. If your environment has only a JRE, pass `--ecj /path/to/ecj.jar` to the build and verification scripts.

## Publish an update

To enable update checks, set a public GitHub repository when building the activated APK by passing `--github-repo OWNER/REPO` or setting `ROOZ_GITHUB_REPO`.

- Increase `VERSION_NAME` and `VERSION_CODE` in the [build script](build_local.py).
- Match the release tag and APK filename to the version. For example, attach `Download-Rooz-0.5.8.apk` to the stable release tagged `v0.5.8`.
- Build the APK using the same signing key and device code. After verifying the package, signature, and device compatibility, the app requires the update to continue. Confirm installation in the Android package installer.

## Tests and verification

```sh
python3 verify_local.py
```

The tests cover data extraction, networking, the app interface, playback controls, device access, and GitHub release selection. APK builds and signing have been verified in the development environment. The current version still needs end-to-end testing on a physical TV with a live account.
