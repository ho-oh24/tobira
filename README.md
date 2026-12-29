<img src="assets/icon.svg" width="64" height="64" alt="">

# tobira

English | [日本語](README.ja.md)

tobira is a lightweight Android browser with the essentials built in.

It uses Android System WebView as its rendering engine and builds tab management and browsing UI on top of it, with gestures and pie menus designed for comfortable everyday use.

Rather than adding complex mechanisms like account sync or browser extensions, it stays simple and self-contained with focused customization.

<p>
  <img src="assets/screenshot-main.png" width="196" alt="Main browsing screen">
  <img src="assets/screenshot-menu.png" width="196" alt="Floating menu drawer">
  <img src="assets/screenshot-split.png" width="196" alt="Split view">
  <img src="assets/screenshot-pie.png" width="196" alt="Pie menu">
</p>

## What It Does and Doesn't Do

| Feature | Supported | Notes |
| --- | :---: | --- |
| Bar position and auto-hide | Yes | Top or bottom (left/right as well for the tab bar). Supports changing bar thickness, hiding the tab bar, and hiding bars on scroll |
| Gesture controls | Yes | Swipe the address bar sideways to switch tabs; swipe a tab down to close or up for the tab list; swipe the address bar up to open the menu drawer |
| Editable menus | Yes | Customize items in both context menus (pie or list) and the menu drawer |
| Split view | Yes | Drag a tab onto the page area to view two tabs side by side or stacked |
| Quick search engine switching | Yes | Swipe the engine icon dial vertically while typing in the address bar, or use keywords like `g query` |
| Local-only suggestions | Yes | Matches local history and bookmarks only; nothing is sent to external suggestion APIs while typing |
| Ad and tracker blocking | Yes | Subscribes to Adblock Plus filter lists (EasyList, AdGuard Japanese, and EasyPrivacy by default) with per-site toggles |
| Element hiding | Yes | Supports `##` cosmetic rules in filter lists (no manual element picker on the page) |
| Search result site filtering | Yes | Supports uBlacklist subscription lists on Google, Bing, and DuckDuckGo |
| Background playback | Yes | Keeps video and audio playing when you switch to another app, with notification and lock screen controls |
| Built-in PDF viewer | Yes | Renders PDFs in an isolated process without access to browser data or the network |
| Private tabs | Yes | Tabs that leave no history, cookies, or site data behind |
| Night mode, desktop site, text size | Yes | Toggle from the menu. Also includes light/dark app themes and 5 color themes |
| QR code scanner | Yes | Uses the Google Play services scanner (no camera permission needed for the browser) |
| Password autofill | Yes | Works with standard Android Autofill services such as Bitwarden |
| Bookmark and settings export | Yes | Import/export bookmarks as HTML; save and restore all settings to a file |
| Passkeys | No | Not supported due to WebView limitations (use "Open with" in the menu to hand off to another browser) |
| Account or cloud sync | No | No server or built-in sync |
| Chrome extensions / userscripts | No | Not supported on WebView; only core features are built in |

## Requirements and Installation

- Android 10 (API 29) or higher
- Download the APK from [Releases](https://github.com/ho-oh24/tobira/releases). You can also add the repository URL to [Obtainium](https://github.com/ImranR98/Obtainium) to track updates.

## Building

Requires JDK 17+ and the Android SDK (`compileSdk 36`).

```bash
./gradlew :app:assembleOssDebug
```

The APK is written to `app/build/outputs/apk/oss/debug/`.

## Support and Development

This is a personal browser published as open source. Most of the implementation is written with coding agents, while the author handles design/UI decisions and real-device testing.

- Bug reports are welcome. Replies and fixes happen when time and interest allow.
- Please open an Issue to discuss before sending a Pull Request with large changes.
- Because the browser is shaped around the author's preferences, feature requests or PRs that don't fit its direction may be declined.
- For anything else, contact haya.buffer@gmail.com.

## License

[MIT License](LICENSE) (see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for bundled third-party components).
