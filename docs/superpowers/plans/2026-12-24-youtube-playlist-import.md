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
- [x] Write tests first for YouTube playlist URL, youtu.be URL with list parameter, Audius URL, invalid URL, deceptive host and YouTube video URL without list ID.
- [x] Run test and observe expected failures because module does not exist.
- [x] Implement `SONORAPlaylistImport.parse(url)` returning `{provider, playlistId}` or null.
- [x] Load module before `app.js`.
- [x] Run full Node test suite and JS syntax checks.

## Task 2 — UI dispatch and shared callback
Files:
- Modify `app/src/main/assets/www/app.js`

Steps:
- [x] Route YouTube URLs to `AndroidMusic.importYouTubePlaylist(url, youtubeApiKey, requestId)`.
- [x] Route Audius URLs to existing `AndroidMusic.importAudiusPlaylist(url, requestId)`.
- [x] Reject unsupported URLs and missing YouTube API key before bridge calls.
- [x] Use shared `window.onPlaylistImported` callback while retaining an Audius callback alias for compatibility.
- [x] Update import button copy to mention YouTube and Audius.
- [x] Add a JS test for parser/dispatch contract if separable without DOM; otherwise parser tests are the pure seam.

## Task 3 — Android YouTube API integration
Files:
- Modify `app/src/main/java/ru/hardloschka/hardmusic/MainActivity.java`

Steps:
- [x] Add a private bounded HTTP JSON helper in MusicApiBridge.
- [x] Add `importYouTubePlaylist(String shareUrl, String apiKey, int requestId)`.
- [x] Validate HTTPS, allowlisted YouTube hosts and `list` query parameter.
- [x] Fetch playlist title via `playlists.list`; tolerate title lookup failure and use a fallback name.
- [x] Fetch `playlistItems.list` pages (50 each), max 10 pages, map available video items to current Track fields.
- [x] Send result/error via `window.onPlaylistImported`.
- [x] Keep API key out of logs and response payloads.

## Task 4 — Version, CI and APK
Files:
- Modify `app/build.gradle`
- Modify `app/src/main/assets/www/index.html`
- Modify `app/src/main/java/ru/hardloschka/hardmusic/MainActivity.java` (fallback version/user agent if present)

Steps:
- [x] Bump versionName 3.6 and versionCode 26.
- [x] Update visible version tag and Android user agent to SONORA/3.6.
- [x] Run `node --check app/src/main/assets/www/playlist-import.js && node --check app/src/main/assets/www/app.js && node --test tests/*.test.cjs`.
- [x] Verify Jamendo references remain absent from active app files.
- [x] Trigger GitHub Actions; confirm tests and APK build success.
- [x] Download artifact and verify APK exists.

## Review focus
- Host allowlisting must not accept `youtube.com.attacker.example`.
- No API key in logs, URL error text, or committed source.
- Pagination must stop after 10 pages even if API continues returning nextPageToken.
- Missing/deleted/private videos are skipped; a playlist with no usable videos returns a clear error.
- Imported YouTube items must never be treated as downloadable audio.
- Existing Audius imports and local playlists remain compatible.


## Verification record
- RED observed: run 51546179472 failed as expected because `playlist-import.js` did not exist; existing 7 tests passed and the new parser test file failed on the missing module.
- GREEN observed: final run 51546443155 completed successfully on head `adbab4f45790a7322f52c4e35a8cd83fe53b7882`.
- JavaScript syntax checks: providers.js, playlist-import.js and app.js passed.
- Node tests: 14 passed, 0 failed.
- Android debug APK build: success.
- Artifact ID: 17752085913; ZIP size 2,368,549 bytes; extracted APK size 2,430,057 bytes.
- APK path verified in runtime: `/mnt/data/sonora36-final/SONORA-3.6.apk`.
- Review: self-review by author; no subagent review tool is available. No critical or important issue found in the reviewed implementation. Live import against a user-supplied YouTube API key and a physical Android device remains untested.

- Final review: self-review (no subagent tool); reviewed URL parser, UI dispatch, Android bridge, pagination cap, track mapping, callback and playback routing. No Critical or Important findings. Deferred validation: live YouTube API import with a real device key and physical-device playback are not testable from this session.
