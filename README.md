# SONORA 3.7

Android music-player prototype with a dark-glass mobile interface.

## Build
Every push to `sonora-visual-refresh` triggers the Android APK workflow. Open the repository's Actions tab, select the latest successful run, and download the `Hard-Music-debug` artifact. The APK is inside the ZIP archive.

## Included in this branch
- Refined responsive dark-glass interface and compact mobile navigation
- Search through the configured music providers
- Favorites, playlists, imported local audio and offline files where the provider allows it
- Queue, shuffle, repeat, lyrics panel and media notification bridge
- Android debug APK build workflow

## Honest catalog limitation
Search providers have different playback rights and capabilities. The current Audius/SoundCloud/YouTube integrations do not guarantee that every search result can play as a full-length in-app track. YouTube results open in YouTube, SoundCloud requires stream resolution, and Audius availability depends on the track/provider. No UI change can turn a preview into a licensed full track. A dependable full-length catalog requires a provider that grants playback rights and a working API configuration.

## Build requirements
JDK 17, Android SDK 35, Gradle 8.9.
