# Angel Launcher

A minimalist, low-memory Android launcher written in plain Java with no third-party dependencies. APK is about 49 KB.

## Features

- Home: clock/date → favorites (long-press to add/remove) → dynamic suggestions (favorites + suggestions ≤ 8) → folders → search/settings
- Alphabet index: tap/slide a letter to show only that group (Chinese apps indexed by pinyin initial); sliding bends the index into a thumb arc with a large letter bubble; star returns home, dot is the `#` group
- Search by app name, package name, full pinyin, or pinyin initials, plus a web search row
- Weather (Open-Meteo, no API key), app widgets (standard AppWidgetHost), notification preview, calendar preview, media row
- Hide apps, folders with popup, usage-based suggestions and sorting
- Elder mode: large text, high contrast, tall rows to prevent mis-taps, optional favorites-only home
- Conky-style transparent resource panel: CPU frequency, memory, storage, battery, network rate
- Auto-update: dual-source (local N1 box first, GitHub Releases fallback), SHA-256 + signature verified

## Build

Requires JDK 17 and Android SDK (build-tools 34, platform android-29):

```sh
export ANDROID_SDK=/path/to/android-sdk
./build.sh
```

## License

MIT

## 作者

设计者 Thomas，开发 Muse · angelife.t@gmail.com
