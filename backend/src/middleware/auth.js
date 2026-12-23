const admin = require('firebase-admin');
const db = require('../db');

if (!admin.apps.length) {
  admin.initializeApp({
    projectId: process.env.FIREBASE_PROJECT_ID
  });
}

async function verifyFirebaseAuth(req, res, next) {
  try {
    const header = req.headers.authorization || '';
    if (!header.startsWith('Bearer ')) {
      return res.status(401).json({ error: 'Missing Authorization Bearer token' });
    }
    const token = header.slice(7).trim();
    const decoded = await admin.auth().verifyIdToken(token);
    req.user = {
      uid: decoded.uid,
      email: decoded.email || '',
      email_verified: Boolean(decoded.email_verified)
    };
    return next();
  } catch (err) {
    return res.status(401).json({ error: 'Invalid or expired authentication token' });
  }
}

async function requireOrgMembership(req, res, next) {
  try {
    const orgId = req.params.orgId;
    if (!orgId) return res.status(400).json({ error: 'Missing orgId' });
    const result = await db.query(
      'SELECT * FROM org_members WHERE org_id = $1 AND user_uid = $2 AND is_active = TRUE LIMIT 1',
      [orgId, req.user.uid]
    );
    if (result.rows.length === 0) {
      return res.status(403).json({ error: 'Not an active member of this organization' });
    }
    req.orgId = orgId;
    req.member = result.rows[0];
    return next();
  } catch (err) {
    return next(err);
  }
}

function requireRoles(allowedRoles) {
  return (req, res, next) => {
    if (!req.member || !allowedRoles.includes(req.member.role)) {
      return res.status(403).json({ error: 'Insufficient role permissions' });
    }
    return next();
  };
}

module.exports = { verifyFirebaseAuth, requireOrgMembership, requireRoles };
