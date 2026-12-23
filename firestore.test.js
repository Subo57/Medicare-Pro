const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_101";
const STAFF_UID = "staff_202";
const OUTSIDER_UID = "outsider_999";
const ORG_ID = "org_medicare_1";
const OTHER_ORG_ID = "org_rival_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

async function seedOrg(orgId = ORG_ID, ownerUid = OWNER_UID, memberUids = [OWNER_UID, STAFF_UID]) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("organizations").doc(orgId).set({
      orgCode: orgId.toUpperCase(),
      name: "MediCare Group",
      ownerUid,
      memberUids,
      status: "ACTIVE",
      createdAt: pastDate(60000),
      updatedAt: pastDate(60000),
    });
  });
}

test("Unauthenticated requests are denied across all paths", async () => {
  await seedOrg();
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("organizations").doc(ORG_ID).get());
  await assertFails(db.collection("organizations").where("memberUids", "array-contains", OWNER_UID).get());
  await assertFails(db.collection("users").doc(OWNER_UID).get());
});

test("User profile: owner can create/update profile; cannot escalate defaultRole or read another user", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      displayName: "Dr. Subhash",
      email: "owner@medicare.in",
      defaultRole: "CASHIER",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).update({
      displayName: "Dr. Subhash Alase",
      activeOrgId: ORG_ID,
      updatedAt: pastDate(1000),
    })
  );

  // Role escalation denied
  await assertFails(
    ownerDb.collection("users").doc(OWNER_UID).update({
      defaultRole: "OWNER",
      updatedAt: pastDate(500),
    })
  );

  // Shadow field denied
  await assertFails(
    ownerDb.collection("users").doc(OWNER_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user read denied
  await assertFails(outsiderDb.collection("users").doc(OWNER_UID).get());
});

test("Organization isolation: cross-org outsider cannot read, list, or write", async () => {
  await seedOrg(ORG_ID, OWNER_UID, [OWNER_UID, STAFF_UID]);
  await seedOrg(OTHER_ORG_ID, OUTSIDER_UID, [OUTSIDER_UID]);

  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  // Exact Kotlin query with memberUids filter succeeds
  await assertSucceeds(
    ownerDb.collection("organizations").where("memberUids", "array-contains", OWNER_UID).get()
  );

  // Unfiltered query fails
  await assertFails(ownerDb.collection("organizations").get());

  // Outsider cannot read ORG_ID
  await assertFails(outsiderDb.collection("organizations").doc(ORG_ID).get());
  await assertFails(
    outsiderDb.collection("organizations").doc(ORG_ID).update({
      name: "Hijacked",
      updatedAt: pastDate(1000),
    })
  );
});

