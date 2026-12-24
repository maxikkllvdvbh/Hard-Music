# SONORA — импорт публичных плейлистов YouTube

Дата: 2026-12-24

## Intent
Пользователь хочет переносить плейлисты из внешних музыкальных сервисов в библиотеку SONORA по обычной ссылке, чтобы не создавать коллекции вручную.

## Goals
- Сохранить существующий импорт Audius.
- Добавить импорт публичных и доступных по ссылке YouTube-плейлистов через YouTube Data API v3.
- Пагинировать результаты и ограничить один импорт 500 позициями, чтобы не зависать и не расходовать квоту без контроля.
- Сохранять YouTube видео как метаданные треков в локальный плейлист SONORA; воспроизведение открывает официальный YouTube клиент/браузер, как и для результатов поиска.
- Показывать понятные ошибки отсутствующего ключа, неправильной ссылки, приватного/удалённого плейлиста и API quota/network ошибок.

## Non-goals
- Не извлекать аудиопоток из YouTube и не скачивать YouTube контент.
- Не импортировать приватные YouTube плейлисты без OAuth.
- Не менять SoundCloud, VK, Яндекс Музыку, Spotify или Apple Music в этом этапе.
- Не менять локальные ключи хранения, формат уже сохранённых плейлистов или Android applicationId.
- Не добавлять Jamendo.

## Approaches
1. Только YouTube импорт через официальный Data API и существующий Audius импорт — выбран: безопасный и реализуемый путь, API key уже предусмотрен в настройках SONORA.
2. Универсальный импорт через неофициальные парсеры всех платформ — отклонён: нестабильно, часто нарушает правила сервисов и ломается без предупреждения.
3. Сразу подключить OAuth для Spotify/SoundCloud/Apple Music/VK/Yandex — отложено: разные схемы авторизации и доступы; это отдельные интеграционные проекты.

## Design
- Вынести распознавание ссылки в чистый JS-модуль `playlist-import.js`, тестируемый Node test runner.
- UI распознаёт Audius и YouTube ссылки и вызывает соответствующий Android bridge method.
- Android bridge получает URL, пользовательский YouTube API key и request ID; валидирует HTTPS/host/list ID.
- Получает название плейлиста через `playlists.list`, затем элементы через `playlistItems.list`, используя `nextPageToken`, максимум 10 страниц по 50 элементов.
- Нормализует каждый доступный video item в текущую Track-модель с `source: youtube`, `trackId: yt_<videoId>`, названием, каналом, обложкой и shareUrl.
- Общий callback `onPlaylistImported` сохраняет результат в локальную библиотеку.
- Сохраняет текущую Android package identity и увеличивает версию приложения до 3.6.

## Constraints
- YouTube public/unlisted playlist items are readable by API key; private playlists require OAuth.
- API key is read from existing local device settings; never hardcode it, commit it, or log it.
- Track metadata does not imply audio stream access. YouTube tracks continue to open official app/browser.
- All network requests use bounded connect/read timeouts and report provider error messages without exposing the API key.

## Acceptance
- Unit tests cover URL classification, host allowlisting, malformed URLs, and missing playlist IDs.
- GitHub Actions runs all Node tests, JS syntax checks and Android debug build.
- APK artifact exists and can be downloaded.
- Physical phone behavior is not claimed unless tested on device.
