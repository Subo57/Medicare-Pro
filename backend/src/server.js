const express = require('express');
const helmet = require('helmet');
const cors = require('cors');
require('dotenv').config();

const { verifyFirebaseAuth, requireOrgMembership, requireRoles } = require('./middleware/auth');
const db = require('./db');
const admin = require('firebase-admin');
const { getFirestore, FieldValue } = require('firebase-admin/firestore');
const {
  ALLOWED_ACCESS_MODES,
  generateDirectLicenseKey,
  issueSignedLicenseToken,
  validateDirectLicenseRecord,
  normalizeEmail
} = require('./licenseValidator');

const app = express();
app.use(helmet());
app.use(express.json({ limit: '1mb' }));

const allowedOrigins = (process.env.ALLOWED_ORIGINS || '').split(',').map((s) => s.trim()).filter(Boolean);
app.use(cors({
  origin: (origin, cb) => {
    if (!origin || allowedOrigins.includes(origin)) return cb(null, true);
    return cb(new Error('CORS blocked'));
  }
}));

app.get('/health', (_req, res) => res.json({ status: 'ok', service: 'medicare-pro-stage7' }));

// All API routes require verified Firebase ID token
app.use('/api/v1', verifyFirebaseAuth);

// List organizations user belongs to (never trusts client-supplied owner/org IDs)
app.get('/api/v1/organizations', async (req, res, next) => {
  try {
    const result = await db.query(
      `SELECT o.* FROM organizations o
       JOIN org_members m ON m.org_id = o.id
       WHERE m.user_uid = $1 AND m.is_active = TRUE
       ORDER BY o.created_at ASC`,
      [req.user.uid]
    );
    res.json({ organizations: result.rows });
  } catch (err) {
    next(err);
  }
});

// List branches within verified organization
app.get('/api/v1/orgs/:orgId/branches', requireOrgMembership, async (req, res, next) => {
  try {
    const params = [req.orgId];
    let sql = 'SELECT * FROM branches WHERE org_id = $1';
    if (!req.member.all_branches) {
      sql += ' AND id = ANY($2::uuid[])';
      params.push(req.member.assigned_branch_ids || []);
    }
    sql += ' ORDER BY is_primary DESC, branch_name ASC';
    const result = await db.query(sql, params);
    res.json({ branches: result.rows });
  } catch (err) {
    next(err);
  }
});

// Create branch (OWNER only, prevents duplicate branch_code per org)
app.post('/api/v1/orgs/:orgId/branches', requireOrgMembership, requireRoles(['OWNER']), async (req, res, next) => {
  try {
    const code = String(req.body.branchCode || '').trim().toUpperCase();
    const name = String(req.body.branchName || '').trim();
    if (!/^[A-Z0-9_-]{2,20}$/.test(code) || name.length < 2) {
      return res.status(400).json({ error: 'Invalid branchCode or branchName' });
    }
    const prefix = String(req.body.invoicePrefix || `MCP-${code}-`).trim();
    const inserted = await db.query(
      `INSERT INTO branches (org_id, branch_code, branch_name, address, city, state_name, pincode, contact_number, email, gstin, manager_name, operating_hours, invoice_prefix)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13)
       RETURNING *`,
      [
        req.orgId, code, name,
        String(req.body.address || ''), String(req.body.city || ''),
        String(req.body.stateName || 'Maharashtra'), String(req.body.pincode || ''),
        String(req.body.contactNumber || ''), String(req.body.email || ''),
        String(req.body.gstin || ''), String(req.body.managerName || ''),
        String(req.body.operatingHours || '09:00 AM - 10:00 PM'), prefix
      ]
    );
    await db.query(
      `INSERT INTO audit_logs (org_id, branch_code, actor_uid, actor_role, module, action, summary)
       VALUES ($1,$2,$3,$4,'BRANCH','BRANCH_CREATED',$5)`,
      [req.orgId, code, req.user.uid, req.member.role, `Created branch ${name} (${code})`]
    );
    res.status(201).json({ branch: inserted.rows[0] });
  } catch (err) {
    if (err.code === '23505') return res.status(409).json({ error: 'Branch code already exists in this organization.' });
    next(err);
  }
});

