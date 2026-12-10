# ClipAd

Android app for converting one source video into vertical 9:16 clips with a reusable chroma-key advertising overlay.

## Target output
- 720 × 1280, 30 FPS, MP4 (H.264)
- Center crop with adjustable horizontal/vertical offset
- Full source-minute segments only; trailing segment shorter than 60 seconds is discarded
- Freeze the source frame at 00:30 while the ad MP4 plays with its own audio
- Resume source video and audio after the ad
- Configure ad position, scale and chroma key once, then reuse the configuration for all clips
- Save exported clips to a dedicated ClipAd folder

## Build
GitHub Actions builds a debug APK on every push to `main` and on manual dispatch.
