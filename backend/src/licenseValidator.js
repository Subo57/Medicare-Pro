const crypto = require('crypto');

const ALLOWED_ACCESS_MODES = new Set(['FULL_ACCESS', 'READ_ONLY', 'REVOKED']);
const ALLOWED_LICENSE_TYPES = new Set(['LIFETIME', 'RECURRING']);

function sha256Hex(value) {
  return crypto.createHash('sha256').update(String(value || ''), 'utf8').digest('hex');
}

function constantTimeEqualHex(a, b) {
  const strA = String(a || '').trim().toLowerCase();
  const strB = String(b || '').trim().toLowerCase();
  if (!strA || strA.length !== strB.length) return false;
  return crypto.timingSafeEqual(Buffer.from(strA, 'utf8'), Buffer.from(strB, 'utf8'));
}

function normalizeEmail(email) {
  return String(email || '').trim().toLowerCase();
}

function generateDirectLicenseKey() {
  const seg = () => crypto.randomBytes(2).toString('hex').toUpperCase();
  return `MCPL-${seg()}-${seg()}-${seg()}`;
}

function issueSignedLicenseToken(claims, secret) {
  const signingSecret = String(secret || '').trim();
  if (signingSecret.length < 16) {
    throw new Error('LICENSE_TOKEN_SECRET must be at least 16 characters.');
  }
  const licenseKey = String(claims.licenseKey || '').trim().toUpperCase();
  const buyerEmail = normalizeEmail(claims.buyerEmail);
  const licenseType = String(claims.licenseType || 'RECURRING').toUpperCase();
  const accessMode = String(claims.accessMode || 'FULL_ACCESS').toUpperCase();
  if (!licenseKey || !buyerEmail || !ALLOWED_LICENSE_TYPES.has(licenseType) || !ALLOWED_ACCESS_MODES.has(accessMode)) {
    throw new Error('Invalid direct license claims.');
  }

  const payload = {
    typ: 'MCP_DIRECT_LICENSE',
    v: 1,
    licenseKey,
    licenseType,
    accessMode,
    planCode: String(claims.planCode || (licenseType === 'LIFETIME' ? 'LIFETIME' : 'MONTHLY_30D')),
    buyerEmail,
    ownerUid: String(claims.ownerUid || '').trim(),
    boundDeviceId: String(claims.boundDeviceId || '').trim(),
    isLifetime: Boolean(claims.isLifetime || licenseType === 'LIFETIME'),
    durationDays: Number(claims.durationDays || 0),
    billingCycleCount: Math.max(1, Number(claims.billingCycleCount || 1)),
    activatedAtMillis: Number(claims.activatedAtMillis || Date.now()),
    expiresAtMillis: Boolean(claims.isLifetime || licenseType === 'LIFETIME') ? 0 : Number(claims.expiresAtMillis || 0),
    iat: Number(claims.iat || Date.now()),
    jti: claims.jti || crypto.randomBytes(8).toString('hex')
  };

  const encodedPayload = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const signature = crypto
    .createHmac('sha256', signingSecret)
    .update(encodedPayload, 'utf8')
    .digest('base64url');

  const token = `MCP1.${encodedPayload}.${signature}`;
  return {
    token,
    tokenHash: sha256Hex(token),
    payload
  };
}

function verifySignedLicenseToken(token, secret, options = {}) {
  const signingSecret = String(secret || '').trim();
  if (signingSecret.length < 16) {
    return { valid: false, reason: 'SERVER_SECRET_NOT_CONFIGURED' };
  }
  const parts = String(token || '').trim().split('.');
  if (parts.length !== 3 || parts[0] !== 'MCP1') {
    return { valid: false, reason: 'MALFORMED_TOKEN' };
  }

  const [, encodedPayload, providedSig] = parts;
  const expectedSig = crypto
    .createHmac('sha256', signingSecret)
    .update(encodedPayload, 'utf8')
    .digest('base64url');

  const bufProvided = Buffer.from(providedSig, 'utf8');
  const bufExpected = Buffer.from(expectedSig, 'utf8');
  if (bufProvided.length !== bufExpected.length || !crypto.timingSafeEqual(bufProvided, bufExpected)) {
    return { valid: false, reason: 'INVALID_SIGNATURE' };
  }

  let claims;
  try {
    claims = JSON.parse(Buffer.from(encodedPayload, 'base64url').toString('utf8'));
  } catch {
    return { valid: false, reason: 'CORRUPT_PAYLOAD' };
  }

  if (claims.typ !== 'MCP_DIRECT_LICENSE') {
    return { valid: false, reason: 'INVALID_TOKEN_TYPE' };
  }

  if (options.expectedLicenseKey && String(claims.licenseKey || '').toUpperCase() !== String(options.expectedLicenseKey).trim().toUpperCase()) {
    return { valid: false, reason: 'LICENSE_KEY_MISMATCH' };
  }
  if (options.expectedEmail && normalizeEmail(claims.buyerEmail) !== normalizeEmail(options.expectedEmail)) {
    return { valid: false, reason: 'BUYER_EMAIL_MISMATCH' };
  }
  if (claims.boundDeviceId && options.deviceId && String(claims.boundDeviceId) !== String(options.deviceId).trim()) {
    return { valid: false, reason: 'DEVICE_MISMATCH' };
  }

  const nowMs = Number(options.nowMs || Date.now());
  const isLifetime = Boolean(claims.isLifetime || claims.licenseType === 'LIFETIME');
  if (!isLifetime && Number(claims.expiresAtMillis || 0) > 0 && nowMs > Number(claims.expiresAtMillis)) {
    return { valid: false, reason: 'LICENSE_EXPIRED', claims };
  }
  if (String(claims.accessMode || '') === 'REVOKED') {
    return { valid: false, reason: 'LICENSE_REVOKED', claims };
  }

  return {
    valid: true,
    reason: 'OK',
    claims,
    tokenHash: sha256Hex(token)
  };
}

