(function (root) {
  'use strict';

  const YOUTUBE_HOSTS = new Set([
    'youtube.com', 'www.youtube.com', 'm.youtube.com',
    'music.youtube.com', 'youtu.be',
  ]);
  const AUDIUS_HOSTS = new Set(['audius.co', 'www.audius.co', 'm.audius.co']);

  function parse(value) {
    if (typeof value !== 'string' || !value.trim()) return null;
    let url;
    try {
      url = new URL(value.trim());
    } catch (_) {
      return null;
    }
    if (url.protocol !== 'https:' || url.username || url.password) return null;
    if (url.port && url.port !== '443') return null;

    const host = url.hostname.toLowerCase();
    if (YOUTUBE_HOSTS.has(host)) {
      const playlistId = url.searchParams.get('list') || '';
      if (!/^[A-Za-z0-9_-]{10,128}$/.test(playlistId)) return null;
      return { provider: 'youtube', playlistId };
    }

    if (AUDIUS_HOSTS.has(host) && /\/(?:playlist|playlists)\//i.test(url.pathname)) {
      return { provider: 'audius', playlistId: null };
    }
    return null;
  }

  const api = { parse };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.SONORAPlaylistImport = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
