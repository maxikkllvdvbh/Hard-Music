const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

test('removed Jamendo provider has no Android or WebView integration left', () => {
  const files = [
    'app/src/main/java/ru/hardloschka/hardmusic/MainActivity.java',
    'app/src/main/assets/www/app.js',
    'app/src/main/assets/www/index.html',
  ];
  for (const file of files) {
    const source = fs.readFileSync(path.join(process.cwd(), file), 'utf8');
    assert.doesNotMatch(source, /jamendo/i, `Unexpected Jamendo reference in ${file}`);
  }
});
