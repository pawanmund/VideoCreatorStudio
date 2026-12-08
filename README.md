# Video Creator Studio — Android video editor

An Android video-editing starter built with Kotlin and Jetpack Media3.

## Implemented
- Pick a video from the device using Android's document picker.
- Preview the selected video.
- Trim a clip by entering start and end times in seconds.
- Export at the original resolution, 720p HD, 1080p Full HD, or 2160p (4K) output height.
- Share the exported MP4 with other Android apps.

## Important limitations
- 4K output is a resolution upscale, not AI upscaling; it cannot recreate detail absent from the source. Actual export success and speed depend on the phone's codecs, GPU, memory, storage, and source format.
- This version does not yet include a multi-track timeline, split-and-join editing, transitions, filters, AI enhancement, denoise, subtitles, or background music mixing.
- Use only videos and audio you own or have permission to edit and share. The app does not bypass copyright checks.

## Build APK
A GitHub Actions workflow is available at `.github/workflows/build-apk.yml`. Pushes to `main` and manual workflow runs build a debug APK. Open the repository's **Actions** tab, select **Build Android APK**, then download the `Video-Creator-Studio-debug` artifact and extract the APK from the ZIP.

## App details
- Package: `com.techmind.videocreatorstudio`
- Minimum Android: 8.0 (API 26)
- Version: 0.3.0
