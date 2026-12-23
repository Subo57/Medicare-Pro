const test = require('node:test');
const assert = require('node:assert/strict');
const {
  generateDirectLicenseKey,
  issueSignedLicenseToken,
  verifySignedLicenseToken,
  validateDirectLicenseRecord,
  sha256Hex
} = require('../src/licenseValidator');

const TEST_SECRET = '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef';

test('issues and validates a LIFETIME direct license key & HMAC token', () => {
  const licenseKey = generateDirectLicenseKey();
  assert.match(licenseKey, /^MCPL-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$/);

  const now = 1750000000000;
  const { token, tokenHash } = issueSignedLicenseToken({
    licenseKey,
    licenseType: 'LIFETIME',
    accessMode: 'FULL_ACCESS',
    planCode: 'LIFETIME',
    buyerEmail: 'Buyer@Pharmacy.in',
    isLifetime: true,
    activatedAtMillis: now
  }, TEST_SECRET);

  assert.equal(tokenHash, sha256Hex(token));
  assert.equal(tokenHash.length, 64);

  const sigCheck = verifySignedLicenseToken(token, TEST_SECRET, {
    expectedLicenseKey: licenseKey,
    expectedEmail: 'buyer@pharmacy.in',
    nowMs: now + 365 * 86400000 * 5
  });
  assert.equal(sigCheck.valid, true);
  assert.equal(sigCheck.claims.isLifetime, true);

  const recordVerdict = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'LIFETIME',
    access_mode: 'FULL_ACCESS',
    is_lifetime: true,
    buyer_email: 'buyer@pharmacy.in',
    token_hash: tokenHash,
    expires_at_ms: 0
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: token,
    callerEmail: 'buyer@pharmacy.in',
    secret: TEST_SECRET,
    nowMs: now + 9999999999
  });
  assert.equal(recordVerdict.valid, true);
  assert.equal(recordVerdict.isReadOnly, false);
  assert.equal(recordVerdict.accessMode, 'FULL_ACCESS');
});

test('rejects tampered token payload or signature', () => {
  const licenseKey = generateDirectLicenseKey();
  const { token, tokenHash } = issueSignedLicenseToken({
    licenseKey,
    licenseType: 'RECURRING',
    accessMode: 'READ_ONLY',
    buyerEmail: 'shop@pharmacy.in',
    durationDays: 30,
    activatedAtMillis: 1750000000000,
    expiresAtMillis: 1750000000000 + 30 * 86400000
  }, TEST_SECRET);

  const parts = token.split('.');
  const tamperedPayload = Buffer.from(
    Buffer.from(parts[1], 'base64url').toString('utf8').replace('READ_ONLY', 'FULL_ACCESS'),
    'utf8'
  ).toString('base64url');
  const forgedToken = `${parts[0]}.${tamperedPayload}.${parts[2]}`;

  const sigCheck = verifySignedLicenseToken(forgedToken, TEST_SECRET, {
    nowMs: 1750000000000 + 1000
  });
  assert.equal(sigCheck.valid, false);
  assert.equal(sigCheck.reason, 'INVALID_SIGNATURE');

  const recordVerdict = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'RECURRING',
    access_mode: 'READ_ONLY',
    is_lifetime: false,
    buyer_email: 'shop@pharmacy.in',
    token_hash: tokenHash,
    expires_at_ms: 1750000000000 + 30 * 86400000
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: forgedToken,
    secret: TEST_SECRET,
    nowMs: 1750000000000 + 1000
  });
  assert.equal(recordVerdict.valid, false);
});

test('enforces READ_ONLY, recurring expiry, device binding, and REVOKED states', () => {
  const licenseKey = generateDirectLicenseKey();
  const now = 1750000000000;
  const expiresAt = now + 30 * 86400000;
  const { token, tokenHash } = issueSignedLicenseToken({
    licenseKey,
    licenseType: 'RECURRING',
    accessMode: 'READ_ONLY',
    buyerEmail: 'staff@pharmacy.in',
    boundDeviceId: 'dev_01',
    durationDays: 30,
    activatedAtMillis: now,
    expiresAtMillis: expiresAt
  }, TEST_SECRET);

  // Active READ_ONLY
  const readOnlyVerdict = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'RECURRING',
    access_mode: 'READ_ONLY',
    is_lifetime: false,
    buyer_email: 'staff@pharmacy.in',
    bound_device_id: 'dev_01',
    token_hash: tokenHash,
    expires_at_ms: expiresAt
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: token,
    deviceId: 'dev_01',
    callerEmail: 'staff@pharmacy.in',
    secret: TEST_SECRET,
    nowMs: now + 5000
  });
  assert.equal(readOnlyVerdict.valid, true);
  assert.equal(readOnlyVerdict.isReadOnly, true);
  assert.equal(readOnlyVerdict.accessMode, 'READ_ONLY');

  // Device mismatch blocked
  const wrongDevice = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'RECURRING',
    access_mode: 'READ_ONLY',
    is_lifetime: false,
    buyer_email: 'staff@pharmacy.in',
    bound_device_id: 'dev_01',
    token_hash: tokenHash,
    expires_at_ms: expiresAt
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: token,
    deviceId: 'dev_99',
    secret: TEST_SECRET,
    nowMs: now + 5000
  });
  assert.equal(wrongDevice.valid, false);
  assert.equal(wrongDevice.reason, 'DEVICE_MISMATCH');

  // Recurring expired after 30 days
  const expired = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'RECURRING',
    access_mode: 'READ_ONLY',
    is_lifetime: false,
    buyer_email: 'staff@pharmacy.in',
    bound_device_id: 'dev_01',
    token_hash: tokenHash,
    expires_at_ms: expiresAt
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: token,
    deviceId: 'dev_01',
    secret: TEST_SECRET,
    nowMs: expiresAt + 60000
  });
  assert.equal(expired.valid, false);
  assert.equal(expired.reason, 'LICENSE_EXPIRED');

  // Revoked even before expiry
  const revoked = validateDirectLicenseRecord({
    license_key: licenseKey,
    license_type: 'RECURRING',
    access_mode: 'REVOKED',
    is_lifetime: false,
    buyer_email: 'staff@pharmacy.in',
    token_hash: tokenHash,
    expires_at_ms: expiresAt
  }, {
    expectedLicenseKey: licenseKey,
    licenseToken: token,
    secret: TEST_SECRET,
    nowMs: now + 5000
  });
  assert.equal(revoked.valid, false);
  assert.equal(revoked.reason, 'LICENSE_REVOKED');
});
