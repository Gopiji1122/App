import test from 'node:test';
import assert from 'node:assert/strict';
import { decryptBytesAes256, encryptBytesAes256, hashPassphrase } from './crypto';

test('AES-256-GCM vault encryption roundtrips PDF bytes and rejects wrong passphrases', async () => {
  const sample = new TextEncoder().encode('%PDF-1.7 confidential vault payload');
  const encrypted = await encryptBytesAes256(sample, 'VaultPass#2026');

  assert.notDeepEqual(encrypted.ciphertext, sample);
  assert.ok(encrypted.saltBase64.length > 10);
  assert.ok(encrypted.ivBase64.length > 10);

  const decrypted = await decryptBytesAes256(
    encrypted.ciphertext,
    'VaultPass#2026',
    encrypted.saltBase64,
    encrypted.ivBase64
  );
  assert.deepEqual(decrypted, sample);

  await assert.rejects(
    () =>
      decryptBytesAes256(
        encrypted.ciphertext,
        'WrongPassphrase',
        encrypted.saltBase64,
        encrypted.ivBase64
      ),
    'Wrong passphrase must fail AES-GCM authentication'
  );
});

test('hashPassphrase produces deterministic SHA-256 digest', async () => {
  const a = await hashPassphrase('123456');
  const b = await hashPassphrase('123456');
  const c = await hashPassphrase('654321');
  assert.equal(a, b);
  assert.notEqual(a, c);
});
