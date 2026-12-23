# MediCare Pro Stage 7 — Testing & Verification Guide

## Automated Test Suites
Run all JVM unit, Robolectric, migration, and Stage 7 multi-branch tests:
```bash
./gradlew :app:testDebugUnitTest --console=plain
```

Run Firebase Firestore security rules tests against the local emulator:
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## Key Verified Invariants
- **Stage 1–5 preservation:** `MIGRATION_5_6` migrates existing Room DB v5 → v6 cleanly, assigning legacy records to `ORG-DEFAULT-001` / `MAIN` branch without data loss.
- **Stage 6 postponed:** Zero Razorpay, Play Billing, AdMob, or subscription dependencies.
- **Branch isolation:** Billing rejects batches belonging to another branch; separate per-branch invoice sequences prevent collisions.
- **Stock transfers:** Atomic double-deduct / double-add protection, batch & expiry preservation, partial receipt & damaged/missing tracking, negative stock blocked.
- **Centralized analytics:** `BranchAnalyticsAggregator` delegates all financial math directly to Stage 5 `Stage5AnalyticsEngine`.
- **Conflict safety:** Concurrent cloud version mismatches are logged into `sync_conflicts` for explicit user resolution (never silently overwritten).
