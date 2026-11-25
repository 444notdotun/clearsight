# Clearsight

Clearsight is a solo entry for DoraHacks Heads Up: Even Realities (Track 03, Exchanges & Stocks). It puts one check on Even G2 glasses: a verdict for a Bybit P2P order, release locked until a simulated bank credit passes, then a one-gesture release and an evidence pack.

This repository currently contains S01 through S08. Every exchange and bank path is simulated. Clearsight never holds funds and does not call Bybit or a real bank.

```
glasses  --poll-->  API  --signed-->  mock Bybit
                      |
                      +-- signed bank webhook --> rules --> screen
                      |
                      +-- evidence.zip (sha256 manifest)
```

The public page is `GET /`. It creates a sandbox, accepts the glasses pair code, and runs six scenarios in order. The expected screens are S3, S4, S8, S7, S5, then S6.

The glasses app asks `POST /api/v1/pair/start` for a 6-digit code, then polls until the sandbox page submits that code. The session token is delivered once. After that the app polls `GET /api/v1/screen` and posts gestures to `POST /api/v1/input`. A safe order releases on a 2 second hold or on two separate presses. Double press cancels a confirm, and exits when nothing is armed.

`POST /api/v1/sandboxes` returns a demo seller and a one-time `sbt_` token. The mock lives at `/bybit-mock` and only accepts calls signed with a secret derived for that sandbox.

## Run locally

Requirements: Java 21, Docker, Node.js 22.

1. Copy `.env.example` to `.env`.
2. Generate a value of at least 32 characters for each secret below (`openssl rand -hex 32`). For Compose, `SPRING_DATASOURCE_PASSWORD` is the same value as `POSTGRES_PASSWORD`.
3. Start the stack:

```
docker compose up --build
```

4. Open [http://127.0.0.1:18080/actuator/health](http://127.0.0.1:18080/actuator/health). A healthy process returns `{"status":"UP"}`.

Backend tests use Testcontainers Postgres 16:

```
cd backend && ./mvnw -B verify
```

G2 app (Vite). The dev server listens on port 43123:

```
cd apps/g2 && npm install && npm run dev
```

Point the Even Hub simulator at that URL. In probe mode, open `/?probe=1` and run `node tools/sim-e2e/probe.mjs`. Findings go in `docs/DECISIONS.md`.

The spec is `docs/PRD.md`. The demo script is `docs/DEMO.md`.

Run the six scenarios against a local API:

```
node tools/e2e/scenarios.mjs http://127.0.0.1:18080
```

## Deploy on Render

Connect is the only dashboard step. The Blueprint is `render.yaml`.

1. In Render, choose New Blueprint and select this repo. Render reads `render.yaml`.
2. When Render asks for secret values, paste one value per name. Generate each with `openssl rand -hex 32`. Do not put the values in the repo, the README, or chat.
   - `API_KEY_PEPPER`
   - `IP_SALT`
   - `BANK_WEBHOOK_SIGNING_SECRET`
   - `BYBIT_MOCK_MASTER_SECRET`
3. `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` come from the Render Postgres instance named `clearsight-db`. `BANK_WEBHOOK_KEY_ID` is `whk_demo1`. `TRUST_PROXY` is `true`. The container sets `SELF_BASE_URL` and `BYBIT_BASE_URL` to loopback.
4. If the service refuses to start because `SPRING_DATASOURCE_PASSWORD` is shorter than 32 characters, set a longer password on that database and redeploy. The boot check names the variable and does not print the value.
5. Open `https://clearsight.onrender.com/actuator/health`. A healthy process returns `{"status":"UP"}`. The sandbox page is `https://clearsight.onrender.com/`.
6. The glasses app already whitelists `https://clearsight.onrender.com`. If Render assigns a different host, add that origin to `apps/g2/app.json` and reload the app. Point the simulator at the G2 dev server with `?api=https://<that-host>`.

The image is built from `backend/Dockerfile` with context `backend/`. It listens on `PORT`, runs as user `clearsight`, and checks `/actuator/health`.

## Environment variables

| Name | Role |
| --- | --- |
| `API_KEY_PEPPER` | Secret. At least 32 characters. You generate it. |
| `IP_SALT` | Secret. At least 32 characters. You generate it. |
| `BANK_WEBHOOK_SIGNING_SECRET` | Secret. At least 32 characters. You generate it. |
| `BYBIT_MOCK_MASTER_SECRET` | Secret. At least 32 characters. You generate it. |
| `POSTGRES_PASSWORD` | Secret. At least 32 characters. Compose refuses to start without it. |
| `SPRING_DATASOURCE_PASSWORD` | Secret. At least 32 characters. Locally the same value as `POSTGRES_PASSWORD`. |
| `SPRING_DATASOURCE_URL` | JDBC URL. Compose sets it. Render's postgres URL is rewritten to JDBC at boot. |
| `SPRING_DATASOURCE_USERNAME` | Database user. Default `clearsight`. |
| `BANK_WEBHOOK_KEY_ID` | Key id, not a secret. Example `whk_demo1`. |
| `TRUST_PROXY` | `true` on Render. |
| `PORT` | HTTP port. Default `8080`. Render sets this. |
| `SELF_BASE_URL` | Loopback base for self-calls. Default `http://127.0.0.1:$PORT`. |
| `BYBIT_BASE_URL` | Loopback mock. Default `http://127.0.0.1:$PORT/bybit-mock`. |

No secret values belong in the repo, the README, or CI. CI generates throwaway values when it runs the tests.

## What existed before 23 Nov 2026

An idea brief, a 18 Nov spec, and the written PRD. No application code. The code in this repo was written after that, with coding agents under the owner's review.

## Known limits

Sandboxes last 60 minutes and at most 25 are active. One IP hash can create 10 an hour. One sandbox can take 30 actions a minute. The glasses poll once a second; three failed polls lock release until a poll succeeds. Evidence is built after RELEASED and does not undo a release if the build fails. The naira glyph is not used. `setLocalStorage` did not survive a new simulator process in the S01 probe, so a fresh simulator shows the pair code again.
