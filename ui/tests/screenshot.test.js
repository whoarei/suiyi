import test from 'node:test';
import assert from 'node:assert/strict';
import { translateScreenshot } from '../screenshot.js';

test('long screenshots preserve line breaks and complete Unicode characters', async () => {
  const text = 'A'.repeat(1999) + '🙂' + 'B'.repeat(2000) + '\n\n  final line';
  const chunks = [];
  const progress = [];
  const result = await translateScreenshot(text, async (chunk, current, total) => {
    progress.push([current, total]);
    assert.ok(chunk.isWellFormed() && chunk.length <= 2000);
    chunks.push(chunk);
    return chunk;
  }, () => true);
  assert.ok(chunks.length > 1);
  assert.deepEqual(progress, chunks.map((_, i) => [i + 1, chunks.length]));
  assert.equal(result, text);
});

test('switching to another capture stops pending translation chunks', async () => {
  let calls = 0;
  const result = await translateScreenshot('line\n'.repeat(1000), async () => ++calls, () => false);
  assert.equal(calls, 1);
  assert.equal(result, '');
});