// Idempotent push with optimistic version conflict detection (never silently overwrites)
app.post('/api/v1/orgs/:orgId/sync/push', requireOrgMembership, async (req, res, next) => {
  try {
    const records = Array.isArray(req.body.records) ? req.body.records.slice(0, 100) : [];
    const results = [];
    for (const r of records) {
      const entityType = String(r.entityType || '');
      const entityKey = String(r.entityKey || '');
      const idempotencyKey = String(r.idempotencyKey || '');
      const payloadHash = String(r.payloadHash || '');
      const clientVersion = Number(r.clientVersion || 1);
      if (!entityType || !entityKey || !idempotencyKey || payloadHash.length !== 64) {
        results.push({ idempotencyKey, status: 'REJECTED', reason: 'Invalid payload fields' });
        continue;
      }
      const existing = await db.query(
        'SELECT * FROM sync_records WHERE org_id = $1 AND entity_type = $2 AND entity_key = $3',
        [req.orgId, entityType, entityKey]
      );
      if (existing.rows.length === 0) {
        await db.query(
          `INSERT INTO sync_records (org_id, entity_type, entity_key, idempotency_key, device_id, operation, payload_json, payload_hash, client_version, updated_by_uid)
           VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10)
           ON CONFLICT (idempotency_key) DO NOTHING`,
          [req.orgId, entityType, entityKey, idempotencyKey, String(r.deviceId || 'unknown'), String(r.operation || 'CREATE'), r.payload || {}, payloadHash, clientVersion, req.user.uid]
        );
        results.push({ idempotencyKey, status: 'SYNCED' });
      } else {
        const cur = existing.rows[0];
        if (cur.idempotency_key === idempotencyKey || cur.payload_hash === payloadHash) {
          results.push({ idempotencyKey, status: 'SYNCED_IDEMPOTENT' });
        } else if (cur.client_version >= clientVersion) {
          await db.query(
            `INSERT INTO sync_conflicts (org_id, entity_type, entity_key, local_version, cloud_version, local_payload, cloud_payload)
             VALUES ($1,$2,$3,$4,$5,$6,$7)`,
            [req.orgId, entityType, entityKey, clientVersion, cur.client_version, r.payload || {}, cur.payload_json]
          );
          results.push({ idempotencyKey, status: 'CONFLICT', cloudVersion: cur.client_version });
        } else {
          await db.query(
            `UPDATE sync_records
             SET idempotency_key = $1, payload_json = $2, payload_hash = $3, client_version = $4, updated_by_uid = $5, updated_at = NOW()
             WHERE id = $6`,
            [idempotencyKey, r.payload || {}, payloadHash, clientVersion, req.user.uid, cur.id]
          );
          results.push({ idempotencyKey, status: 'UPDATED' });
        }
      }
    }
    res.json({ results });
  } catch (err) {
    next(err);
  }
});

// Pull delta changes since checkpoint
app.get('/api/v1/orgs/:orgId/sync/pull', requireOrgMembership, async (req, res, next) => {
  try {
    const sinceIso = req.query.since ? new Date(String(req.query.since)).toISOString() : new Date(0).toISOString();
    const result = await db.query(
      `SELECT entity_type, entity_key, idempotency_key, operation, payload_json, payload_hash, client_version, updated_at
       FROM sync_records
       WHERE org_id = $1 AND updated_at > $2
       ORDER BY updated_at ASC LIMIT 250`,
      [req.orgId, sinceIso]
    );
    res.json({ records: result.rows, checkpoint: new Date().toISOString() });
  } catch (err) {
    next(err);
  }
});

// Read-only append-only audit log view (OWNER / ACCOUNTANT)
app.get('/api/v1/orgs/:orgId/audit-logs', requireOrgMembership, requireRoles(['OWNER', 'ACCOUNTANT']), async (req, res, next) => {
  try {
    const result = await db.query(
      'SELECT * FROM audit_logs WHERE org_id = $1 ORDER BY created_at DESC LIMIT 200',
      [req.orgId]
    );
    res.json({ logs: result.rows });
  } catch (err) {
    next(err);
  }
});

// =========================================================================
// Custom Billing Config, Dynamic UPI QR, Immutable Orders & 18-Digit Codes
// =========================================================================
const crypto = require('crypto');
const BILLING_ADMIN_EMAIL = (process.env.BILLING_ADMIN_EMAIL || 'subhashalase7@gmail.com').toLowerCase();

