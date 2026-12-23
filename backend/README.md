# MediCare Pro — Self-Hosted Server

This project includes a **zero-dependency, production-ready self-hosted license verification & order server** (`backend/node-server/`) built specifically for MediCare Pro (`com.aistudio.medicarepro.phrmxk`), with a built-in Web Admin Dashboard.

## What It Includes
- **`POST /v1/licenses/verify`** — exact Android `LicenseGate` contract (`licenseKey`, `deviceHash`, `nonce` → `valid`, `plan`, `expiresAt`, HMAC-signed `token` with `exp`/`dev`/`nonce`/`plan`, `reason`).
- **Device binding & limits** — enforces `maxDevices` per key, supports self-service `POST /v1/licenses/deactivate`, and 1-click admin **Reset Devices**.
- **Built-in Web Admin Dashboard (`/`)** — issue lifetime or recurring keys, renew (`+30d` / `+1y`), revoke/restore, search/filter, view verification logs, manage buyer orders (approve & issue key in one click), and download JSON backups.
- **Security & resilience** — constant-time `ADMIN_KEY` auth, HMAC-SHA256 token signing, sliding-window rate limiting (HTTP `429`), atomic disk writes, security headers, non-root Docker container, and `/healthz`.
- **Legacy order/code API compatibility** — supports `ping`, `create_order`, `list_orders`, `update_order_status`, `issue_code`, and `verify_and_consume_code`.

## Option 1: Deploy to Render (Free HTTPS Tier)
1. Push this repo to GitHub (using the GitHub button in chat).
2. In **Render**, click **New → Blueprint** and select this repository (`backend/node-server/render.yaml`).
3. Render automatically creates a **free HTTPS service** (`plan: free`) and generates `ADMIN_KEY` + `LICENSE_SIGNING_SECRET`.
4. Open your Render `https://...onrender.com` URL in a browser, sign in with `ADMIN_KEY`, and issue license keys (use **Backup JSON** regularly, since Render's free tier does not include a persistent disk across redeploys).
5. Paste the same `https://...onrender.com` URL into the MediCare Pro Android app's **Activation Screen → Server URL** (or **Settings**).

## Option 2: Docker Compose (Any VPS / Home Server)
```bash
cd backend/node-server
cp .env.example .env
# Edit .env with a strong ADMIN_KEY and LICENSE_SIGNING_SECRET
docker compose up -d --build
```
Put Caddy, Nginx, or Cloudflare Tunnel in front of port `8080` so the Android app connects over **HTTPS** (required by the app's HTTPS-only OkHttp interceptor).

## Option 3: Run Directly with Node.js (v18+)
```bash
cd backend/node-server
export ADMIN_KEY="replace-with-strong-admin-key"
export LICENSE_SIGNING_SECRET="$(node -e 'console.log(require("crypto").randomBytes(32).toString("hex"))')"
export PORT=8080
npm start
```

Run automated tests:
```bash
npm test
```

## Option 4: Free Google Apps Script + Google Sheets Host
File: `backend/google-apps-script/Code.gs` — copy into **https://script.google.com**, run `setAdminKey("YOUR_SECRET")`, deploy as a Web App, and paste the `https://script.google.com/.../exec` URL into the app.
