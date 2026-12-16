# CodeVideo (Android)

CodeVideo is a native **Android (Kotlin + Jetpack Compose)** rewrite of `Launsha/code-video`. Write deterministic JavaScript Canvas 2D compositions, preview live animations, lint your code, audition 532 synthetic sound effects, and render MP4 videos directly on your device.

## Download APK via GitHub Actions

1. Push repository ini ke GitHub (branch `main` atau `master`), atau jalankan workflow secara manual dari tab **Actions → Build Android APK → Run workflow**.
2. Buka workflow run yang sudah selesai (berstatus hijau).
3. Di bagian **Artifacts**, unduh **CodeVideo-debug-apk** atau **CodeVideo-release-apk**.
4. Ekstrak file `.zip` lalu install file `.apk` di perangkat Android Anda.

## Features

- **Editor**: 9 built-in 2D/3D composition templates (including **Kapsyen**), code editor with Reset/Export/Import, **Cek kode** static linter, and dynamic **Props** panel (`text`, `color`, `range`, `number`, `checkbox`, `image`).
- **Render**: Real-time JavaScript Canvas 2D preview via embedded WebView, on-device H.264 MP4 rendering via `MediaCodec` + `MediaMuxer`, render history, live system info (RAM, app memory, disk, uptime), audio track import, `.srt` captions import, full render settings (`480p`–`2160p`, `1:1`/`16:9`/`9:16`/`4:5`, quality presets, FPS, duration, `/* config {...} */` support), and a searchable catalog of **532 synthetic sound effects** with `AudioTrack` preview playback.
- **Galeri**: Video thumbnails, inline playback (`VideoView`), save to `Movies/CodeVideo`, share, and delete.
- **Simpan**: Save, load, and delete compositions locally on device.
- **Docs**: Built-in composition reference (`docs.md`) with copy and share actions.
- **Setelan**: Groq API key management, storage usage overview and cleanup actions, uploaded media image library, and transcription model info.

## Known Limitations

- Audio track and timeline sound-effect muxing into the rendered MP4 video is not yet wired into the `MediaMuxer` pipeline (video track only; audio import/loop/volume and SFX preview work).
- Groq Whisper transcription UI/API proxy is omitted pending direct client integration; the API key setting and model info are preserved.
