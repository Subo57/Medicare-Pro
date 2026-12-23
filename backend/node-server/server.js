'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || '0.0.0.0';
const ADMIN_KEY = String(process.env.ADMIN_KEY || '').trim();
const LICENSE_SIGNING_SECRET = String(process.env.LICENSE_SIGNING_SECRET || ADMIN_KEY).trim();
const DATA_FILE = process.env.DATA_FILE || path.join(__dirname, 'data', 'medicare-db.json');
const OWNER_EMAIL = String(process.env.OWNER_EMAIL || 'subhashalase7@gmail.com').trim();
const RATE_LIMIT_VERIFY_PER_MIN = Math.max(5, Number(process.env.RATE_LIMIT_VERIFY_PER_MIN || 30));
const RATE_LIMIT_GLOBAL_PER_MIN = Math.max(30, Number(process.env.RATE_LIMIT_GLOBAL_PER_MIN || 120));
const MAX_LOGS = 500;
const MAX_BODY_BYTES = 1024 * 1024;
const PUBLIC_DASHBOARD_PATH = path.join(__dirname, 'public', 'index.html');

const ALLOWED_ORDER_STATUSES = new Set([
  'PENDING_PAYMENT',
  'AWAITING_VERIFICATION',
  'CONFIRMED_FOR_PAYMENT',
  'APPROVED',
  'REJECTED',
  'DENIED',
  'CANCELLED'
]);

const DAY_MS = 24 * 60 * 60 * 1000;
const KEY_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

if (ADMIN_KEY.length < 8) {
  console.warn('[WARN] ADMIN_KEY is missing or shorter than 8 characters. Admin endpoints are locked until configured.');
}
if (!process.env.LICENSE_SIGNING_SECRET) {
  console.warn('[WARN] LICENSE_SIGNING_SECRET is not set; falling back to ADMIN_KEY. Set a dedicated secret in production.');
}

function ensureDbShape(raw) {
  const db = raw && typeof raw === 'object' ? raw : {};
  return {
    licenses: Array.isArray(db.licenses) ? db.licenses : [],
    orders: Array.isArray(db.orders) ? db.orders : [],
    codes: Array.isArray(db.codes) ? db.codes : [],
    logs: Array.isArray(db.logs) ? db.logs : []
  };
}

function loadDb() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      return ensureDbShape(JSON.parse(fs.readFileSync(DATA_FILE, 'utf8')));
    }
  } catch (err) {
    console.error('[DB] Failed reading DB file:', err.message);
  }
  return ensureDbShape(null);
}

