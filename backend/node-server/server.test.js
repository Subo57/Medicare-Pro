'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');

const TMP_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'medicare-server-test-'));
const TEST_ADMIN_KEY = 'test-admin-secret-12345';
const TEST_SIGNING_SECRET = 'test-signing-secret-abcdef123456';

process.env.ADMIN_KEY = TEST_ADMIN_KEY;
process.env.LICENSE_SIGNING_SECRET = TEST_SIGNING_SECRET;
process.env.DATA_FILE = path.join(TMP_DIR, 'db.json');
process.env.RATE_LIMIT_VERIFY_PER_MIN = '12';
process.env.RATE_LIMIT_GLOBAL_PER_MIN = '200';

const { createServer } = require('./server');

let server;
let baseUrl;

test.before(async () => {
  server = createServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  baseUrl = `http://127.0.0.1:${addr.port}`;
});

test.after(async () => {
  await new Promise((resolve) => server.close(resolve));
  fs.rmSync(TMP_DIR, { recursive: true, force: true });
});

async function jsonReq(method, urlPath, body, headers = {}) {
  const res = await fetch(`${baseUrl}${urlPath}`, {
    method,
    headers: {
      ...(body ? { 'Content-Type': 'application/json' } : {}),
      ...headers
    },
    body: body ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch (_e) {
    json = null;
  }
  return { status: res.status, headers: res.headers, text, json };
}

function authHeaders() {
  return { Authorization: `Bearer ${TEST_ADMIN_KEY}` };
}

function parseAndVerifyToken(token) {
  const parts = String(token || '').split('.');
  assert.equal(parts.length, 2, 'Token must have payload.signature format');
  const [payloadB64, sigB64] = parts;
  const expectedSig = crypto
    .createHmac('sha256', TEST_SIGNING_SECRET)
    .update(payloadB64)
    .digest('base64url');
  assert.equal(sigB64, expectedSig, 'HMAC signature must match signing secret');
  return JSON.parse(Buffer.from(payloadB64, 'base64url').toString('utf8'));
}

test('healthz and dashboard serve cleanly', async () => {
  const health = await jsonReq('GET', '/healthz');
  assert.equal(health.status, 200);
  assert.equal(health.json.ok, true);
  assert.equal(health.json.adminConfigured, true);

  const dash = await jsonReq('GET', '/');
  assert.equal(dash.status, 200);
  assert.ok(dash.text.includes('MediCare Pro'));
  assert.ok(dash.text.includes('ADMIN_KEY'));
});

test('admin routes reject missing or wrong key', async () => {
  const noAuth = await jsonReq('GET', '/v1/admin/licenses');
  assert.equal(noAuth.status, 401);

  const badAuth = await jsonReq('GET', '/v1/admin/stats', null, { Authorization: 'Bearer wrong-key-here' });
  assert.equal(badAuth.status, 401);
});

test('full lifecycle: lifetime license, token payload, device limit, reset, revoke, renew, delete', async () => {
  // 1. Create lifetime key (max 1 device)
  const createLife = await jsonReq(
    'POST',
    '/v1/admin/licenses',
    { plan: 'lifetime', maxDevices: 1, buyerName: 'City Pharmacy', buyerPhone: '+919999900000' },
    authHeaders()
  );
  assert.equal(createLife.status, 201);
  const lifeKey = createLife.json.license.licenseKey;
  assert.ok(lifeKey.startsWith('MCPR-'));

  const devA = 'a'.repeat(64);
  const devB = 'b'.repeat(64);
  const nonce1 = crypto.randomUUID();

  // 2. Verify without dashes (normalization check)
  const verifyOk = await jsonReq('POST', '/v1/licenses/verify', {
    licenseKey: lifeKey.replaceAll('-', '').toLowerCase(),
    deviceHash: devA,
    nonce: nonce1
  });
  assert.equal(verifyOk.status, 200);
  assert.equal(verifyOk.json.valid, true);
  assert.equal(verifyOk.json.plan, 'lifetime');
  assert.equal(verifyOk.json.expiresAt, null);
  const payload = parseAndVerifyToken(verifyOk.json.token);
  assert.equal(payload.dev, devA);
  assert.equal(payload.nonce, nonce1);
  assert.equal(payload.plan, 'lifetime');
  assert.equal(payload.exp, null);

  // 3. Second device hits device_limit_reached
  const limitHit = await jsonReq('POST', '/v1/licenses/verify', {
    licenseKey: lifeKey,
    deviceHash: devB,
    nonce: crypto.randomUUID()
  });
  assert.equal(limitHit.status, 200);
  assert.equal(limitHit.json.valid, false);
  assert.equal(limitHit.json.reason, 'device_limit_reached');

  // 4. Reset devices lets device B activate
  const reset = await jsonReq(
    'POST',
    `/v1/admin/licenses/${encodeURIComponent(lifeKey)}/reset-devices`,
    {},
    authHeaders()
  );
  assert.equal(reset.status, 200);
  assert.equal(reset.json.license.devicesCount, 0);

  const verifyDevB = await jsonReq('POST', '/v1/licenses/verify', {
    licenseKey: lifeKey,
    deviceHash: devB,
    nonce: crypto.randomUUID()
  });
  assert.equal(verifyDevB.json.valid, true);

  // 5. Self-service deactivate frees device B
  const deactivate = await jsonReq('POST', '/v1/licenses/deactivate', {
    licenseKey: lifeKey,
    deviceHash: devB
  });
  assert.equal(deactivate.status, 200);
  assert.equal(deactivate.json.devicesCount, 0);

  // 6. Revoke locks immediately with invalid_or_revoked
  const revoke = await jsonReq(
    'POST',
    `/v1/admin/licenses/${encodeURIComponent(lifeKey)}/revoke`,
    { revoked: true },
    authHeaders()
  );
  assert.equal(revoke.status, 200);
  assert.equal(revoke.json.license.status, 'revoked');

  const verifyRevoked = await jsonReq('POST', '/v1/licenses/verify', {
    licenseKey: lifeKey,
    deviceHash: devA,
    nonce: crypto.randomUUID()
  });
  assert.equal(verifyRevoked.json.valid, false);
  assert.equal(verifyRevoked.json.reason, 'invalid_or_revoked');

  // 7. Create recurring key and verify exp field + renewal
  const createRec = await jsonReq(
    'POST',
    '/v1/admin/licenses',
    { plan: 'recurring', durationDays: 30, maxDevices: 2, buyerName: 'Apollo Care' },
    authHeaders()
  );
  assert.equal(createRec.status, 201);
  const recKey = createRec.json.license.licenseKey;
  const nonceRec = crypto.randomUUID();
  const verifyRec = await jsonReq('POST', '/v1/licenses/verify', {
    licenseKey: recKey,
    deviceHash: devA,
    nonce: nonceRec
  });
  assert.equal(verifyRec.json.valid, true);
  assert.equal(verifyRec.json.plan, 'recurring');
  assert.ok(verifyRec.json.expiresAt);
  const recPayload = parseAndVerifyToken(verifyRec.json.token);
  assert.equal(recPayload.exp, verifyRec.json.expiresAt);
  assert.equal(recPayload.nonce, nonceRec);

  const renew = await jsonReq(
    'POST',
    `/v1/admin/licenses/${encodeURIComponent(recKey)}/renew`,
    { plan: 'recurring', durationDays: 30 },
    authHeaders()
  );
  assert.equal(renew.status, 200);
  assert.ok(Date.parse(renew.json.license.expiresAt) > Date.parse(verifyRec.json.expiresAt));

  // 8. Delete test license
  const del = await jsonReq('DELETE', `/v1/admin/licenses/${encodeURIComponent(lifeKey)}`, null, authHeaders());
  assert.equal(del.status, 200);
});

test('legacy order/code endpoints and backup work end-to-end', async () => {
  const ping = await jsonReq('GET', '/?action=ping');
  assert.equal(ping.status, 200);
  assert.equal(ping.json.ok, true);

  const order = await jsonReq('POST', '/', {
    action: 'create_order',
    order: {
      orderRef: 'MCP-TEST-1001',
      planName: '30 Days Plan',
      exactAmountPaise: 19900,
      customerName: 'Ramesh Medicals',
      customerPhone: '9876543210'
    }
  });
  assert.equal(order.status, 200);
  assert.equal(order.json.ok, true);

  const list = await jsonReq('GET', '/v1/admin/orders', null, authHeaders());
  assert.equal(list.status, 200);
  assert.ok(list.json.orders.some((o) => o.orderRef === 'MCP-TEST-1001'));

  const backup = await jsonReq('GET', '/v1/admin/backup', null, authHeaders());
  assert.equal(backup.status, 200);
  assert.ok(Array.isArray(backup.json.licenses));
  assert.ok(Array.isArray(backup.json.orders));
});

test('rate limiter returns HTTP 429 on excessive verify calls', async () => {
  let saw429 = false;
  for (let i = 0; i < 15; i += 1) {
    const res = await jsonReq('POST', '/v1/licenses/verify', {
      licenseKey: 'XXXX-XXXX-XXXX-XXXX',
      deviceHash: 'c'.repeat(64),
      nonce: crypto.randomUUID()
    });
    if (res.status === 429) {
      saw429 = true;
      assert.equal(res.json.reason, 'rate_limited');
      break;
    }
  }
  assert.equal(saw429, true, 'Expected HTTP 429 after exceeding verify rate limit');
});
