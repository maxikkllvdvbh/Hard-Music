(function (root) {
  'use strict';

  const PROVIDERS = [
    { id: 'audius', credential: null },
    { id: 'soundcloud', credential: 'soundcloudClientId' },
    { id: 'youtube', credential: 'youtubeApiKey' },
  ];

  function identity(track) {
    return String(track.localId || track.trackId || track.previewUrl ||
      `${track.trackName || ''}_${track.artistName || ''}`);
  }

  function withTimeout(promise, timeoutMs, providerId) {
    let timer;
    return Promise.race([
      Promise.resolve(promise),
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error(`${providerId} timeout`)), timeoutMs);
      }),
    ]).finally(() => clearTimeout(timer));
  }

  async function search(options) {
    const {
      term = '', mode = 'search', bridge,
      soundcloudClientId = '', youtubeApiKey = '', timeoutMs = 30000,
    } = options || {};
    const credentials = { soundcloudClientId, youtubeApiKey };
    const providers = [];
    const enabled = [];

    for (const provider of PROVIDERS) {
      const credential = provider.credential ? credentials[provider.credential] : '';
      if (provider.credential && !String(credential || '').trim()) {
        providers.push({ id: provider.id, status: 'disabled', count: 0 });
      } else {
        enabled.push({ ...provider, value: credential || '' });
      }
    }

    const settled = await Promise.all(enabled.map(async provider => {
      try {
        if (typeof bridge !== 'function') throw new Error('Android bridge unavailable');
        const payload = await withTimeout(
          bridge(provider.id, term, mode, provider.value), timeoutMs, provider.id
        );
        if (!payload || payload.error) throw new Error(payload && payload.error || 'Invalid provider response');
        const items = Array.isArray(payload.results) ? payload.results : [];
        return { id: provider.id, status: items.length ? 'ok' : 'empty', count: items.length, results: items };
      } catch (error) {
        return {
          id: provider.id, status: 'error', count: 0,
          error: String(error && error.message || error || 'Unknown provider error'),
          results: [],
        };
      }
    }));

    providers.push(...settled.map(({ results, ...status }) => status));
    const seen = new Set();
    const results = [];
    for (const provider of settled) {
      for (const track of provider.results) {
        if (!track || typeof track !== 'object') continue;
        const id = identity(track);
        if (seen.has(id)) continue;
        seen.add(id);
        results.push(track);
      }
    }

    const errors = settled.filter(provider => provider.status === 'error');
    const allFailed = settled.length > 0 && errors.length === settled.length;
    return {
      results, providers,
      ...(allFailed ? { error: errors.map(provider => `${provider.id}: ${provider.error}`).join('; ') } : {}),
    };
  }

  const api = { search };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.SONORAProviders = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
