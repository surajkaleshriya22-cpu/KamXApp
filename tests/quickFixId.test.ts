import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeQuickFixId, toKamXAppDisplayId } from '../src/utils/quickFixId.ts';

test('normalizes KamXApp partner IDs and keeps their identity', () => {
  assert.equal(normalizeQuickFixId('  kxp-12345678  ', 'PARTNER'), 'KXP-12345678');
});

test('accepts legacy partner IDs only for backward-compatible lookup', () => {
  assert.equal(normalizeQuickFixId('qfp-12345678', 'PARTNER'), 'QFP-12345678');
});

test('rejects malformed, wrong-role, and non-string partner IDs', () => {
  for (const value of [null, undefined, 123, '', 'KXC-12345678', 'QFC-12345678', 'KXP-1234567', 'KXP-123456789', 'KXP-ABCDEFGH', '../KXP-12345678']) {
    assert.equal(normalizeQuickFixId(value, 'PARTNER'), null);
  }
});

test('normalizes customer IDs only for the customer namespace', () => {
  assert.equal(normalizeQuickFixId('kxc-87654321', 'CUSTOMER'), 'KXC-87654321');
  assert.equal(normalizeQuickFixId('qfc-87654321', 'CUSTOMER'), 'QFC-87654321');
  assert.equal(normalizeQuickFixId('KXP-87654321', 'CUSTOMER'), null);
});

test('shows legacy IDs with KamXApp prefixes without changing stored values', () => {
  assert.equal(toKamXAppDisplayId('QFC-87654321'), 'KXC-87654321');
  assert.equal(toKamXAppDisplayId('QFP-12345678'), 'KXP-12345678');
  assert.equal(toKamXAppDisplayId('KXP-12345678'), 'KXP-12345678');
});
