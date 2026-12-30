# Third-Party Licenses & Notices

Koy Video Downloader incorporates the following major open-source libraries:

- **yt-dlp** (`yt-dlp`): The Unlicense. https://github.com/yt-dlp/yt-dlp
- **yt-dlp-ejs** (`yt-dlp-ejs`): The Unlicense / ISC components as published on PyPI. https://pypi.org/project/yt-dlp-ejs/
- **certifi** (`certifi`): Mozilla Public License 2.0 (MPL-2.0). https://github.com/certifi/python-certifi
- **Chaquopy** (`com.chaquo.python`): MIT License. https://chaquo.com/chaquopy/
- **FFmpegKit Maintained (`dev.ffmpegkit-maintained:ffmpeg-kit-full`)**: GNU Lesser General Public License v3.0 (LGPL-3.0, non-GPL build). https://github.com/ffmpegkit-maintained/ffmpeg
  - FFmpeg libraries are dynamically linked via Android native `.so` files (`arm64-v8a` and `x86_64`) without GPL-only encoders such as `libx264`.
- **AndroidX / Jetpack Compose / Room / DataStore**: Apache License 2.0.
- **Coil**: Apache License 2.0.
- **Kotlinx Coroutines & Serialization**: Apache License 2.0.

When distributing release builds publicly, ensure compliance with LGPL v3.0 requirements (notice, license text, and ability for users to relink/replace the LGPL dynamic libraries where applicable).
