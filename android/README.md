# Isolandis for Android

[Download the signed APK](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Android.apk) for Android 6 or newer. This package has its own app identity and does not replace other apps.

<img src="../docs/android.png" width="300" alt="Isolandis Android library">

Enter an HTTPS address and tap **Open site**. Saving is optional. The address field saves just the site origin. Select **Add profile** for a custom name and avatar, or add three optional examples from the empty library. Long-press a profile to edit or remove it. Tap **Home** to leave a website. On Android TV, use the directional pad to move and OK to select. Hold OK for options.

Android uses System WebView and Media3. It has built-in request filtering, YouTube cosmetic rules and best-effort automatic use of visible skip buttons. It does not include the desktop filter-list manager or comparison demo. Some ads and embedded players may behave differently on your device.

On supported WebViews the app creates a new profile for each visit and requests deletion on close. On older versions it disables cookies and DOM storage and requests a cache clear when you leave. Neither mode guarantees anonymity or secure erasure. Avoid entering sensitive details on untrusted sites.

## Build

Open this directory in Android Studio with Android SDK 35 and JDK 17 or later. Run `./gradlew assembleDebug` or `gradlew.bat assembleDebug` on Windows. Release builds are unsigned until signed by the publisher. Signing credentials are never included in the repository.

The release APK was tested on an Android 15 phone emulator for installation, opening an HTTPS page and direct MP4 playback. TV and physical devices are unverified for this build.

