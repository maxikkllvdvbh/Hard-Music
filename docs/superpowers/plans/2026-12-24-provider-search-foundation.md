# SONORA Provider Search Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make SONORA's existing Audius, SoundCloud and YouTube search sources independent, testable providers whose partial failures never erase valid results.

**Architecture:** Extract provider orchestration and result merging into a small browser/Node-compatible module. Keep Android bridge calls in existing Java methods; the new module only coordinates adapters, normalizes statuses and merges results. Preserve current WebView architecture and current track model.

**Tech Stack:** Vanilla JavaScript, Node.js built-in test runner, Android WebView, existing Java bridge.

**Spec:** `docs/superpowers/specs/2026-12-24-sonora-dotify-parity-design.md`

## Global Constraints
- Keep applicationId `ru.hardloschka.hardmusic`.
- Do not reintroduce Jamendo.
- Audius remains enabled without credentials.
- SoundCloud and YouTube remain opt-in via user-provided keys.
- Never store credentials in source code or logs.
- Do not claim YouTube audio streaming; current behavior opens official YouTube app/browser.
- Do not change the existing Track field names or localStorage keys in this phase.

## Review Focus
- Empty query for popular/new feeds must still be sent with its mode.
- Missing Android bridge methods must become provider-local failures, not uncaught exceptions.
- One provider timing out must not discard successful results from other providers.
- Duplicate tracks across provider responses must not create duplicate rows.
- A late response from an earlier query must not replace the current query's results.

---

### Task 1: Pure provider orchestration module

**Files:**
- Create: `app/src/main/assets/www/providers.js`
- Create: `tests/providers.test.cjs`

**Interfaces:**
- Produces global `SONORAProviders.search({term, mode, bridge, soundcloudClientId, youtubeApiKey})`.
- Resolves to `{results: Track[], providers: [{id, status, count, error?}], error?}`.
- Provider status is one of `ok`, `empty`, `error`, `disabled`.
- In Node, exports the same API through `module.exports`.

- [ ] **Step 1: Write failing tests** for all-provider failure, partial provider failure, disabled credentialed providers, duplicate IDs and empty-query feed modes.
- [ ] **Step 2: Run** `node --test tests/providers.test.cjs`; expected: failures because module does not exist.
- [ ] **Step 3: Implement** `providers.js` with independent Audius/SoundCloud/YouTube adapters, per-provider timeout, status capture and stable deduplication using existing track identity fields.
- [ ] **Step 4: Run** `node --test tests/providers.test.cjs`; expected: all tests pass.
- [ ] **Step 5: Commit** `test: add isolated SONORA provider search core`.

### Task 2: Integrate provider core into the WebView

**Files:**
- Modify: `app/src/main/assets/www/index.html`
- Modify: `app/src/main/assets/www/app.js`
- Test: `tests/providers.test.cjs`

**Interfaces:**
- Consumes: `SONORAProviders.search(...)` from Task 1.
- Keeps `loadSearch(term, title, kicker, mode)` and its request ID guard unchanged in behavior.
- Keeps Java bridge method names `searchAudius`, `searchSoundCloud`, `searchYouTube`.

- [ ] **Step 1: Add a regression test** proving a successful provider's results survive another provider's error.
- [ ] **Step 2: Run** `node --test tests/providers.test.cjs`; expected: PASS before integration.
- [ ] **Step 3: Load** `providers.js` before `app.js` in `index.html`; replace inline provider orchestration in `app.js` with the module call.
- [ ] **Step 4: Display** partial provider health in the search status without exposing credentials or raw server responses.
- [ ] **Step 5: Run** `node --test tests/providers.test.cjs` and JavaScript syntax checks; expected: PASS.
- [ ] **Step 6: Commit** `refactor: route SONORA search through provider adapters`.

### Task 3: CI regression gate and Android build

**Files:**
- Modify: `.github/workflows/build-apk.yml`
- Test: `tests/providers.test.cjs`

- [ ] **Step 1: Add** Node setup and `node --test tests/providers.test.cjs` before the Android build.
- [ ] **Step 2: Allow** push builds on `main` and `sonora-dotify-parity`, retaining manual dispatch.
- [ ] **Step 3: Verify** workflow YAML and run the test suite locally.
- [ ] **Step 4: Trigger** GitHub Actions on the feature branch and confirm both tests and APK build succeed.
- [ ] **Step 5: Commit** `ci: test provider search before building APK`.

---

## Closing verification
- Run `node --test tests/providers.test.cjs`.
- Run JavaScript syntax checks for `providers.js` and `app.js`.
- Verify Jamendo references remain absent from app assets.
- Verify the existing package ID and app version remain valid.
- Verify GitHub Actions completes successfully and download the produced APK artifact.
- Physical-device playback testing remains unclaimed until performed on the user's phone.
