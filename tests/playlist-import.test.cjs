const test = require('node:test');
const assert = require('node:assert/strict');
const { parse } = require('../app/src/main/assets/www/playlist-import.js');

test('parses a standard YouTube playlist URL', () => {
  assert.deepEqual(parse('https://www.youtube.com/playlist?list=PLabc123_XYZ'), {
    provider: 'youtube', playlistId: 'PLabc123_XYZ',
  });
});

test('parses a YouTube short URL carrying a playlist id', () => {
  assert.deepEqual(parse('https://youtu.be/abcdEFGhijk?list=RDabcdEFGhijk'), {
    provider: 'youtube', playlistId: 'RDabcdEFGhijk',
  });
});

test('recognizes Audius playlist links for the existing importer', () => {
  assert.deepEqual(parse('https://audius.co/user/playlist/my-mix-123'), {
    provider: 'audius', playlistId: null,
  });
});

test('rejects deceptive hosts that merely end in youtube.com', () => {
  assert.equal(parse('https://youtube.com.attacker.example/playlist?list=PLabc123_XYZ'), null);
});

test('rejects YouTube video links that do not contain a playlist id', () => {
  assert.equal(parse('https://www.youtube.com/watch?v=abcdEFGhijk'), null);
});

test('rejects non-HTTPS and malformed URLs', () => {
  assert.equal(parse('http://www.youtube.com/playlist?list=PLabc123_XYZ'), null);
  assert.equal(parse('not a url'), null);
});

test('rejects unsupported domains', () => {
  assert.equal(parse('https://example.com/playlist?list=PLabc123_XYZ'), null);
});