function validateDirectLicenseRecord(record, options = {}) {
  if (!record) {
    return { valid: false, reason: 'LICENSE_NOT_FOUND', isReadOnly: false, accessMode: 'REVOKED' };
  }

  const licenseKey = String(record.license_key || record.licenseKey || '').trim().toUpperCase();
  const licenseType = String(record.license_type || record.licenseType || 'RECURRING').toUpperCase();
  const accessMode = String(record.access_mode || record.accessMode || 'REVOKED').toUpperCase();
  const isLifetime = Boolean(record.is_lifetime ?? record.isLifetime ?? (licenseType === 'LIFETIME'));
  const expiresAtMillis = Number(record.expires_at_ms ?? record.expiresAtMillis ?? 0);
  const tokenHashStored = String(record.token_hash || record.tokenHash || '').trim().toLowerCase();
  const boundDeviceId = String(record.bound_device_id || record.boundDeviceId || '').trim();
  const buyerEmail = normalizeEmail(record.buyer_email || record.buyerEmail);
  const ownerUid = String(record.owner_uid || record.ownerUid || '').trim();
  const nowMs = Number(options.nowMs || Date.now());

  if (options.expectedLicenseKey && licenseKey !== String(options.expectedLicenseKey).trim().toUpperCase()) {
    return { valid: false, reason: 'LICENSE_KEY_MISMATCH', isReadOnly: false, accessMode: 'REVOKED' };
  }
  if (accessMode === 'REVOKED') {
    return { valid: false, reason: 'LICENSE_REVOKED', isReadOnly: false, accessMode: 'REVOKED' };
  }
  if (!ALLOWED_ACCESS_MODES.has(accessMode) || !ALLOWED_LICENSE_TYPES.has(licenseType)) {
    return { valid: false, reason: 'INVALID_LICENSE_RECORD', isReadOnly: false, accessMode: 'REVOKED' };
  }

  if (options.callerEmail && buyerEmail && normalizeEmail(options.callerEmail) !== buyerEmail) {
    if (!options.callerUid || !ownerUid || options.callerUid !== ownerUid) {
      return { valid: false, reason: 'BUYER_MISMATCH', isReadOnly: false, accessMode: 'REVOKED' };
    }
  }
  if (boundDeviceId && options.deviceId && boundDeviceId !== String(options.deviceId).trim()) {
    return { valid: false, reason: 'DEVICE_MISMATCH', isReadOnly: false, accessMode: 'REVOKED' };
  }

  if (options.licenseToken) {
    const providedTokenHash = sha256Hex(options.licenseToken);
    if (!constantTimeEqualHex(providedTokenHash, tokenHashStored)) {
      return { valid: false, reason: 'TOKEN_HASH_MISMATCH', isReadOnly: false, accessMode: 'REVOKED' };
    }
    if (options.secret) {
      const sigResult = verifySignedLicenseToken(options.licenseToken, options.secret, {
        expectedLicenseKey: licenseKey,
        expectedEmail: buyerEmail,
        deviceId: options.deviceId,
        nowMs
      });
      if (!sigResult.valid) {
        return { valid: false, reason: sigResult.reason, isReadOnly: false, accessMode: 'REVOKED' };
      }
    }
  }

  if (!isLifetime && expiresAtMillis > 0 && nowMs > expiresAtMillis) {
    return {
      valid: false,
      reason: 'LICENSE_EXPIRED',
      isReadOnly: accessMode === 'READ_ONLY',
      accessMode,
      licenseType,
      isLifetime: false,
      expiresAtMillis,
      remainingDays: 0
    };
  }

  const remainingDays = isLifetime || expiresAtMillis <= 0
    ? 0
    : Math.max(0, Math.ceil((expiresAtMillis - nowMs) / 86400000));

  return {
    valid: true,
    reason: 'OK',
    licenseKey,
    licenseType,
    accessMode,
    isReadOnly: accessMode === 'READ_ONLY',
    isLifetime,
    planCode: String(record.plan_code || record.planCode || ''),
    planName: String(record.plan_name || record.planName || ''),
    billingCycleCount: Number(record.billing_cycle_count ?? record.billingCycleCount ?? 1),
    buyerEmail,
    expiresAtMillis,
    remainingDays
  };
}

module.exports = {
  ALLOWED_ACCESS_MODES,
  ALLOWED_LICENSE_TYPES,
  sha256Hex,
  constantTimeEqualHex,
  normalizeEmail,
  generateDirectLicenseKey,
  issueSignedLicenseToken,
  verifySignedLicenseToken,
  validateDirectLicenseRecord
};