function requireBillingAdmin(req, res, next) {
  const email = String(req.user?.email || '').toLowerCase();
  if (!req.user?.email_verified || email !== BILLING_ADMIN_EMAIL) {
    return res.status(403).json({ error: 'Billing admin privileges required.' });
  }
  return next();
}

function hashUnlockCode(digits) {
  return crypto.createHash('sha256').update(`medicare_pro_unlock_v1:${digits}`).digest('hex');
}

function generate18DigitCode() {
  let out = String(crypto.randomInt(1, 10));
  for (let i = 1; i < 18; i++) out += String(crypto.randomInt(0, 10));
  return out;
}

function computePlanPricePaise(plan, config) {
  const floor = Math.max(100, Number(config.min_amount_paise || 100));
  const base = Number(plan.base_price_paise || 0);
  let exact = base;
  if (config.promo_enabled || plan.is_promo_active) {
    if (plan.is_promo_active && plan.promo_price_paise && Number(plan.promo_price_paise) < base) {
      exact = Math.max(floor, Number(plan.promo_price_paise));
    } else if (Number(plan.discount_percent || 0) > 0) {
      exact = Math.max(floor, Math.round(base * (1 - Number(plan.discount_percent) / 100)));
    } else if (Number(plan.discount_amt_paise || 0) > 0) {
      exact = Math.max(floor, base - Number(plan.discount_amt_paise));
    }
  }
  return { originalPaise: base, discountPaise: Math.max(0, base - exact), exactPaise: exact };
}

function buildUpiUri(upiId, payeeName, amountPaise, orderRef, note) {
  const am = (Number(amountPaise) / 100).toFixed(2);
  const enc = (s) => encodeURIComponent(String(s));
  return `upi://pay?pa=${enc(upiId)}&pn=${enc(payeeName)}&am=${am}&cu=INR&tr=${enc(orderRef)}&tn=${enc(String(note).slice(0, 60))}`;
}

app.get('/api/v1/billing/config', async (_req, res, next) => {
  try {
    const cfg = await db.query('SELECT * FROM billing_config WHERE id = 1');
    const plans = await db.query('SELECT * FROM subscription_plans WHERE is_enabled = TRUE ORDER BY sort_order ASC');
    res.json({ config: cfg.rows[0] || null, plans: plans.rows });
  } catch (err) {
    next(err);
  }
});

