# MediCare Pro Stage 7 — Deployment & Config Guide

## 1. Android App Cloud Sync (Active Firebase Firestore)
The Android app is provisioned with Firebase Firestore using database ID:
`ai-studio-android-medicare-86684102-78e0-47ca-aff2-9c289a891c97`

1. Open **Settings → Multi-Branch & Cloud Control → Cloud Sync**.
2. Tap **Sign In** and authenticate with your Google account via Jetpack Credential Manager.
3. Tap **Sync Now**. Pending local outbox records sync idempotently; conflicts appear under **Conflicts** for explicit review.
4. Background sync runs periodically via WorkManager when connected to the network. Billing always continues offline when signed out or disconnected.

## 2. Optional Standalone PostgreSQL Backend (`/backend/`)
1. Copy `/backend/.env.example` to `/backend/.env` and fill in `DATABASE_URL`, `FIREBASE_PROJECT_ID`, and `ALLOWED_ORIGINS`.
2. Initialize PostgreSQL:
   ```bash
   psql "$DATABASE_URL" -f backend/schema.sql
   ```
3. Install dependencies and start:
   ```bash
   cd backend && npm install && npm start
   ```
4. Deploy behind TLS (e.g., Cloud Run, Fly.io, or Nginx reverse proxy) and configure automated daily `pg_dump` backups.
