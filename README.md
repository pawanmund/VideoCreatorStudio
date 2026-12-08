# Video Creator Studio — Android starter

This is an early Android starter project, not a finished video editor.

## Currently implemented
- Import a video using Android's system file picker.
- Share the selected video using Android's share sheet.

## Not implemented yet
- Actual timeline editor, trimming and splitting.
- Real 4K upscaling/transcoding.
- AI enhancement, denoise, sharpen and face enhancement.
- Hindi speech-to-text subtitles and audio cleanup.

The 4K selection shown in the app is a target label only. It does not perform 4K processing yet. Copyright detection cannot be bypassed reliably; use only footage you own or are authorized to edit and share.

## Build in the cloud
A GitHub Actions workflow is included at `.github/workflows/build-apk.yml`. It builds a debug APK and stores it as a downloadable workflow artifact.

The project must first be uploaded to a GitHub repository. On GitHub, open the repository's Actions tab, select **Build Android APK**, and run the workflow. After it finishes, download the `Video-Creator-Studio-debug` artifact.

Package: `com.techmind.videocreatorstudio`
Minimum Android: 8.0 (API 26)
