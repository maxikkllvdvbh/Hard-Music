# YouTube playlist import — implementation plan

> Execute with Superpowers TDD. Keep all commits on `sonora-dotify-parity`; never merge to main.

**Goal:** Import public/unlisted YouTube playlists into SONORA alongside the existing Audius importer.

**Architecture:** Pure JS URL parser + WebView callback routing + Android bridge using YouTube Data API v3. Reuse existing local playlist model and YouTube external playback behavior.

**Spec:** `docs/superpowers/specs/2026-12-24-youtube-playlist-import-design.md`

## Task 1 — URL parser and tests
Files:
- Create `app/src/main/assets/www/playlist-import.js`
- Create `tests/playlist-import.test.cjs`
- Modify `app/src/main/assets/www/index.html`

Steps:
- [ ] Write tests first for YouTube playlist URL, youtu.be URL with list parameter, Audius URL, invalid URL, deceptive host and YouTube video URL without list ID.
- [ ] Run test and observe expected failures because module does not exist.
- [ ] Implement `SONORAPlaylistImport.parse(url)` returning `{provider, playlistId}` or null.
- [ ] Load module before `app.js`.
- [ ] Run full Node test suite and JS syntax checks.

## Task 2 — UI dispatch and shared callback
Files:
- Modify `app/src/main/assets/www/app.js`

Steps:
- [ ] Route YouTube URLs to `AndroidMusic.importYouTubePlaylist(url, youtubeApiKey, requestId)`.
- [ ] Route Audius URLs to existing `AndroidMusic.importAudiusPlaylist(url, requestId)`.
- [ ] Reject unsupported URLs and missing YouTube API key before bridge calls.
- [ ] Use shared `window.onPlaylistImported` callback while retaining an Audius callback alias for compatibility.
- [ ] Update import button copy to mention YouTube and Audius.
- [ ] Add a JS test for parser/dispatch contract if separable without DOM; otherwise parser tests are the pure seam.

## Task 3 — Android YouTube API integration
Files:
- Modify `app/src/main/java/ru/hardloschka/hardmusic/MainActivity.java`

Steps:
- [ ] Add a private bounded HTTP JSON helper in MusicApiBridge.
- [ ] Add `importYouTubePlaylist(String shareUrl, String apiKey, int requestId)`.
- [ ] Validate HTTPS, allowlisted YouTube hosts and `list` query parameter.
- [ ] Fetch playlist title via `playlists.list`; tolerate title lookup failure and use a fallback name.
- [ ] Fetch `playlistItems.list` pages (50 each), max 10 pages, map available video items to current Track fields.
- [ ] Send result/error via `window.onPlaylistImported`.
- [ ] Keep API key out of logs and response payloads.

## Task 4 — Version, CI and APK
Files:
- Modify `app/build.gradle`
- Modify `app/src/main/assets/www/index.html`
- Modify `app/src/main/java/ru/hardloschka/hardmusic/MainActivity.java` (fallback version/user agent if present)

Steps:
- [ ] Bump versionName 3.6 and versionCode 26.
- [ ] Update visible version tag and Android user agent to SONORA/3.6.
- [ ] Run `node --check app/src/main/assets/www/playlist-import.js && node --check app/src/main/assets/www/app.js && node --test tests/*.test.cjs`.
- [ ] Verify Jamendo references remain absent from active app files.
- [ ] Trigger GitHub Actions; confirm tests and APK build success.
- [ ] Download artifact and verify APK exists.

## Review focus
- Host allowlisting must not accept `youtube.com.attacker.example`.
- No API key in logs, URL error text, or committed source.
- Pagination must stop after 10 pages even if API continues returning nextPageToken.
- Missing/deleted/private videos are skipped; a playlist with no usable videos returns a clear error.
- Imported YouTube items must never be treated as downloadable audio.
- Existing Audius imports and local playlists remain compatible.