test("Branch CRUD: only org owner can create/update branches; members can read via filtered query", async () => {
  await seedOrg();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const created = pastDate(10000);

  const branchPayload = {
    orgId: ORG_ID,
    ownerUid: OWNER_UID,
    memberUids: [OWNER_UID, STAFF_UID],
    branchCode: "BR-MAIN",
    branchName: "Main Branch Pune",
    city: "Pune",
    stateName: "Maharashtra",
    status: "ACTIVE",
    primary: true,
    createdAt: created,
    updatedAt: created,
  };

  // Non-owner member cannot create branch
  await assertFails(
    staffDb.collection("organizations").doc(ORG_ID).collection("branches").doc("br_main").set({
      ...branchPayload,
      memberUids: [STAFF_UID, OWNER_UID],
    })
  );

  // Owner succeeds (no @DocumentId `id` field)
  await assertSucceeds(
    ownerDb.collection("organizations").doc(ORG_ID).collection("branches").doc("br_main").set(branchPayload)
  );

  // Future timestamp fails
  await assertFails(
    ownerDb.collection("organizations").doc(ORG_ID).collection("branches").doc("br_future").set({
      ...branchPayload,
      branchCode: "BR-02",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Extra @DocumentId `id` field fails
  await assertFails(
    ownerDb.collection("organizations").doc(ORG_ID).collection("branches").doc("br_bad").set({
      id: "br_bad",
      ...branchPayload,
      branchCode: "BR-03",
    })
  );

  // Filtered member list query succeeds
  await assertSucceeds(
    staffDb.collection("organizations").doc(ORG_ID).collection("branches")
      .where("memberUids", "array-contains", STAFF_UID).get()
  );

  // Outsider get/unfiltered list/spoofed list denied
  await assertFails(
    outsiderDb.collection("organizations").doc(ORG_ID).collection("branches").doc("br_main").get()
  );
  await assertFails(
    outsiderDb.collection("organizations").doc(ORG_ID).collection("branches").get()
  );
  await assertFails(
    outsiderDb.collection("organizations").doc(ORG_ID).collection("branches")
      .where("memberUids", "array-contains", OWNER_UID).get()
  );
  // Self-scoped query returns zero docs (never leaks org branches)
  const outsiderSnap = await assertSucceeds(
    outsiderDb.collection("organizations").doc(ORG_ID).collection("branches")
      .where("memberUids", "array-contains", OUTSIDER_UID).get()
  );
  if (outsiderSnap.size !== 0) {
    throw new Error(`Expected 0 leaked branches for outsider, got ${outsiderSnap.size}`);
  }
});

test("Stock transfer lifecycle: same-branch transfer rejected; terminal state locked for non-owner", async () => {
  await seedOrg();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const created = pastDate(10000);

  // Same source & destination denied
  await assertFails(
    staffDb.collection("organizations").doc(ORG_ID).collection("stock_transfers").doc("tr_same").set({
      orgId: ORG_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      transferNumber: "TR-0001",
      idempotencyKey: "idem_tr_0001",
      sourceBranchCode: "MAIN",
      destinationBranchCode: "MAIN",
      status: "REQUESTED",
      totalItems: 1,
      totalRequestedQty: 10,
      version: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid inter-branch transfer succeeds
  const trRef = staffDb.collection("organizations").doc(ORG_ID).collection("stock_transfers").doc("tr_001");
  await assertSucceeds(
    trRef.set({
      orgId: ORG_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      transferNumber: "TR-0001",
      idempotencyKey: "idem_tr_0001",
      sourceBranchCode: "MAIN",
      destinationBranchCode: "BR-02",
      status: "REQUESTED",
      totalItems: 2,
      totalRequestedQty: 25,
      version: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mark RECEIVED
  await assertSucceeds(
    trRef.update({
      status: "RECEIVED",
      totalReceivedQty: 25,
      receivedBy: "Staff User",
      version: 2,
      updatedAt: pastDate(1000),
    })
  );

  // Non-owner cannot modify terminal RECEIVED transfer
  await assertFails(
    trRef.update({
      status: "CANCELLED",
      version: 3,
      updatedAt: pastDate(500),
    })
  );

  // Owner override works
  await assertSucceeds(
    ownerDb.collection("organizations").doc(ORG_ID).collection("stock_transfers").doc("tr_001").update({
      notes: "Owner audit note",
      version: 3,
      updatedAt: pastDate(500),
    })
  );
});

test("Sync records & append-only audit logs enforce actor UID and immutability", async () => {
  await seedOrg();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const created = pastDate(8000);

  // Valid sync record
  await assertSucceeds(
    staffDb.collection("organizations").doc(ORG_ID).collection("sync_records").doc("sync_1").set({
      orgId: ORG_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      branchCode: "MAIN",
      entityType: "SALES_INVOICE",
      entityKey: "inv_1043",
      idempotencyKey: "idem_inv_1043_v1",
      deviceId: "device_abc",
      operation: "CREATE",
      payloadJson: "{\"invoiceNumber\":\"BR-MAIN-1043\"}",
      clientVersion: 1,
      payloadHash: "abcd1234efgh5678",
      updatedByUid: STAFF_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Spoofed updatedByUid denied
  await assertFails(
    staffDb.collection("organizations").doc(ORG_ID).collection("sync_records").doc("sync_spoof").set({
      orgId: ORG_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      branchCode: "MAIN",
      entityType: "SALES_INVOICE",
      entityKey: "inv_1044",
      idempotencyKey: "idem_inv_1044_v1",
      deviceId: "device_abc",
      operation: "CREATE",
      payloadJson: "{\"invoiceNumber\":\"BR-MAIN-1044\"}",
      clientVersion: 1,
      payloadHash: "abcd1234efgh5678",
      updatedByUid: OWNER_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Append-only audit log
  const logRef = staffDb.collection("organizations").doc(ORG_ID).collection("audit_logs").doc("log_1");
  await assertSucceeds(
    logRef.set({
      orgId: ORG_ID,
      ownerUid: OWNER_UID,
      memberUids: [OWNER_UID, STAFF_UID],
      branchCode: "MAIN",
      actorUid: STAFF_UID,
      actorName: "Pharmacist Asha",
      actorRole: "PHARMACIST",
      module: "TRANSFER",
      action: "CREATE",
      summary: "Requested transfer TR-0001",
      createdAt: created,
    })
  );

  // Audit logs cannot be modified or deleted
  await assertFails(logRef.update({ summary: "Tampered" }));
  await assertFails(logRef.delete());
});

test("Account removal & permanent revoked_credentials blocklist: admin-only delete and write, signed-in point lookup", async () => {
  const adminDb = testEnv.authenticatedContext("admin_owner", {
    email: "subhashalase7@gmail.com",
    email_verified: true,
  }).firestore();
  const buyerDb = testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "buyer@example.com",
    email_verified: true,
  }).firestore();
  const nonOwnerDb = testEnv.authenticatedContext(STAFF_UID, {
    email: "other@example.com",
    email_verified: true,
  }).firestore();
  const created = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("customer_logins").doc("MCP-FAKE01").set({
      loginId: "MCP-FAKE01",
      ownerUid: OUTSIDER_UID,
      orderRef: "MCP-ORD-001",
      passwordSalt: "salt",
      passwordHash: "hash",
      activatedCodeHash: "a".repeat(64),
      createdAt: created,
    });
    await db.collection("subscription_orders").doc("MCP-ORD-001").set({
      orderRef: "MCP-ORD-001",
      ownerUid: OUTSIDER_UID,
      currency: "INR",
      exactAmountPaise: 19900,
      status: "UNLOCKED",
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("device_telemetry").doc("dev_fake_1").set({
      deviceId: "dev_fake_1",
      ownerUid: OUTSIDER_UID,
    });
  });

  // Other user CANNOT delete someone else's login, order, or device telemetry
  await assertFails(nonOwnerDb.collection("customer_logins").doc("MCP-FAKE01").delete());
  await assertFails(nonOwnerDb.collection("subscription_orders").doc("MCP-ORD-001").delete());
  await assertFails(nonOwnerDb.collection("device_telemetry").doc("dev_fake_1").delete());

  // Buyer CANNOT write or list revoked_credentials
  await assertFails(
    buyerDb.collection("revoked_credentials").doc("login_MCP-FAKE01").set({
      revokedId: "login_MCP-FAKE01",
      type: "LOGIN_ID",
      targetKey: "MCP-FAKE01",
      revokedByUid: OUTSIDER_UID,
      createdAt: created,
    })
  );
  await assertFails(buyerDb.collection("revoked_credentials").get());

  // Admin writes permanent revocation entries
  await assertSucceeds(
    adminDb.collection("revoked_credentials").doc("login_MCP-FAKE01").set({
      revokedId: "login_MCP-FAKE01",
      type: "LOGIN_ID",
      targetKey: "MCP-FAKE01",
      orderRef: "MCP-ORD-001",
      ownerUid: OUTSIDER_UID,
      reason: "Fake account",
      revokedByUid: "admin_owner",
      createdAt: created,
    })
  );
  await assertSucceeds(
    adminDb.collection("revoked_credentials").doc("code_" + "a".repeat(64)).set({
      revokedId: "code_" + "a".repeat(64),
      type: "ACTIVATION_CODE",
      targetKey: "a".repeat(64),
      orderRef: "MCP-ORD-001",
      ownerUid: OUTSIDER_UID,
      reason: "Fake account",
      revokedByUid: "admin_owner",
      createdAt: created,
    })
  );

  // Buyer can point-get revocation status (for blocking login/redemption)
  await assertSucceeds(buyerDb.collection("revoked_credentials").doc("login_MCP-FAKE01").get());
  await assertSucceeds(buyerDb.collection("revoked_credentials").doc("code_" + "a".repeat(64)).get());

  // Admin deletes login, order, and device telemetry
  await assertSucceeds(adminDb.collection("customer_logins").doc("MCP-FAKE01").delete());
  await assertSucceeds(adminDb.collection("subscription_orders").doc("MCP-ORD-001").delete());
  await assertSucceeds(adminDb.collection("device_telemetry").doc("dev_fake_1").delete());
});

test("Expiry notifications queue: user queues own QUEUED alert, outsider denied, admin lists and marks SENT", async () => {
  const adminDb = testEnv.authenticatedContext("admin_owner", {
    email: "subhashalase7@gmail.com",
    email_verified: true,
  }).firestore();
  const buyerDb = testEnv.authenticatedContext(STAFF_UID, {
    email: "buyer@example.com",
    email_verified: true,
  }).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "outsider@example.com",
    email_verified: true,
  }).firestore();
  const created = pastDate(4000);

  await assertSucceeds(
    buyerDb.collection("expiry_notifications").doc("MCP-ORD-9_20261220").set({
      notifId: "MCP-ORD-9_20261220",
      ownerUid: STAFF_UID,
      loginId: "MCP-BUY001",
      orderRef: "MCP-ORD-9",
      planName: "30 Days Plan",
      recipientEmail: "buyer@example.com",
      recipientWhatsApp: "9876543210",
      daysRemaining: 2,
      channels: ["PUSH", "EMAIL", "WHATSAPP"],
      status: "QUEUED",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Outsider cannot read or forge another user's expiry alert
  await assertFails(outsiderDb.collection("expiry_notifications").doc("MCP-ORD-9_20261220").get());
  await assertFails(
    outsiderDb.collection("expiry_notifications").doc("MCP-ORD-9_20261220").update({
      status: "SENT",
      updatedAt: pastDate(1000),
    })
  );
  // Buyer cannot spoof status to SENT directly
  await assertFails(
    buyerDb.collection("expiry_notifications").doc("MCP-ORD-9_20261220").update({
      status: "SENT",
      updatedAt: pastDate(1000),
    })
  );

  // Admin can list all alerts and mark SENT
  await assertSucceeds(adminDb.collection("expiry_notifications").get());
  await assertSucceeds(
    adminDb.collection("expiry_notifications").doc("MCP-ORD-9_20261220").update({
      status: "SENT",
      updatedAt: pastDate(500),
    })
  );
});

test("Order confirmation workflow and independent admin recovery vault removal", async () => {
  const adminDb = testEnv.authenticatedContext("admin_owner", {
    email: "subhashalase7@gmail.com",
    email_verified: true,
  }).firestore();
  const buyerDb = testEnv.authenticatedContext(STAFF_UID, {
    email: "buyer@example.com",
    email_verified: true,
  }).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "outsider@example.com",
    email_verified: true,
  }).firestore();
  const created = pastDate(5000);

  // 1. Buyer creates order with address in PENDING_PAYMENT
  await assertSucceeds(
    buyerDb.collection("subscription_orders").doc("MCP-CONF-1").set({
      orderRef: "MCP-CONF-1",
      ownerUid: STAFF_UID,
      planCode: "MONTHLY_30D",
      planName: "30 Days Plan",
      originalAmountPaise: 19900,
      appliedDiscountPaise: 0,
      exactAmountPaise: 19900,
      currency: "INR",
      upiIdSnapshot: "9096333822-1@okbizaxis",
      payeeNameSnapshot: "Trendy Mobiles",
      upiUriSnapshot: "upi://pay?pa=9096333822-1@okbizaxis&am=199.00",
      customerName: "City Pharmacy",
      customerPhone: "9876543210",
      customerAddress: "MG Road, Pune 411001",
      status: "PENDING_PAYMENT",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Buyer CANNOT self-confirm or self-approve their own order
  await assertFails(
    buyerDb.collection("subscription_orders").doc("MCP-CONF-1").update({
      status: "CONFIRMED_FOR_PAYMENT",
      updatedAt: pastDate(1000),
    })
  );
  // Outsider CANNOT read or modify buyer's order
  await assertFails(outsiderDb.collection("subscription_orders").doc("MCP-CONF-1").get());
  await assertFails(
    outsiderDb.collection("subscription_orders").doc("MCP-CONF-1").update({
      status: "REJECTED",
      updatedAt: pastDate(1000),
    })
  );

  // 2. Admin approves order for UPI payment -> CONFIRMED_FOR_PAYMENT
  await assertSucceeds(
    adminDb.collection("subscription_orders").doc("MCP-CONF-1").update({
      status: "CONFIRMED_FOR_PAYMENT",
      notes: "Order confirmed by owner admin",
      updatedAt: pastDate(800),
    })
  );

  // 3. Buyer submits UTR after order confirmation -> AWAITING_VERIFICATION
  await assertSucceeds(
    buyerDb.collection("subscription_orders").doc("MCP-CONF-1").update({
      utrReference: "432198765432",
      status: "AWAITING_VERIFICATION",
      updatedAt: pastDate(400),
    })
  );

  // 4. Independent removal of admin_recovery_vault entry
  await assertSucceeds(
    buyerDb.collection("admin_recovery_vault").doc("LOGIN_MCP-FAKE2").set({
      recordId: "LOGIN_MCP-FAKE2",
      ownerUid: STAFF_UID,
      loginId: "MCP-FAKE2",
      orderRef: "MCP-CONF-1",
      status: "ACTIVE",
      createdAt: created,
      updatedAt: created,
    })
  );
  // Buyer cannot read or delete recovery vault record
  await assertFails(buyerDb.collection("admin_recovery_vault").doc("LOGIN_MCP-FAKE2").get());
  await assertFails(buyerDb.collection("admin_recovery_vault").doc("LOGIN_MCP-FAKE2").delete());
  // Admin can delete recovery vault record independently
  await assertSucceeds(adminDb.collection("admin_recovery_vault").doc("LOGIN_MCP-FAKE2").delete());
});

test("Buyer can delete own generated non-unlocked order on logout, outsider denied, and 2-day user_activity_logs", async () => {
  const adminDb = testEnv.authenticatedContext("admin_owner", {
    email: "subhashalase7@gmail.com",
    email_verified: true,
  }).firestore();
  const buyerDb = testEnv.authenticatedContext(STAFF_UID, {
    email: "buyer@example.com",
    email_verified: true,
  }).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "outsider@example.com",
    email_verified: true,
  }).firestore();
  const nowMs = Date.now() - 2000;
  const created = pastDate(2000);

  // Buyer creates generated order then logs out & deletes it
  await assertSucceeds(
    buyerDb.collection("subscription_orders").doc("MCP-LOGOUT-1").set({
      orderRef: "MCP-LOGOUT-1",
      ownerUid: STAFF_UID,
      planCode: "MONTHLY_30D",
      planName: "30 Days Plan",
      originalAmountPaise: 19900,
      appliedDiscountPaise: 0,
      exactAmountPaise: 19900,
      currency: "INR",
      upiIdSnapshot: "9096333822-1@okbizaxis",
      payeeNameSnapshot: "Trendy Mobiles",
      upiUriSnapshot: "upi://pay?pa=9096333822-1@okbizaxis&am=199.00",
      customerName: "Logout Buyer",
      customerPhone: "9876543210",
      customerAddress: "MG Road, Pune",
      status: "PENDING_PAYMENT",
      createdAt: created,
      updatedAt: created,
    })
  );
  // Outsider cannot delete buyer's order
  await assertFails(outsiderDb.collection("subscription_orders").doc("MCP-LOGOUT-1").delete());
  // Buyer deletes own non-unlocked order on logout
  await assertSucceeds(buyerDb.collection("subscription_orders").doc("MCP-LOGOUT-1").delete());

  // User activity log with strict 2-day retention
  await assertSucceeds(
    buyerDb.collection("user_activity_logs").doc("act_1001_abcd").set({
      activityId: "act_1001_abcd",
      actorUid: STAFF_UID,
      actorEmail: "buyer@example.com",
      loginId: "",
      userType: "NEW_USER",
      eventType: "ORDER_CREATED",
      screenName: "Plans",
      summary: "Generated order MCP-LOGOUT-1",
      deviceId: "dev_1",
      deviceName: "Pixel",
      locationLabel: "Pune, Maharashtra, India",
      createdAtMillis: nowMs,
      expiresAtMillis: nowMs + 172800000,
      createdAt: created,
    })
  );
  // Reject retention > 2 days
  await assertFails(
    buyerDb.collection("user_activity_logs").doc("act_1002_long").set({
      activityId: "act_1002_long",
      actorUid: STAFF_UID,
      eventType: "ORDER_CREATED",
      summary: "Too long retention",
      createdAtMillis: nowMs,
      expiresAtMillis: nowMs + 300000000,
      createdAt: created,
    })
  );
  // Buyer/outsider cannot read or delete user_activity_logs
  await assertFails(buyerDb.collection("user_activity_logs").get());
  await assertFails(outsiderDb.collection("user_activity_logs").doc("act_1001_abcd").get());
  // Admin can list and prune expired logs
  await assertSucceeds(adminDb.collection("user_activity_logs").get());
  await assertSucceeds(adminDb.collection("user_activity_logs").doc("act_1001_abcd").delete());
});
