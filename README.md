# Hard Music

A dark, mobile-first Android music-player prototype.

## Android APK
Every push to `main` starts a GitHub Actions build. When it finishes, open the repository's **Actions** tab, choose **Build Hard Music APK**, and download the `Hard-Music-debug` artifact. The APK is inside the downloaded ZIP.

## Current features
- Android app shell with a bundled player interface
- Search through the iTunes Search API
- Short preview playback where Apple provides a preview
- Favorites saved on the device
- Play, pause, next, previous and seek controls

## Important limitations
This is not yet a full Yandex Music replacement. The current public catalog only supplies short previews, not full tracks. Full-length playback requires a licensed music provider and its API/authentication. The app needs internet for search and previews; the interface itself is bundled in the APK.

## Build locally
Use JDK 17, Android SDK 35, Gradle 8.9 and Android Gradle Plugin 8.7.3:
`gradle assembleDebug`
