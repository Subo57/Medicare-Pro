# MediCare Pro Stage 7 — Cloud Sync & Multi-Branch API

Base URL: `https://<your-host>/api/v1`  
Authentication: `Authorization: Bearer <Firebase ID Token>` on every route except `GET /health`.

> Every endpoint verifies organization membership, active status, role permissions, and assigned branch access on the server. Client-supplied owner/permission flags are never trusted.

## Endpoints

| Method | Path | Roles | Description |
|--------|------|-------|-------------|
| `GET` | `/health` | Public | Liveness probe. |
| `GET` | `/organizations` | Any authenticated | Lists organizations the user belongs to. |
| `GET` | `/orgs/:orgId/branches` | Org member | Lists authorized branches (`all_branches` or `assigned_branch_ids`). |
| `POST` | `/orgs/:orgId/branches` | `OWNER` | Creates a branch (rejects duplicate `branchCode` with `409`). |
| `POST` | `/orgs/:orgId/sync/push` | Org member | Pushes up to 100 idempotent sync records. Detects version conflicts into `sync_conflicts` without overwriting. |
| `GET` | `/orgs/:orgId/sync/pull?since=<ISO>` | Org member | Pulls delta records updated after the checkpoint timestamp. |
| `GET` | `/orgs/:orgId/audit-logs` | `OWNER`, `ACCOUNTANT` | Reads append-only organization audit logs (latest 200). |
