# Isolandis for Android

[Download the signed APK](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Android.apk) for Android 7 or newer. This package has its own app identity and does not replace other apps.

<img src="../docs/android.png" width="300" alt="Isolandis Android library">

Choose **Add profile**, enter a URL and save. The site icon is fetched automatically, with a letter fallback. Fresh installs start with YouTube. There is no fixed profile limit. Choose **☰** for one-time visits, history and profile management. Tap the movable dot and choose **Home** to leave a website. Choose **Downloads** during playback for available sources. The dot hides in fullscreen and follows the native player controls. Open **Downloads** on Home to play offline or enable local watch history. See [offline formats and storage](../README.md#take-a-video-offline). On Android TV, use the directional pad to move and OK to select. Hold OK or press Menu for options.

Android uses System WebView and Media3. It has built-in request filtering, YouTube cosmetic rules and best-effort automatic use of visible skip buttons. It does not include the desktop filter-list manager or comparison demo. Some ads and embedded players may behave differently on your device.

On supported WebViews the app creates a new profile for each visit and requests deletion on close. On older versions it disables cookies and DOM storage and requests a cache clear when you leave. Neither mode guarantees anonymity or secure erasure. Avoid entering sensitive details on untrusted sites.

## Build

The universal APK includes an on-demand Python runtime, yt-dlp, QuickJS and FFmpeg. The build retrieves a checksum-pinned yt-dlp release from GitHub. Open this directory in Android Studio with Android SDK 35 and JDK 17 or later. Run `./gradlew assembleDebug` or `gradlew.bat assembleDebug` on Windows. Release builds are unsigned until signed by the publisher. Signing credentials are never included in the repository.

The release APK was tested on an Android 15 phone emulator for installation, opening an HTTPS page direct MP4 playback, YouTube resolution discovery and offline playback. TV and physical devices are unverified for this build.

