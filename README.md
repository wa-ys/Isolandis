<p align="center"><img src="assets/icon.png" width="84" alt="Isolandis"></p>

<h1 align="center">Isolandis</h1>
<p align="center"><b>Open a video site without bringing your everyday browser session along.</b></p>
<p align="center"><a href="https://github.com/wa-ys/Isolandis/releases">Download</a> · <a href="#what-gets-blocked">How filtering works</a> · <a href="#privacy-boundaries">Privacy</a> · <a href="#build-from-source">Build from source</a></p>

## Downloads

| Platform | Download |
| --- | --- |
| Android phone, tablet or TV (Android 7+) | [Android APK](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Android.apk) |
| Windows x64 | [Setup wizard](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Windows-Setup-x64.exe) or [portable ZIP](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Windows-x64.zip) |
| Linux x64 | [Linux tar.gz](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-Linux-x64.tar.gz) |
| macOS Apple silicon | [Mac ARM64 ZIP](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-macOS-arm64.zip) |
| macOS Intel | [Mac x64 ZIP](https://github.com/wa-ys/Isolandis/releases/latest/download/Isolandis-macOS-x64.zip) |

**Android** · Download the signed APK directly. A fresh install starts with a single removable YouTube profile. [Android guide and source](android/README.md).

**Desktop** · The instructions below cover Windows, Linux and macOS.

![Profile picker with website icons and the Add profile button](docs/library.png)

## Take a video offline

<img src="docs/quick.png" width="245" alt="Quick controls"> <img src="docs/videos.png" width="245" alt="Offline library with a downloaded video">

1. Open your site and start playback. Drag the floating dot anywhere convenient. Tap it for Home, Back, Reload, Switch Profile, Downloads, Video Library and History. The dot hides during fullscreen video. On Android's native player, tap to reveal the controls. Android TV remotes can use Menu.
2. Select **Downloads**, check the source and title, then select a quality if available. Keep the app open. Pause and resume are available for active transfers. Servers without validated byte ranges may restart a file. Expired links can require a fresh download.
3. From Home choose **Downloads**. Search your titles or sites. Sort by date, title or profile. Play a completed video offline with the built-in controls. Starting a local video ends the current site session. Delete unwanted files here to free space.

**Choose a quality.** Isolandis can now inspect the video page itself, including public YouTube watch pages, using yt-dlp. It offers the resolutions the site reports and uses FFmpeg to combine audio and video when needed. Direct MP4, WebM and simple HLS downloads retain their existing transfer paths. For other sources open the individual video page and choose **Downloads** from the floating dot. On YouTube, Isolandis first checks the loaded player for quality options. If those are unavailable, a separate lookup takes longer. Preparing the chosen stream can still take time.

**Downloads** shows your groups followed by individual videos. Tap a thumbnail to play, or choose **Sites** to browse by website. Search includes videos inside groups. Select **+ New group** to pick multiple videos and a cover. To organize one video, tap the checkmark on Android or the three dots on desktop. From there you can rename it, add it to a group or remove it from a group. Removing a group keeps its videos. Titles are shared across groups.

**Transfers** shows current jobs and pause or resume controls. The red ring on the floating dot shows combined progress. Open **Downloads** and select a profile to browse its saved videos. On Android, allow notifications to see progress outside the app. On desktop, closing the window during transfers minimizes it. Keep the computer awake and the app running.

Only download media you have permission to save. Availability varies by site, region and codec. The extractor contacts the video provider independently, without importing your browser cookies. It cannot unlock DRM or guarantee access to a particular title. A paused transfer may restart if a provider changes its source. The universal APK includes four Android CPU architectures and requires Android 7 or newer. [Version 1.3.0 for Android 6](https://github.com/wa-ys/Isolandis/releases/tag/v1.3.0) retains the previous feature set.

**Watch history is off by default.** Enable it in History to keep up to 150 recent page links with title, date and site profile on your device. Playback signals can include autoplay. Titles fall back to a filename or site. Most query parameters are removed, so some pages may reopen at a different position. Turn recording off to stop future entries. Clear history to remove existing ones.

Downloads and history are separate from temporary website sessions. Partial downloads keep the source address, which may contain private tokens, until completion or deletion. Stored titles, paths, selected video identifiers and local files may also be sensitive. These files use local app storage without additional encryption. Removing a profile does not remove its downloads or history.

## Designed to keep background work low

Isolandis opens one site at a time. Desktop JavaScript prefers smaller heaps. A short Windows test at 1440p averaged about 937 MiB of private memory across processes versus 1,091 MiB previously. Both runs reported zero dropped frames across four samples at approximately 12, 19, 25 and 32 seconds. This single-video comparison does not predict long-session usage. Its default resource-saving behavior limits simultaneous transfers to two, streams files to disk and stops progress refreshes when the library closes. The desktop HLS player loads on demand. Android's native player uses a 24 MiB target for its media buffer. This is not a cap on total app memory.

One packaged Windows x64 run of version 1.2.0 on an empty home screen averaged 0.42% CPU and 347 MiB of private memory across Electron processes. The test sampled once per second for ten seconds after four seconds of warm-up using Electron app metrics under Playwright. This is an idle measurement. Site scripts, decoding, resolution and hardware can substantially change usage. Run `test/videos.cjs` with `BENCH=1` and `ISOLANDIS_BIN` pointing to the executable to repeat it. This test contacts MDN for a CC0 clip.

## Site profiles

**Add profile** only needs a website URL. There is no fixed number of profiles. Even the same site can have multiple named shortcuts. Use **☰ → Manage profiles** to rename or remove them. Each visit starts a new session, so profiles do not keep separate account logins.

On a new install, YouTube is the only starter. Existing libraries are preserved. The app fetches icons from the saved sites and may load a site’s published icon from its CDN. This can contact the site when Home opens, even before you select it. Icons are cached locally. If an icon is unavailable, a letter appears until an icon can be loaded.

The sidebar stays closed until you select **☰**. It includes one-time visits, history and profile management. On desktop it also includes Privacy and the protection demo.

<img src="docs/android.png" width="260" alt="Android site profiles"> <img src="docs/edit-profile.png" width="260" alt="Saving a profile by URL">

## Why use it?

A friend sends you a video link. You want to watch it without signing into your usual accounts, collecting site cookies in your browser, or chasing pop-ups across your desktop. Open **☰**, paste the HTTPS address into Isolandis, watch, and select **Library** when you're done.

On desktop, every visit starts in a new in-memory Electron session. Even reopening the same site starts fresh. There is no account requirement or app analytics. Saving a site is optional. For profile shortcuts, only the origin of a website address is saved, leaving out the path, query and fragment.

## Desktop setup

1. Download the archive for your computer from [Releases](https://github.com/wa-ys/Isolandis/releases). Choose Windows x64, Linux x64, or macOS for Apple silicon (arm64) or Intel (x64), as available.
2. Extract the entire archive. On Windows launch **Isolandis.exe** from the extracted folder. On Linux run `./Isolandis` in the extracted folder. On macOS open **Isolandis.app**. These preview builds lack commercial code signing and Apple notarization. If your OS blocks the package, build from source or wait for a signed release.
3. Open **☰** and paste a site you trust. Leave **Save this site** unchecked for a one-time visit. Use **Library** to end the visit. In a focused website, Ctrl+W or Cmd+W also ends it.
4. For broader network filtering, open **☰ → Privacy → Download lists**. No remote lists are fetched until you ask.

## See the difference

Open **☰ → Protection demo** and switch between Off and On. Both screenshots show a **local simulation** of a pre-roll, an unwanted window and a banner. These are examples of interruptions, not measurements from a live website.

| Simulated interruptions | Protection preview |
| --- | --- |
| ![Local demo with overlays](docs/before.png) | ![Local demo with overlays hidden](docs/after.png) |

## Browsing and profiles

- Choose **Add profiles in bulk**. Paste plain text or open a .txt file. Links separated by commas, spaces or new lines become separate profiles. For one tile with alternatives, put a name on the line above the links. Use a blank line between groups. Matching automatically named standalone tiles are folded into that group. Custom-named tiles are retained.
- In a multi-site profile, tap the floating dot and choose **Alternative Sites**. Selecting an address opens it in a new session and saves it as the default for that profile, including after restart. The checkmark marks the selected address. A failed page does not trigger an automatic redirect. Paths are saved, query strings and fragments are discarded.

```text
Example profile
https://example.com
https://example.org/home

Second profile
example.net/all-movies
```
- To visit multiple sites in one session, select **Browser mode** in the menu and enter an address. The address bar is editable in this mode. Profile visits stay restricted to their site.
- Open **History** from Home or the floating controls. Recording is opt-in.

## What gets blocked?

- **Network requests.** The open-source [Ghostery adblocker](https://github.com/ghostery/adblocker) matches bundled rules. Optional [EasyList and EasyPrivacy](https://easylist.to/) network lists can be refreshed or removed locally. No remote filter scripts are executed.
- **YouTube.** With filtering enabled, Isolandis removes recognized player ad entries before playback when possible and suppresses the ambient glow. Built-in rules target known ad endpoints, hide selected promotional elements and press visible skip controls during identified ad breaks. The player filter also attempts to mute and seek past marked ads and advance past sponsored Shorts. Feed filtering uses sponsored labels on X, Facebook and Instagram. Labels can vary by language. YouTube changes its player frequently. Unskippable ads, ads delivered with video content, and creator sponsorships can remain. No promise of ad-free playback.
- **Pop-ups and redirects.** New windows are denied. Profile mode allows navigation within the same registrable site, saved alternatives in that profile and HTTPS destinations whose registrable name contains the original site name. Numbered prefixes like ww7- and hyphens are ignored. Names shorter than four characters require an exact label match. Matching names can belong to different owners, so check the destination before entering sensitive information. An unfamiliar HTTPS redirect at startup may offer **Open once** in a fresh session. Check the destination before accepting. On connection failures, choose another saved address to make it the default. Desktop visits use an in-memory cache cleared when the visit closes. Embedded media may still contact other domains.
- **Compatibility.** Toggle **Ad block** in Browser mode to reload the page with network and on-page ad filtering enabled or disabled. The pop-up and permission rules stay in place. The counter includes blocked requests, pop-ups and redirects, not individual ads.

## Privacy boundaries

![Privacy controls including optional list downloads](docs/privacy.png)

Remote content runs in a sandboxed web view with context isolation, no Node integration and no access to the library's IPC bridge. The app denies browser permission requests, display capture, site-initiated downloads and new windows. It does not import your regular browser's passwords, history, profiles or cookies.

**Isolandis is not an anonymity service or a security guarantee.** Sites can still see your IP, device characteristics, interactions, and anything you submit or choose to upload. Like other desktop applications, the app runs under your OS account. Downloaded lists and saved origins are ordinary local files. System caches or crash reports may leave traces. Use trusted HTTPS sites and keep the runtime updated. Some sign-ins, protected media and external players won't work with these restrictions. Only use content you have permission to access.

## Build from source

Requires Node.js 24 and npm. From the repository directory run

```sh
npm ci
node scripts/engines.mjs
npm test
npm start
```

Packaging downloads pinned, SHA-256 verified tools from upstream GitHub releases. See [component sources](NOTICE.md). For the optional online integration test set `TEST_YOUTUBE=1` and run `node test/videos.cjs` to download a low-resolution Blender Foundation test film and play the temporary file.

Run `npm run smoke` with a graphical desktop for a real Electron UI test using local fixtures. Run `npm run pack` to create a portable archive for the current platform under `dist/`. The [build workflow](.github/workflows/build.yml) builds packages on native runners.

### What was tested

Windows x64 source and packaged app tests cover library controls, the comparison demo, separate cookie and local storage sessions, blocked pop-ups, denied notifications and a simulated YouTube player. A short Windows live playback check also loaded a YouTube video. The synthetic test verifies skip behavior independently of live ad delivery. Cross-platform CI performs policy checks and packaging. A successful build alone does not establish playback compatibility.

## License and credits

Isolandis is licensed under [GPL-3.0-only](LICENSE). See [third-party notices](NOTICE.md) for the filtering engine, icons and other components. Independent project, unaffiliated with YouTube, Ghostery or the sites you visit.