function saveDb(db) {
  const normalized = ensureDbShape(db);
  if (normalized.logs.length > MAX_LOGS) {
    normalized.logs = normalized.logs.slice(-MAX_LOGS);
  }
  fs.mkdirSync(path.dirname(DATA_FILE), { recursive: true });
  const tmp = `${DATA_FILE}.${process.pid}.${Date.now()}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(normalized, null, 2), 'utf8');
  fs.renameSync(tmp, DATA_FILE);
}

function appendLog(db, entry) {
  db.logs.push({
    id: crypto.randomUUID(),
    timestamp: new Date().toISOString(),
    ...entry
  });
  if (db.logs.length > MAX_LOGS) {
    db.logs = db.logs.slice(-MAX_LOGS);
  }
}

function normalizeLicenseKey(raw) {
  const alnum = String(raw || '').trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (!alnum) return '';
  return alnum.match(/.{1,4}/g).join('-');
}

function compactKey(raw) {
  return String(raw || '').trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
}

function generateLicenseKey() {
  let chars = '';
  const bytes = crypto.randomBytes(16);
  for (let i = 0; i < 16; i += 1) {
    chars += KEY_ALPHABET[bytes[i] % KEY_ALPHABET.length];
  }
  return `MCPR-${chars.slice(0, 4)}-${chars.slice(4, 8)}-${chars.slice(8, 12)}`;
}

function maskKey(key) {
  const raw = compactKey(key);
  if (raw.length <= 4) return '****';
  return `••••-••••-${raw.slice(-4)}`;
}

function extractAdminKey(req, url, body) {
  const authHeader = String(req.headers.authorization || '').trim();
  if (authHeader.toLowerCase().startsWith('bearer ')) {
    return authHeader.slice(7).trim();
  }
  const headerKey = String(req.headers['x-admin-key'] || '').trim();
  if (headerKey) return headerKey;
  if (body && typeof body.adminKey === 'string' && body.adminKey.trim()) {
    return body.adminKey.trim();
  }
  return String(url.searchParams.get('adminKey') || '').trim();
}

function isAuthorized(providedKey) {
  if (ADMIN_KEY.length < 8) return false;
  const candidate = String(providedKey || '').trim();
  if (!candidate) return false;
  const a = Buffer.from(candidate, 'utf8');
  const b = Buffer.from(ADMIN_KEY, 'utf8');
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

function signLicenseToken({ plan, expiresAt, deviceHash, nonce, licenseKey, nowMs }) {
  const payload = {
    plan,
    exp: plan === 'lifetime' ? null : (expiresAt || null),
    dev: deviceHash,
    nonce,
    iat: new Date(nowMs).toISOString(),
    sub: maskKey(licenseKey)
  };
  const payloadB64 = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const secret = LICENSE_SIGNING_SECRET || 'ephemeral-dev-secret-change-in-production';
  const sigB64 = crypto.createHmac('sha256', secret).update(payloadB64).digest('base64url');
  return `${payloadB64}.${sigB64}`;
}

function computeLicenseStatus(lic, nowMs = Date.now()) {
  if (lic.revoked) return 'revoked';
  const plan = String(lic.plan || 'recurring').toLowerCase() === 'lifetime' ? 'lifetime' : 'recurring';
  if (plan === 'recurring') {
    const expMs = lic.expiresAt ? Date.parse(lic.expiresAt) : NaN;
    if (!Number.isFinite(expMs) || expMs <= nowMs) return 'expired';
  }
  return 'active';
}

function serializeLicense(lic, nowMs = Date.now()) {
  const devices = Array.isArray(lic.devices) ? lic.devices : [];
  return {
    licenseKey: lic.licenseKey,
    plan: lic.plan === 'lifetime' ? 'lifetime' : 'recurring',
    status: computeLicenseStatus(lic, nowMs),
    revoked: Boolean(lic.revoked),
    expiresAt: lic.plan === 'lifetime' ? null : (lic.expiresAt || null),
    maxDevices: Math.max(1, Number(lic.maxDevices || 1)),
    devicesCount: devices.length,
    devices,
    buyerName: lic.buyerName || '',
    buyerPhone: lic.buyerPhone || '',
    buyerEmail: lic.buyerEmail || '',
    orderRef: lic.orderRef || '',
    notes: lic.notes || '',
    createdAt: lic.createdAt || null,
    updatedAt: lic.updatedAt || null,
    lastVerifiedAt: lic.lastVerifiedAt || null
  };
}

function clientIp(req) {
  const forwarded = String(req.headers['x-forwarded-for'] || '').split(',')[0].trim();
  return forwarded || req.socket?.remoteAddress || 'unknown';
}

const rateBuckets = new Map();

function checkRateLimit(bucketKey, maxPerMinute, nowMs = Date.now()) {
  const windowMs = 60 * 1000;
  let entry = rateBuckets.get(bucketKey);
  if (!entry || nowMs - entry.windowStart >= windowMs) {
    entry = { windowStart: nowMs, count: 0 };
    rateBuckets.set(bucketKey, entry);
  }
  entry.count += 1;
  if (rateBuckets.size > 5000) {
    for (const [k, v] of rateBuckets.entries()) {
      if (nowMs - v.windowStart >= windowMs) rateBuckets.delete(k);
    }
  }
  const retryAfterSec = Math.max(1, Math.ceil((entry.windowStart + windowMs - nowMs) / 1000));
  return {
    allowed: entry.count <= maxPerMinute,
    retryAfterSec
  };
}

function applySecurityHeaders(res) {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'DENY');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('Access-Control-Allow-Origin', process.env.CORS_ORIGIN || '*');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization, X-Admin-Key');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, DELETE, OPTIONS');
}

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  applySecurityHeaders(res);
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    ...extraHeaders
  });
  res.end(body);
}

function sendDashboard(res) {
  applySecurityHeaders(res);
  res.setHeader(
    'Content-Security-Policy',
    "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'"
  );
  if (fs.existsSync(PUBLIC_DASHBOARD_PATH)) {
    const html = fs.readFileSync(PUBLIC_DASHBOARD_PATH, 'utf8');
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
    res.end(html);
    return;
  }
  res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
  res.end('MediCare Pro Self-Hosted Server is running. Dashboard file missing.');
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = '';
    let aborted = false;
    req.on('data', (chunk) => {
      if (aborted) return;
      raw += chunk;
      if (raw.length > MAX_BODY_BYTES) {
        aborted = true;
        const err = new Error('Payload too large');
        err.statusCode = 413;
        reject(err);
        req.destroy();
      }
    });
    req.on('end', () => {
      if (aborted) return;
      if (!raw.trim()) return resolve({});
      try {
        const parsed = JSON.parse(raw);
        if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
          const err = new Error('JSON body must be an object');
          err.statusCode = 400;
          return reject(err);
        }
        resolve(parsed);
      } catch (_e) {
        const err = new Error('Invalid JSON body');
        err.statusCode = 400;
        reject(err);
      }
    });
    req.on('error', reject);
  });
}

function findLicense(db, rawKey) {
  const target = compactKey(rawKey);
  if (!target) return null;
  return db.licenses.find((l) => compactKey(l.licenseKey) === target) || null;
}

function createLicenseRecord(db, body) {
  const plan = String(body.plan || 'recurring').trim().toLowerCase() === 'lifetime' ? 'lifetime' : 'recurring';
  const durationDays = Math.max(1, Math.min(3650, Math.floor(Number(body.durationDays || 30))));
  const maxDevices = Math.max(1, Math.min(50, Math.floor(Number(body.maxDevices || 1))));
  const customKey = body.licenseKey ? normalizeLicenseKey(body.licenseKey) : '';
  if (customKey && customKey.length < 8) {
    const err = new Error('Custom license key must contain at least 8 alphanumeric characters.');
    err.statusCode = 400;
    throw err;
  }

  let licenseKey = customKey || generateLicenseKey();
  while (!customKey && findLicense(db, licenseKey)) {
    licenseKey = generateLicenseKey();
  }
  if (customKey && findLicense(db, customKey)) {
    const err = new Error('License key already exists.');
    err.statusCode = 409;
    throw err;
  }

  const nowMs = Date.now();
  let expiresAt = null;
  if (plan === 'recurring') {
    if (body.expiresAt) {
      const parsed = Date.parse(String(body.expiresAt));
      if (!Number.isFinite(parsed) || parsed <= nowMs) {
        const err = new Error('expiresAt must be a valid future ISO-8601 date.');
        err.statusCode = 400;
        throw err;
      }
      expiresAt = new Date(parsed).toISOString();
    } else {
      expiresAt = new Date(nowMs + durationDays * DAY_MS).toISOString();
    }
  }

  const nowIso = new Date(nowMs).toISOString();
  const record = {
    licenseKey,
    plan,
    revoked: false,
    expiresAt,
    maxDevices,
    devices: [],
    buyerName: String(body.buyerName || '').trim().slice(0, 120),
    buyerPhone: String(body.buyerPhone || '').trim().slice(0, 40),
    buyerEmail: String(body.buyerEmail || '').trim().slice(0, 160),
    orderRef: String(body.orderRef || '').trim().slice(0, 80),
    notes: String(body.notes || '').trim().slice(0, 500),
    createdAt: nowIso,
    updatedAt: nowIso,
    lastVerifiedAt: null
  };
  db.licenses.push(record);
  appendLog(db, {
    type: 'LICENSE_CREATED',
    licenseKey: maskKey(record.licenseKey),
    plan: record.plan,
    detail: record.buyerName ? `Issued for ${record.buyerName}` : 'Created via admin panel'
  });
  return record;
}

function normalizeDeviceEntry(entry) {
  if (typeof entry === 'string') {
    return { hash: entry, firstSeenAt: null, lastSeenAt: null };
  }
  return entry && typeof entry === 'object' ? entry : null;
}

function findDeviceIndex(devices, deviceHash) {
  return devices.findIndex((d) => {
    const normalized = normalizeDeviceEntry(d);
    return normalized && normalized.hash === deviceHash;
  });
}

function createServer() {
  return http.createServer(async (req, res) => {
    const url = new URL(req.url || '/', `http://localhost:${PORT}`);
    const pathname = url.pathname.replace(/\/+$/, '') || '/';
    const action = String(url.searchParams.get('action') || '').trim().toLowerCase();
    const ip = clientIp(req);

    if (req.method === 'OPTIONS') {
      applySecurityHeaders(res);
      res.writeHead(204);
      res.end();
      return;
    }

    if (pathname !== '/healthz') {
      const globalLimit = checkRateLimit(`global:${ip}`, RATE_LIMIT_GLOBAL_PER_MIN);
      if (!globalLimit.allowed) {
        return sendJson(
          res,
          429,
          { valid: false, ok: false, reason: 'rate_limited', error: 'Too many requests' },
          { 'Retry-After': String(globalLimit.retryAfterSec) }
        );
      }
    }

    try {
      // --- Health Check ---
      if (req.method === 'GET' && pathname === '/healthz') {
        return sendJson(res, 200, {
          ok: true,
          status: 'healthy',
          service: 'medicare-pro-self-hosted',
          adminConfigured: ADMIN_KEY.length >= 8,
          serverTime: new Date().toISOString()
        });
      }

      // --- Dashboard & Legacy GET Actions ---
      if (req.method === 'GET' && pathname === '/') {
        if (!action) return sendDashboard(res);
        if (action === 'ping') {
          const db = loadDb();
          return sendJson(res, 200, {
            ok: true,
            host: 'MediCare Pro Self-Hosted Server',
            ownerEmail: OWNER_EMAIL,
            orderCount: db.orders.length,
            licenseCount: db.licenses.length,
            adminKeyConfigured: ADMIN_KEY.length >= 8,
            serverTimeMs: Date.now()
          });
        }
        if (action === 'list_orders') {
          if (!isAuthorized(extractAdminKey(req, url))) {
            return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
          }
          return sendJson(res, 200, { ok: true, orders: loadDb().orders });
        }
        if (action === 'list_codes') {
          if (!isAuthorized(extractAdminKey(req, url))) {
            return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
          }
          return sendJson(res, 200, { ok: true, codes: loadDb().codes });
        }
        if (action === 'get_order_status') {
          const ref = String(url.searchParams.get('orderRef') || '').trim();
          const found = loadDb().orders.find((o) => o.orderRef === ref);
          if (!found) return sendJson(res, 404, { ok: false, error: 'Order not found' });
          return sendJson(res, 200, {
            ok: true,
            order: {
              orderRef: found.orderRef,
              status: found.status,
              notes: found.notes || '',
              planName: found.planName || '',
              exactAmountPaise: Number(found.exactAmountPaise || 0),
              updatedAt: Number(found.updatedAt || 0)
            }
          });
        }
        return sendJson(res, 400, { ok: false, error: `Unknown action: ${action}` });
      }

      // --- Public License Verification Endpoint (Android LicenseGate Contract) ---
      if (req.method === 'POST' && pathname === '/v1/licenses/verify') {
        const limit = checkRateLimit(`verify:${ip}`, RATE_LIMIT_VERIFY_PER_MIN);
        if (!limit.allowed) {
          return sendJson(
            res,
            429,
            { valid: false, plan: null, expiresAt: null, token: null, reason: 'rate_limited' },
            { 'Retry-After': String(limit.retryAfterSec) }
          );
        }

        const body = await readJsonBody(req);
        const licenseKey = normalizeLicenseKey(body.licenseKey);
        const deviceHash = String(body.deviceHash || '').trim().toLowerCase();
        const nonce = String(body.nonce || '').trim();

        if (!licenseKey || deviceHash.length < 16 || !nonce || nonce.length > 128) {
          return sendJson(res, 400, {
            valid: false,
            plan: null,
            expiresAt: null,
            token: null,
            reason: 'invalid_or_revoked'
          });
        }

        const db = loadDb();
        const lic = findLicense(db, licenseKey);
        const nowMs = Date.now();
        const nowIso = new Date(nowMs).toISOString();

        if (!lic || lic.revoked) {
          appendLog(db, {
            type: 'VERIFY_REJECTED',
            licenseKey: maskKey(licenseKey),
            reason: 'invalid_or_revoked',
            deviceHash: deviceHash.slice(0, 12)
          });
          saveDb(db);
          return sendJson(res, 200, {
            valid: false,
            plan: null,
            expiresAt: null,
            token: null,
            reason: 'invalid_or_revoked'
          });
        }

        const plan = String(lic.plan || 'recurring').toLowerCase() === 'lifetime' ? 'lifetime' : 'recurring';
        if (plan === 'recurring') {
          const expMs = lic.expiresAt ? Date.parse(lic.expiresAt) : NaN;
          if (!Number.isFinite(expMs) || expMs <= nowMs) {
            appendLog(db, {
              type: 'VERIFY_REJECTED',
              licenseKey: maskKey(lic.licenseKey),
              plan,
              reason: 'expired',
              deviceHash: deviceHash.slice(0, 12)
            });
            saveDb(db);
            return sendJson(res, 200, {
              valid: false,
              plan,
              expiresAt: lic.expiresAt || null,
              token: null,
              reason: 'expired'
            });
          }
        }

        lic.devices = Array.isArray(lic.devices) ? lic.devices : [];
        const maxDevices = Math.max(1, Number(lic.maxDevices || 1));
        const existingIdx = findDeviceIndex(lic.devices, deviceHash);

        if (existingIdx === -1) {
          if (lic.devices.length >= maxDevices) {
            appendLog(db, {
              type: 'VERIFY_REJECTED',
              licenseKey: maskKey(lic.licenseKey),
              plan,
              reason: 'device_limit_reached',
              deviceHash: deviceHash.slice(0, 12)
            });
            saveDb(db);
            return sendJson(res, 200, {
              valid: false,
              plan,
              expiresAt: plan === 'lifetime' ? null : (lic.expiresAt || null),
              token: null,
              reason: 'device_limit_reached'
            });
          }
          lic.devices.push({ hash: deviceHash, firstSeenAt: nowIso, lastSeenAt: nowIso });
        } else {
          const prev = normalizeDeviceEntry(lic.devices[existingIdx]);
          lic.devices[existingIdx] = {
            hash: deviceHash,
            firstSeenAt: prev?.firstSeenAt || nowIso,
            lastSeenAt: nowIso
          };
        }

        lic.lastVerifiedAt = nowIso;
        lic.updatedAt = nowIso;
        appendLog(db, {
          type: 'VERIFY_OK',
          licenseKey: maskKey(lic.licenseKey),
          plan,
          deviceHash: deviceHash.slice(0, 12)
        });
        saveDb(db);

        const expiresAt = plan === 'lifetime' ? null : (lic.expiresAt || null);
        const token = signLicenseToken({
          plan,
          expiresAt,
          deviceHash,
          nonce,
          licenseKey: lic.licenseKey,
          nowMs
        });

        return sendJson(res, 200, {
          valid: true,
          plan,
          expiresAt,
          token,
          reason: null
        });
      }

      // --- Self-Service Device Deactivation ---
      if (req.method === 'POST' && pathname === '/v1/licenses/deactivate') {
        const body = await readJsonBody(req);
        const licenseKey = normalizeLicenseKey(body.licenseKey);
        const deviceHash = String(body.deviceHash || '').trim().toLowerCase();
        if (!licenseKey || deviceHash.length < 16) {
          return sendJson(res, 400, { ok: false, error: 'licenseKey and deviceHash are required' });
        }
        const db = loadDb();
        const lic = findLicense(db, licenseKey);
        if (!lic) return sendJson(res, 404, { ok: false, error: 'License not found' });
        lic.devices = Array.isArray(lic.devices) ? lic.devices : [];
        const before = lic.devices.length;
        lic.devices = lic.devices.filter((d) => {
          const norm = normalizeDeviceEntry(d);
          return norm && norm.hash !== deviceHash;
        });
        if (lic.devices.length !== before) {
          lic.updatedAt = new Date().toISOString();
          appendLog(db, {
            type: 'DEVICE_DEACTIVATED',
            licenseKey: maskKey(lic.licenseKey),
            deviceHash: deviceHash.slice(0, 12)
          });
          saveDb(db);
        }
        return sendJson(res, 200, { ok: true, devicesCount: lic.devices.length });
      }

      // --- Protected Admin REST API ---
      if (pathname.startsWith('/v1/admin/')) {
        const body = req.method === 'POST' ? await readJsonBody(req) : null;
        if (!isAuthorized(extractAdminKey(req, url, body))) {
          return sendJson(res, 401, { ok: false, error: 'Unauthorized. Provide a valid ADMIN_KEY.' });
        }

        const db = loadDb();
        const nowMs = Date.now();

        if (req.method === 'GET' && pathname === '/v1/admin/stats') {
          const serialized = db.licenses.map((l) => serializeLicense(l, nowMs));
          const stats = {
            totalLicenses: serialized.length,
            activeLicenses: serialized.filter((l) => l.status === 'active').length,
            lifetimeLicenses: serialized.filter((l) => l.plan === 'lifetime' && l.status === 'active').length,
            recurringLicenses: serialized.filter((l) => l.plan === 'recurring' && l.status === 'active').length,
            expiredLicenses: serialized.filter((l) => l.status === 'expired').length,
            revokedLicenses: serialized.filter((l) => l.status === 'revoked').length,
            boundDevices: serialized.reduce((sum, l) => sum + l.devicesCount, 0),
            totalOrders: db.orders.length,
            pendingOrders: db.orders.filter((o) =>
              ['PENDING_PAYMENT', 'AWAITING_VERIFICATION', 'CONFIRMED_FOR_PAYMENT'].includes(String(o.status || '').toUpperCase())
            ).length,
            ownerEmail: OWNER_EMAIL,
            serverTime: new Date(nowMs).toISOString()
          };
          return sendJson(res, 200, { ok: true, stats });
        }

        if (req.method === 'GET' && pathname === '/v1/admin/licenses') {
          const search = String(url.searchParams.get('q') || '').trim().toLowerCase();
          const statusFilter = String(url.searchParams.get('status') || '').trim().toLowerCase();
          let list = db.licenses.map((l) => serializeLicense(l, nowMs)).reverse();
          if (statusFilter && statusFilter !== 'all') {
            list = list.filter((l) => l.status === statusFilter);
          }
          if (search) {
            list = list.filter((l) =>
              [l.licenseKey, l.buyerName, l.buyerPhone, l.buyerEmail, l.orderRef, l.notes]
                .some((field) => String(field || '').toLowerCase().includes(search))
            );
          }
          return sendJson(res, 200, { ok: true, licenses: list });
        }

        if (req.method === 'POST' && pathname === '/v1/admin/licenses') {
          const created = createLicenseRecord(db, body);
          saveDb(db);
          return sendJson(res, 201, { ok: true, license: serializeLicense(created, nowMs) });
        }

        const actionMatch = pathname.match(/^\/v1\/admin\/licenses\/([^/]+)(?:\/(renew|revoke|reset-devices))?$/);
        if (actionMatch) {
          const rawParamKey = decodeURIComponent(actionMatch[1]);
          const subAction = actionMatch[2] || '';
          const lic = findLicense(db, rawParamKey);
          if (!lic) return sendJson(res, 404, { ok: false, error: 'License not found' });

          if (req.method === 'DELETE' && !subAction) {
            db.licenses = db.licenses.filter((l) => compactKey(l.licenseKey) !== compactKey(lic.licenseKey));
            appendLog(db, {
              type: 'LICENSE_DELETED',
              licenseKey: maskKey(lic.licenseKey),
              detail: lic.buyerName || ''
            });
            saveDb(db);
            return sendJson(res, 200, { ok: true, deleted: lic.licenseKey });
          }

          if (req.method === 'POST' && subAction === 'renew') {
            const newPlan = body.plan ? String(body.plan).trim().toLowerCase() : lic.plan;
            if (newPlan === 'lifetime') {
              lic.plan = 'lifetime';
              lic.expiresAt = null;
            } else {
              const durationDays = Math.max(1, Math.min(3650, Math.floor(Number(body.durationDays || 30))));
              const currentExpMs = lic.expiresAt ? Date.parse(lic.expiresAt) : 0;
              const baseMs = Number.isFinite(currentExpMs) && currentExpMs > nowMs ? currentExpMs : nowMs;
              lic.plan = 'recurring';
              lic.expiresAt = new Date(baseMs + durationDays * DAY_MS).toISOString();
            }
            lic.revoked = false;
            lic.updatedAt = new Date(nowMs).toISOString();
            appendLog(db, {
              type: 'LICENSE_RENEWED',
              licenseKey: maskKey(lic.licenseKey),
              plan: lic.plan,
              detail: lic.expiresAt ? `Extended to ${lic.expiresAt.slice(0, 10)}` : 'Upgraded to lifetime'
            });
            saveDb(db);
            return sendJson(res, 200, { ok: true, license: serializeLicense(lic, nowMs) });
          }

          if (req.method === 'POST' && subAction === 'revoke') {
            const revoked = body.revoked !== undefined ? Boolean(body.revoked) : !lic.revoked;
            lic.revoked = revoked;
            lic.updatedAt = new Date(nowMs).toISOString();
            appendLog(db, {
              type: revoked ? 'LICENSE_REVOKED' : 'LICENSE_RESTORED',
              licenseKey: maskKey(lic.licenseKey),
              plan: lic.plan
            });
            saveDb(db);
            return sendJson(res, 200, { ok: true, license: serializeLicense(lic, nowMs) });
          }

          if (req.method === 'POST' && subAction === 'reset-devices') {
            const targetHash = String(body.deviceHash || '').trim().toLowerCase();
            lic.devices = Array.isArray(lic.devices) ? lic.devices : [];
            if (targetHash) {
              lic.devices = lic.devices.filter((d) => {
                const norm = normalizeDeviceEntry(d);
                return norm && norm.hash !== targetHash;
              });
            } else {
              lic.devices = [];
            }
            lic.updatedAt = new Date(nowMs).toISOString();
            appendLog(db, {
              type: 'DEVICES_RESET',
              licenseKey: maskKey(lic.licenseKey),
              detail: targetHash ? `Removed ${targetHash.slice(0, 12)}` : 'Cleared all bound devices'
            });
            saveDb(db);
            return sendJson(res, 200, { ok: true, license: serializeLicense(lic, nowMs) });
          }
        }

        if (req.method === 'GET' && pathname === '/v1/admin/orders') {
          return sendJson(res, 200, { ok: true, orders: db.orders.slice().reverse() });
        }

        if (req.method === 'GET' && pathname === '/v1/admin/logs') {
          return sendJson(res, 200, { ok: true, logs: db.logs.slice().reverse() });
        }

        if (req.method === 'GET' && pathname === '/v1/admin/backup') {
          applySecurityHeaders(res);
          const filename = `medicare-license-backup-${new Date(nowMs).toISOString().slice(0, 10)}.json`;
          res.writeHead(200, {
            'Content-Type': 'application/json; charset=utf-8',
            'Content-Disposition': `attachment; filename="${filename}"`,
            'Cache-Control': 'no-store'
          });
          res.end(JSON.stringify(db, null, 2));
          return;
        }

        return sendJson(res, 404, { ok: false, error: 'Admin endpoint not found' });
      }

      // --- Legacy POST Actions (SelfHostedBackendClient Compatibility) ---
      if (req.method === 'POST' && pathname === '/') {
        const body = await readJsonBody(req);
        const postAction = String(body.action || action || '').trim().toLowerCase();
        const db = loadDb();

        if (postAction === 'ping') {
          return sendJson(res, 200, {
            ok: true,
            host: 'MediCare Pro Self-Hosted Server',
            ownerEmail: OWNER_EMAIL,
            orderCount: db.orders.length,
            licenseCount: db.licenses.length,
            adminKeyConfigured: ADMIN_KEY.length >= 8,
            serverTimeMs: Date.now()
          });
        }

        if (postAction === 'create_order') {
          const order = body.order || {};
          const orderRef = String(order.orderRef || '').trim();
          const exactPaise = Number(order.exactAmountPaise || 0);
          if (!orderRef || orderRef.length > 128) {
            return sendJson(res, 400, { ok: false, error: 'Invalid orderRef' });
          }
          if (!Number.isFinite(exactPaise) || exactPaise < 100) {
            return sendJson(res, 400, { ok: false, error: 'Invalid exactAmountPaise' });
          }
          const existing = db.orders.find((o) => o.orderRef === orderRef);
          if (existing) {
            if (typeof order.utrReference === 'string' && order.utrReference.trim()) {
              existing.utrReference = order.utrReference.trim();
              existing.status = 'AWAITING_VERIFICATION';
              existing.updatedAt = Date.now();
              saveDb(db);
            }
            return sendJson(res, 200, { ok: true, orderRef, duplicate: true });
          }
          const now = Date.now();
          db.orders.push({
            ...order,
            orderRef,
            status: 'PENDING_PAYMENT',
            currency: 'INR',
            exactAmountPaise: exactPaise,
            createdAt: Number(order.createdAt || now),
            updatedAt: now
          });
          appendLog(db, {
            type: 'ORDER_CREATED',
            detail: `${orderRef} (${order.planName || 'Plan'})`
          });
          saveDb(db);
          return sendJson(res, 200, { ok: true, orderRef });
        }

        if (postAction === 'update_order_status') {
          if (!isAuthorized(extractAdminKey(req, url, body))) {
            return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
          }
          const ref = String(body.orderRef || '').trim();
          const status = String(body.status || '').trim().toUpperCase();
          if (!ref || !ALLOWED_ORDER_STATUSES.has(status)) {
            return sendJson(res, 400, { ok: false, error: 'Invalid orderRef or status' });
          }
          const found = db.orders.find((o) => o.orderRef === ref);
          if (!found) return sendJson(res, 404, { ok: false, error: 'Order not found' });
          found.status = status;
          if (typeof body.notes === 'string') found.notes = body.notes;
          found.updatedAt = Date.now();
          saveDb(db);
          return sendJson(res, 200, { ok: true, orderRef: ref, status });
        }

        if (postAction === 'issue_code') {
          if (!isAuthorized(extractAdminKey(req, url, body))) {
            return sendJson(res, 401, { ok: false, error: 'Unauthorized' });
          }
          const codeHash = String(body.codeHash || '').trim().toLowerCase();
          if (!/^[a-f0-9]{64}$/.test(codeHash)) {
            return sendJson(res, 400, { ok: false, error: 'Invalid SHA-256 codeHash' });
          }
          if (db.codes.some((c) => c.codeHash === codeHash)) {
            return sendJson(res, 200, { ok: true, codeHash, duplicate: true });
          }
          db.codes.push({
            codeHash,
            orderRef: String(body.orderRef || ''),
            planName: String(body.planName || ''),
            durationDays: Number(body.durationDays || 30),
            isLifetime: Boolean(body.isLifetime),
            amountPaise: Number(body.amountPaise || 0),
            maskedCode: String(body.maskedCode || ''),
            status: 'ISSUED',
            issuedBy: String(body.issuedBy || 'Owner'),
            issuedAt: Date.now(),
            redeemedByDeviceId: '',
            redeemedByEmail: '',
            redeemedAt: 0
          });
          saveDb(db);
          return sendJson(res, 200, { ok: true, codeHash });
        }

        if (postAction === 'verify_and_consume_code') {
          const hash = String(body.codeHash || '').trim().toLowerCase();
          if (!/^[a-f0-9]{64}$/.test(hash)) {
            return sendJson(res, 400, { ok: false, error: 'Invalid code hash' });
          }
          const found = db.codes.find((c) => c.codeHash === hash);
          if (!found) return sendJson(res, 404, { ok: false, error: 'Code not found' });
          if (String(found.status || '').toUpperCase() !== 'ISSUED') {
            return sendJson(res, 409, { ok: false, error: 'Code already used or revoked' });
          }
          found.status = 'REDEEMED';
          found.redeemedByDeviceId = String(body.deviceId || '');
          found.redeemedByEmail = String(body.email || '');
          found.redeemedAt = Date.now();
          saveDb(db);
          return sendJson(res, 200, { ok: true, code: found });
        }

        return sendJson(res, 400, { ok: false, error: `Unknown action: ${postAction}` });
      }

      return sendJson(res, 404, { ok: false, error: 'Not found' });
    } catch (err) {
      const code = Number(err && err.statusCode) || 500;
      return sendJson(res, code, { ok: false, error: err.message || 'Internal server error' });
    }
  });
}

if (require.main === module) {
  const server = createServer();
  server.listen(PORT, HOST, () => {
    console.log(`MediCare Pro Self-Hosted Server listening on http://${HOST}:${PORT}`);
  });
  const shutdown = () => {
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(1), 5000).unref();
  };
  process.on('SIGTERM', shutdown);
  process.on('SIGINT', shutdown);
}

module.exports = {
  createServer,
  normalizeLicenseKey,
  generateLicenseKey,
  signLicenseToken
};
