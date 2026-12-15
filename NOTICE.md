# Third-party components

- [Electron](https://github.com/electron/electron) (MIT) and Chromium. Electron packages include the runtime license and Chromium notices.
- [Ghostery adblocker](https://github.com/ghostery/adblocker) (MPL-2.0). Source is available from that repository. The exact installed versions are recorded in package-lock.json. Isolandis supplies its own rules in app/policy.cjs and site-specific behavior in app/lookup/shield.js.
- [tldts](https://github.com/remusao/tldts) (MIT) uses Public Suffix List data for site boundaries.
- [Lucide](https://github.com/lucide-icons/lucide) icons are included with [their license](assets/icons/LICENSE).
- [EasyList and EasyPrivacy](https://easylist.to/pages/licence.html) are optional user downloads and are not bundled.

The lighthouse illustration and app mark were created for Isolandis. YouTube is a trademark of Google LLC.

## Video tools in 1.4.0

- [yt-dlp 2026.12.12](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12) and [source and licensing](https://github.com/yt-dlp/yt-dlp/tree/2026.12.12#licensing). The standalone releases include additional components under their respective licenses.
- [Desktop FFmpeg packages and accompanying sources](https://github.com/eugeneware/ffmpeg-static/releases/tag/b6.1.1), [build scripts](https://github.com/eugeneware/ffmpeg-static) and [FFmpeg source](https://github.com/FFmpeg/FFmpeg/tree/n6.1.1).
- Android uses the [youtubedl-android library and FFmpeg module](https://github.com/yausername/youtubedl-android), Maven artifacts io.github.junkfood02.youtubedl-android version 0.18.1. [Runtime build instructions](https://github.com/yausername/youtubedl-android/blob/master/BUILD_PYTHON.md).
- [hls.js](https://github.com/video-dev/hls.js) for local HLS playback on desktop.