app.put('/api/v1/billing/config', requireBillingAdmin, async (req, res, next) => {
  try {
    const upiId = String(req.body.upiId || '').trim();
    const payeeName = String(req.body.payeeName || '').trim();
    const minPaise = Math.max(100, Number(req.body.minAmountPaise || 100));
    if (!/^[a-zA-Z0-9._\-]{2,256}@[a-zA-Z]{2,64}$/.test(upiId) || payeeName.length < 2) {
      return res.status(400).json({ error: 'Valid UPI ID and business/payee name are required.' });
    }
    const updated = await db.query(
      `UPDATE billing_config
       SET upi_id=$1, payee_name=$2, contact_phone=$3, min_amount_paise=$4,
           lifetime_enabled=$5, recurring_enabled=$6, auto_renew_reminders=$7,
           promo_enabled=$8, free_trial_enabled=$9, free_trial_days=$10,
           reminder_days_before=$11, app_lock_enabled=$12,
           config_version=config_version+1, updated_by_uid=$13, updated_at=NOW()
       WHERE id=1 RETURNING *`,
      [
        upiId, payeeName, String(req.body.contactPhone || ''), minPaise,
        Boolean(req.body.lifetimeEnabled), Boolean(req.body.recurringEnabled),
        Boolean(req.body.autoRenewRemindersEnabled), Boolean(req.body.promoEnabled),
        Boolean(req.body.freeTrialEnabled), Math.min(90, Math.max(0, Number(req.body.freeTrialDays || 0))),
        Math.min(60, Math.max(1, Number(req.body.reminderDaysBefore || 7))),
        req.body.appLockEnabled !== false, req.user.uid
      ]
    );
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, new_value_summary)
       VALUES ('CONFIG_UPDATED', $1, 'OWNER', $2, $3)`,
      [req.user.uid, `CONFIG-v${updated.rows[0].config_version}`, `UPI=${upiId}; Payee=${payeeName}`]
    );
    res.json({ config: updated.rows[0] });
  } catch (err) {
    next(err);
  }
});

// Create order — ALWAYS ignores any client-submitted price and computes exact INR amount server-side!
app.post('/api/v1/billing/orders', async (req, res, next) => {
  try {
    const planCode = String(req.body.planCode || '').trim().toUpperCase();
    const cfgRes = await db.query('SELECT * FROM billing_config WHERE id = 1');
    const cfg = cfgRes.rows[0];
    if (!cfg) return res.status(503).json({ error: 'Billing config not initialized.' });
    const planRes = await db.query('SELECT * FROM subscription_plans WHERE plan_code = $1', [planCode]);
    const plan = planRes.rows[0];
    if (!plan || !plan.is_enabled) return res.status(400).json({ error: 'Selected plan is unavailable.' });
    if (plan.is_lifetime && !cfg.lifetime_enabled) return res.status(400).json({ error: 'Lifetime plan is disabled.' });

    const { originalPaise, discountPaise, exactPaise } = computePlanPricePaise(plan, cfg);
    if (exactPaise < Math.max(100, Number(cfg.min_amount_paise))) {
      return res.status(400).json({ error: 'Computed payment amount is below UPI minimum (Rs 1).' });
    }
    const orderRef = `MCP-${String(Date.now()).slice(-6)}-${crypto.randomInt(1000, 10000)}`;
    const upiUri = buildUpiUri(cfg.upi_id, cfg.payee_name, exactPaise, orderRef, `MediCare Pro ${plan.name} ${orderRef}`);
    const inserted = await db.query(
      `INSERT INTO subscription_orders
       (order_ref, plan_code, plan_name, duration_days, is_lifetime, original_amount_paise, applied_discount_paise, exact_amount_paise, currency, upi_id_snapshot, payee_name_snapshot, upi_uri_snapshot, customer_uid, customer_name, customer_phone, customer_device_id, auto_renew_enabled)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,'INR',$9,$10,$11,$12,$13,$14,$15,$16)
       RETURNING *`,
      [
        orderRef, plan.plan_code, plan.name, plan.duration_days, plan.is_lifetime,
        originalPaise, discountPaise, exactPaise, cfg.upi_id, cfg.payee_name, upiUri,
        req.user.uid, String(req.body.customerName || ''), String(req.body.customerPhone || ''),
        String(req.body.deviceId || ''), Boolean(cfg.recurring_enabled && plan.is_recurring && req.body.autoRenewEnabled)
      ]
    );
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, new_value_summary)
       VALUES ('ORDER_CREATED', $1, 'CUSTOMER', $2, $3)`,
      [req.user.uid, orderRef, `${plan.name} exact=${exactPaise}p UPI=${cfg.upi_id}`]
    );
    res.status(201).json({ order: inserted.rows[0] });
  } catch (err) {
    next(err);
  }
});

// Admin approve order & issue unique 18-digit unlock code (stored SHA-256 hashed)
app.post('/api/v1/billing/orders/:orderRef/approve', requireBillingAdmin, async (req, res, next) => {
  try {
    const orderRef = String(req.params.orderRef || '').trim();
    const orderRes = await db.query('SELECT * FROM subscription_orders WHERE order_ref = $1', [orderRef]);
    const order = orderRes.rows[0];
    if (!order) return res.status(404).json({ error: 'Order not found.' });
    if (order.status === 'REJECTED' || order.status === 'CANCELLED') {
      return res.status(400).json({ error: 'Cannot approve rejected/cancelled order.' });
    }
    const rawCode = generate18DigitCode();
    const codeHash = hashUnlockCode(rawCode);
    const formatted = rawCode.match(/.{1,6}/g).join('-');
    const masked = `••••••-••••••-••${rawCode.slice(-4)}`;

    await db.query(
      `INSERT INTO activation_codes (order_id, order_ref, code_hash, masked_code, plan_name, duration_days, is_lifetime, amount_paise, issued_by_uid)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)`,
      [order.id, order.order_ref, codeHash, masked, order.plan_name, order.duration_days, order.is_lifetime, order.exact_amount_paise, req.user.uid]
    );
    await db.query("UPDATE subscription_orders SET status='APPROVED', updated_at=NOW() WHERE id=$1", [order.id]);
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, new_value_summary)
       VALUES ('PAYMENT_APPROVED_CODE_ISSUED', $1, 'OWNER', $2, $3)`,
      [req.user.uid, order.order_ref, `Amount=${order.exact_amount_paise}p Code=${masked}`]
    );
    res.json({ orderRef: order.order_ref, unlockCode: formatted, maskedCode: masked });
  } catch (err) {
    next(err);
  }
});

// Single-use 18-digit unlock code redemption bound to deviceId
app.post('/api/v1/billing/activate', async (req, res, next) => {
  try {
    const digits = String(req.body.code || '').replace(/\D/g, '');
    const deviceId = String(req.body.deviceId || '').trim();
    if (digits.length !== 18 || deviceId.length < 3) {
      return res.status(400).json({ error: 'Valid 18-digit code and deviceId are required.' });
    }
    const codeHash = hashUnlockCode(digits);
    const upd = await db.query(
      `UPDATE activation_codes
       SET status='REDEEMED', redeemed_by_device_id=$1, redeemed_at=NOW()
       WHERE code_hash=$2 AND status='ISSUED'
       RETURNING *`,
      [deviceId, codeHash]
    );
    if (upd.rows.length === 0) {
      return res.status(400).json({ error: 'Invalid, revoked, or already-used 18-digit unlock code.' });
    }
    const code = upd.rows[0];
    await db.query("UPDATE subscription_orders SET status='UNLOCKED', updated_at=NOW() WHERE id=$1", [code.order_id]);
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, new_value_summary)
       VALUES ('APP_UNLOCKED', $1, 'CUSTOMER', $2, $3)`,
      [req.user.uid, code.order_ref, `Plan=${code.plan_name} Code=${code.masked_code} Device=${deviceId}`]
    );
    res.json({ unlocked: true, planName: code.plan_name, durationDays: code.duration_days, isLifetime: code.is_lifetime, orderRef: code.order_ref });
  } catch (err) {
    next(err);
  }
});

