# Xzb - fazk

> app name = " Xzb - fazk "
> Fazk XD0 — @copyrigth by bro seyha

Android media inspector and exporter built from `Xzb.md`.

## Features

- **>>> choose file<<<<** — system document picker for videos and photos.
- **>>> info [ video/photo ]** — quality (resolution), frame rate (video only), path, date, codec (H.264/AVC, H.265/HEVC, VP9, AV1, image codec).
- **[] option**
  - Quality: `144, 240, 360, 480, 720, 1080, 2k, 4k, 8k`
  - Frame rate (video only): `30, 40, 50, 60, 70, 80, 90, 120, 144, 165, 185, 240`
  - Codec: `H.264/AVC` or `H.265/HEVC`
  - Image format: `JPG`, `PNG`, `WEBP`
- **>>>>>> export <<<<<** — real on-device export:
  - Video: `MediaExtractor` + `MediaCodec` (decode to surface, frame-rate thinning, H.264/H.265 encode) + `MediaMuxer` with AAC audio copy into MP4 in Downloads.
  - Photo: `BitmapFactory` decode, EXIF rotation, resize and compress to Downloads.
- **>>>>>> download <<<<** — share / save the exported file via the Android share sheet.

## Config file

`#cofing file` — `config name file= @zanixd0xzbfazk ( example: @zanixd0xzbfazk.mp4 )`

The app reads `@zanixd0xzbfazk` from its external files directory, then from public `Downloads`. The `save config` button writes the current output name, quality, frame rate, codec and image format there. Supported `key= value` lines: `config name file`, `quality`, `frame rate`, `codec`, `image format`.

## Build

### Termux (no Gradle)

```bash
bash build-termux.sh
```

Requires `openjdk`, `aapt2`, `d8`, `apksigner`, `zipalign`, `zip`, `curl`. Downloads `android.jar` (android-34) into `tools/` if not present. Output: `Xzb-fazk.apk`.

### GitHub Actions

Push to `main` (or trigger `workflow_dispatch`) to build and attach `Xzb-fazk-APK` artifact. Pushing a `v*` tag publishes a GitHub Release with the APK.

### Gradle

```bash
gradle assembleDebug
```
