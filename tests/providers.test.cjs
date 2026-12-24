const test = require('node:test');
const assert = require('node:assert/strict');
const { search } = require('../app/src/main/assets/www/providers.js');

const track = (id, source = 'audius', extra = {}) => ({
  trackId: id, trackName: `Track ${id}`, artistName: 'Artist',
  source, previewUrl: `https://audio.example/${id}`, ...extra,
});

test('Audius search preserves an empty term and popular feed mode', async () => {
  const calls = [];
  const result = await search({
    term: '', mode: 'popular', bridge: async (...args) => {
      calls.push(args); return { results: [track('a1')] };
    },
  });
  assert.deepEqual(calls, [['audius', '', 'popular', '']]);
  assert.equal(result.results.length, 1);
  assert.equal(result.providers.find(p => p.id === 'audius').status, 'ok');
});

test('credentialed providers stay disabled when their keys are absent', async () => {
  const calls = [];
  const result = await search({
    term: 'test', mode: 'search', bridge: async (...args) => {
      calls.push(args); return { results: [] };
    },
  });
  assert.deepEqual(calls.map(x => x[0]), ['audius']);
  assert.equal(result.providers.find(p => p.id === 'soundcloud').status, 'disabled');
  assert.equal(result.providers.find(p => p.id === 'youtube').status, 'disabled');
});

test('one provider failure does not discard successful results from another', async () => {
  const result = await search({
    term: 'test', mode: 'search', soundcloudClientId: 'sc-key',
    bridge: async id => {
      if (id === 'soundcloud') throw new Error('SoundCloud unavailable');
      return { results: [track('a1')] };
    },
  });
  assert.deepEqual(result.results.map(t => t.trackId), ['a1']);
  assert.equal(result.providers.find(p => p.id === 'soundcloud').status, 'error');
  assert.equal(result.providers.find(p => p.id === 'audius').status, 'ok');
  assert.equal(result.error, undefined);
});

test('all enabled provider failures produce an aggregate error', async () => {
  const result = await search({
    term: 'test', mode: 'search', soundcloudClientId: 'sc-key', youtubeApiKey: 'yt-key',
    bridge: async id => { throw new Error(`${id} failed`); },
  });
  assert.equal(result.results.length, 0);
  assert.match(result.error, /audius failed/);
  assert.match(result.error, /soundcloud failed/);
  assert.match(result.error, /youtube failed/);
});

test('duplicate track identities from different providers are merged once', async () => {
  const result = await search({
    term: 'test', mode: 'search', soundcloudClientId: 'sc-key',
    bridge: async id => ({ results: [track('same-id', id)] }),
  });
  assert.equal(result.results.length, 1);
});

test('a provider timeout is isolated from other providers', async () => {
  const result = await search({
    term: 'test', mode: 'search', timeoutMs: 10, soundcloudClientId: 'sc-key',
    bridge: async id => id === 'soundcloud'
      ? new Promise(() => {}) : { results: [track('a1')] },
  });
  assert.equal(result.results.length, 1);
  assert.equal(result.providers.find(p => p.id === 'soundcloud').status, 'error');
  assert.match(result.providers.find(p => p.id === 'soundcloud').error, /timeout/i);
});