app.get('/api/v1/billing/audit-logs', requireBillingAdmin, async (_req, res, next) => {
  try {
    const logs = await db.query('SELECT * FROM billing_audit_logs ORDER BY created_at DESC LIMIT 200');
    res.json({ logs: logs.rows });
  } catch (err) {
    next(err);
  }
});

// =========================================================================
// Direct Recurring & Lifetime License Key / HMAC Token Issuance & Validation
// =========================================================================
function getFirestoreAdminDb() {
  if (!admin.apps.length) return null;
  const databaseId = process.env.FIRESTORE_DATABASE_ID || 'ai-studio-android-medicare-86684102-78e0-47ca-aff2-9c289a891c97';
  try {
    return getFirestore(admin.app(), databaseId);
  } catch {
    return getFirestore();
  }
}

async function mirrorLicenseToFirestore(row, isNew = false) {
  const fsDb = getFirestoreAdminDb();
  if (!fsDb) return;
  const docRef = fsDb.collection('license_entitlements').doc(row.license_key);
  const payload = {
    licenseKey: row.license_key,
    licenseType: row.license_type,
    accessMode: row.access_mode,
    planCode: row.plan_code,
    planName: row.plan_name,
    durationDays: Number(row.duration_days || 0),
    billingCycleCount: Number(row.billing_cycle_count || 1),
    buyerEmail: normalizeEmail(row.buyer_email),
    buyerName: String(row.buyer_name || ''),
    buyerPhone: String(row.buyer_phone || ''),
    ownerUid: String(row.owner_uid || ''),
    boundDeviceId: String(row.bound_device_id || ''),
    licenseToken: row.license_token,
    tokenHash: row.token_hash,
    isLifetime: Boolean(row.is_lifetime),
    activatedAtMillis: Number(row.activated_at_ms),
    expiresAtMillis: Number(row.expires_at_ms || 0),
    issuedByUid: row.issued_by_uid,
    notes: String(row.notes || ''),
    updatedAt: FieldValue.serverTimestamp()
  };
  if (isNew) {
    payload.createdAt = FieldValue.serverTimestamp();
  }
  await docRef.set(payload, { merge: true });
}

// Admin-only: manually activate Lifetime or Recurring direct license + signed token
app.post('/api/v1/billing/licenses/issue', requireBillingAdmin, async (req, res, next) => {
  try {
    const secret = process.env.LICENSE_TOKEN_SECRET || '';
    if (secret.trim().length < 16) {
      return res.status(503).json({ error: 'LICENSE_TOKEN_SECRET is not configured on server.' });
    }
    const buyerEmail = normalizeEmail(req.body.buyerEmail);
    if (!buyerEmail || !buyerEmail.includes('@')) {
      return res.status(400).json({ error: 'Valid buyerEmail is required.' });
    }

    const isLifetime = Boolean(req.body.isLifetime);
    const licenseType = isLifetime ? 'LIFETIME' : 'RECURRING';
    const accessMode = String(req.body.accessMode || 'FULL_ACCESS').trim().toUpperCase();
    if (!ALLOWED_ACCESS_MODES.has(accessMode) || accessMode === 'REVOKED') {
      return res.status(400).json({ error: 'Initial accessMode must be FULL_ACCESS or READ_ONLY.' });
    }

    const durationDays = isLifetime ? 0 : Math.min(36500, Math.max(1, Number(req.body.durationDays || 30)));
    const planCode = String(req.body.planCode || (isLifetime ? 'LIFETIME' : `DIRECT_${durationDays}D`)).trim().toUpperCase();
    const planName = String(req.body.planName || (isLifetime ? 'Direct Lifetime License' : `Direct Recurring (${durationDays} Days)`)).trim();
    const activatedAtMs = Date.now();
    const expiresAtMs = isLifetime ? 0 : activatedAtMs + durationDays * 86400000;
    const licenseKey = generateDirectLicenseKey();

    const { token, tokenHash } = issueSignedLicenseToken({
      licenseKey,
      licenseType,
      accessMode,
      planCode,
      buyerEmail,
      ownerUid: String(req.body.ownerUid || ''),
      boundDeviceId: String(req.body.boundDeviceId || ''),
      isLifetime,
      durationDays,
      billingCycleCount: 1,
      activatedAtMillis: activatedAtMs,
      expiresAtMillis: expiresAtMs
    }, secret);

    const inserted = await db.query(
      `INSERT INTO direct_licenses
       (license_key, license_type, access_mode, plan_code, plan_name, duration_days, billing_cycle_count,
        buyer_email, buyer_name, buyer_phone, owner_uid, bound_device_id, license_token, token_hash,
        is_lifetime, activated_at_ms, expires_at_ms, notes, issued_by_uid)
       VALUES ($1,$2,$3,$4,$5,$6,1,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,$18)
       RETURNING *`,
      [
        licenseKey, licenseType, accessMode, planCode, planName, durationDays,
        buyerEmail, String(req.body.buyerName || ''), String(req.body.buyerPhone || ''),
        String(req.body.ownerUid || ''), String(req.body.boundDeviceId || ''),
        token, tokenHash, isLifetime, activatedAtMs, expiresAtMs,
        String(req.body.notes || ''), req.user.uid
      ]
    );
    const row = inserted.rows[0];
    await mirrorLicenseToFirestore(row, true).catch((err) => console.warn('[DirectLicense] Firestore sync skipped:', err.message));
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, new_value_summary)
       VALUES ('DIRECT_LICENSE_ISSUED', $1, 'OWNER', $2, $3)`,
      [req.user.uid, licenseKey, `${licenseType} mode=${accessMode} buyer=${buyerEmail}`]
    );
    res.status(201).json({ license: row, licenseKey, licenseToken: token });
  } catch (err) {
    next(err);
  }
});

// Admin-only: toggle FULL_ACCESS / READ_ONLY / REVOKED or renew recurring cycle
app.patch('/api/v1/billing/licenses/:licenseKey/access-mode', requireBillingAdmin, async (req, res, next) => {
  try {
    const secret = process.env.LICENSE_TOKEN_SECRET || '';
    if (secret.trim().length < 16) {
      return res.status(503).json({ error: 'LICENSE_TOKEN_SECRET is not configured on server.' });
    }
    const licenseKey = String(req.params.licenseKey || '').trim().toUpperCase();
    const existingRes = await db.query('SELECT * FROM direct_licenses WHERE license_key = $1', [licenseKey]);
    if (existingRes.rows.length === 0) {
      return res.status(404).json({ error: 'Direct license not found.' });
    }
    const cur = existingRes.rows[0];
    const nextMode = req.body.accessMode ? String(req.body.accessMode).trim().toUpperCase() : cur.access_mode;
    if (!ALLOWED_ACCESS_MODES.has(nextMode)) {
      return res.status(400).json({ error: 'accessMode must be FULL_ACCESS, READ_ONLY, or REVOKED.' });
    }

    const renewDays = Number(req.body.renewDays || 0);
    let nextExpiresMs = Number(cur.expires_at_ms || 0);
    let nextCycleCount = Number(cur.billing_cycle_count || 1);
    if (!cur.is_lifetime && renewDays > 0) {
      const baseMs = Math.max(Date.now(), nextExpiresMs);
      nextExpiresMs = baseMs + renewDays * 86400000;
      nextCycleCount += 1;
    }

    const { token, tokenHash } = issueSignedLicenseToken({
      licenseKey: cur.license_key,
      licenseType: cur.license_type,
      accessMode: nextMode,
      planCode: cur.plan_code,
      buyerEmail: cur.buyer_email,
      ownerUid: cur.owner_uid,
      boundDeviceId: cur.bound_device_id,
      isLifetime: cur.is_lifetime,
      durationDays: cur.duration_days,
      billingCycleCount: nextCycleCount,
      activatedAtMillis: cur.activated_at_ms,
      expiresAtMillis: nextExpiresMs
    }, secret);

    const updated = await db.query(
      `UPDATE direct_licenses
       SET access_mode=$1, expires_at_ms=$2, billing_cycle_count=$3, license_token=$4, token_hash=$5, updated_at=NOW()
       WHERE license_key=$6 RETURNING *`,
      [nextMode, nextExpiresMs, nextCycleCount, token, tokenHash, licenseKey]
    );
    const row = updated.rows[0];
    await mirrorLicenseToFirestore(row, false).catch((err) => console.warn('[DirectLicense] Firestore sync skipped:', err.message));
    await db.query(
      `INSERT INTO billing_audit_logs (action, actor_uid, actor_role, target_ref, old_value_summary, new_value_summary)
       VALUES ('DIRECT_LICENSE_UPDATED', $1, 'OWNER', $2, $3, $4)`,
      [req.user.uid, licenseKey, `mode=${cur.access_mode} cycle=${cur.billing_cycle_count}`, `mode=${nextMode} cycle=${nextCycleCount}`]
    );
    res.json({ license: row, licenseToken: token });
  } catch (err) {
    next(err);
  }
});

// Signed-in user validation endpoint: verifies license key + HMAC token on reconnect / launch
app.post('/api/v1/billing/licenses/validate', async (req, res, next) => {
  try {
    const licenseKey = String(req.body.licenseKey || '').trim().toUpperCase();
    const licenseToken = String(req.body.licenseToken || '').trim();
    const deviceId = String(req.body.deviceId || '').trim();
    if (!licenseKey || !licenseToken) {
      return res.status(400).json({ valid: false, reason: 'MISSING_KEY_OR_TOKEN' });
    }
    const found = await db.query('SELECT * FROM direct_licenses WHERE license_key = $1 LIMIT 1', [licenseKey]);
    if (found.rows.length === 0) {
      return res.status(404).json({ valid: false, reason: 'LICENSE_NOT_FOUND' });
    }
    const verdict = validateDirectLicenseRecord(found.rows[0], {
      expectedLicenseKey: licenseKey,
      licenseToken,
      deviceId,
      callerUid: req.user.uid,
      callerEmail: req.user.email_verified ? req.user.email : '',
      secret: process.env.LICENSE_TOKEN_SECRET || ''
    });
    const status = verdict.valid ? 200 : 403;
    res.status(status).json(verdict);
  } catch (err) {
    next(err);
  }
});

// Signed-in buyer read-only entitlement lookup
app.get('/api/v1/billing/licenses/me', async (req, res, next) => {
  try {
    const email = req.user.email_verified ? normalizeEmail(req.user.email) : '';
    const found = await db.query(
      `SELECT license_key, license_type, access_mode, plan_code, plan_name, duration_days,
              billing_cycle_count, buyer_email, is_lifetime, activated_at_ms, expires_at_ms, updated_at
       FROM direct_licenses
       WHERE owner_uid = $1 OR ($2 <> '' AND LOWER(buyer_email) = $2)
       ORDER BY updated_at DESC LIMIT 10`,
      [req.user.uid, email]
    );
    res.json({ licenses: found.rows });
  } catch (err) {
    next(err);
  }
});

app.use((err, _req, res, _next) => {
  console.error('[Stage7Backend]', err.message);
  res.status(500).json({ error: 'Internal server error' });
});

if (require.main === module) {
  const port = Number(process.env.PORT || 8080);
  app.listen(port, () => console.log(`MediCare Pro Stage 7 backend listening on :${port}`));
}

module.exports = app;

