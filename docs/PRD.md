# Clearsight PRD

Version 2. Build spec for Clearsight, a P2P release guard on Even G2 for the DoraHacks Heads Up hackathon (Track 03, Exchanges & Stocks).

Status: approved for implementation. Deadline Sun Nov 29, 2026 20:59 WAT (DoraHacks 19:59 UTC). Code freeze 14:00 WAT. Submit by 18:00 WAT.

Track: 03, Exchanges & Stocks (Bybit), solo entry.

Repo: `444notdotun/clearsight`. Created private. The owner makes it public before submitting.

Gate rule: acceptance criteria tagged `[BEST-EFFORT]` are built, measured and logged, but a miss fails no review. Every other acceptance criterion is a merge gate.

## Changelog

v2 (Nov 25) applies the independent cold review. New criteria are AC-67 to AC-74 so v1 numbers stay the same.

1. S01 widened: repo layout, Flyway V1, problem+json handler, `.env.example`, gitleaks and runtime-generated 32+ character secrets in CI, compose Postgres password, Dockerfile and `render.yaml` for a health deploy, and an SDK input probe writing A2–A6 to `docs/DECISIONS.md`. Testcontainers and plain Spring JDBC chosen. AC-2 is local only.
2. Fixture amounts are unique (4822 = NGN 155,000; 4824 = NGN 232,500, paid 226,500 and marked paid). All 6 scenarios are re-traced against the binder.
3. Binding no longer filters on time, so R4 can fail. The resend's `paid_at` and the seeding of order 4790 (completed 24 Nov) are defined, as is the BLOCKED screen priority.
4. `screenVersion` is per order. AC-49 means two separate single presses. The S8 hint is reworded. Long press is read from text, list and sys events. A1 resolved: `shutDownPageContainer(exitMode)`.
5. Added: status 50 outside RELEASING becomes RELEASED_EXTERNALLY; loopback self-call URLs on Render; the proxy client-IP rule; 401 vs 404 for operator tokens; a `/pair/start` limit; unknown webhook key id; the R5 tokenizer; name shortening; percentage flooring; exact npm package names.
6. Demoted to best-effort: the p95 latency targets, the 60-pair name fixture, AC-6 cleanup timing, the AC-63 log grep, and the FR-17 matrix beyond AC-61.

v1 was the first draft on Nov 25.

## Scope decisions

One sandbox mode, mock Bybit, and the release guard as the core. Bybit testnet P2P cannot run the demo: on Nov 18 there was one seed ad, orders needed KYC, and the P2P write permissions were greyed out. A signature-checked mock with Bybit's real P2P paths is the only exchange backend. The bank side is a labelled simulator. Judges and the video use the same public, isolated sandbox. The glasses poll every second, and text markers replace image glyphs. Every money path fails closed.

## Problem and goals

Nigerian Bybit P2P sellers release USDT after the buyer taps "I have paid". They lose money to edited payment screenshots. They also lose it to third-party payments: money that arrives from someone other than the verified buyer, which later gets the seller's bank account frozen. Mid-session the seller is juggling the Bybit app, the order chat and the bank app, so the check gets skipped. Clearsight puts that one check on G2: a verdict per order, release locked until the bank credit passes, a one-gesture release, and a hash-verified evidence pack.

| Goal | Measured by |
| --- | --- |
| G1 Core value | E2E: 6/6 scenarios end on the right screen against the deployed backend by Sat Nov 28 20:00 WAT |
| G2 Speed [BEST-EFFORT] | Webhook to verdict on the simulator ≤ 3 s p95 (local, 20 runs), logged |
| G3 Safety | The release-guard matrix passes 100%; 5 concurrent releases make exactly one finish call |
| G4 Proof | `sha256sum -c` is OK for every evidence file and the audit chain is valid; one tampered byte fails both |
| G5 Submission | Public repo, README, video ≤ 3:00 and description submitted by Nov 29 18:00 WAT |

## Scope

### MVP

- S01 walking skeleton with deploy files, CI and the SDK probe (FR-1)
- Isolated public sandboxes (FR-2)
- Signed mock Bybit, client and poller (FR-3, FR-4)
- Signed, idempotent bank webhook and simulator (FR-5, FR-6)
- Binding, rules R1–R5 and the state machine (FR-7 to FR-9)
- Pairing, ScreenModel polling, glasses renderer (FR-10, FR-11)
- One-gesture release, server-enforced (FR-12)
- Buyer notice, audit chain, evidence ZIP (FR-13 to FR-15)
- Sandbox page with 6 scenarios, limits, deploy (FR-16 to FR-18)

### Stretch

Only if the MVP is green by Sat Nov 28 12:00 WAT.

1. ST-1 Amber override (swipe down, 3 s hold, logged)
2. ST-2 `evidence.pdf`
3. ST-3 Glyph image container
4. ST-4 SSE push, with polling as the fallback
5. ST-5 Proof-video prompt screens
6. ST-6 `.ehpk` package on a GitHub release

### Out of scope

- Any real Bybit order or release, on mainnet or testnet
- Real bank data, Paystack, Mono, or anything that touches real money
- Voice input or actions; Telegram
- Multi-seller accounts, sign-up, billing, a phone UI
- Appeals, freeze tracking; store submission; HA and backups

## Users and actors

| Actor | Can |
| --- | --- |
| Seller (G2; the simulator in the demo) | See verdicts, send a buyer notice, release a SAFE order with one gesture |
| Sandbox operator (owner or a judge) | Create a sandbox, pair, run scenarios, view state, download evidence. Own sandbox only. |
| Mock Bybit | Serve orders, accept release and chat calls, reject bad signatures |
| Bank-alert simulator | Sign and POST Paystack-shaped alerts over loopback |
| Attacker (anonymous) | Hit every public endpoint without reaching other sandboxes, forging credits, releasing or exhausting the service |
| Owner (ops) | Generates and sets every secret; connects Render |

## Conventions

Base path `/api/v1`. Errors are RFC 9457 `application/problem+json` with a stable `code`. Money is integer kobo. Times are stored in UTC and shown in WAT. Every row carries `sandbox_id`, and every query filters on it. 74 acceptance criteria in total.

## FR-1 Walking skeleton (S01)

S01 ships a deployable, tested shell so the riskiest unknowns (SDK input events, CI, deploy) surface on day one. It contains the repo layout (`apps/g2`, `backend`, `tools/sim-e2e`, `docs`, `docker-compose.yml`, `backend/Dockerfile`, `render.yaml`, CI workflow, `.env.example`, `.gitignore`, README). Java 21, Spring Boot 3.5.x, plain Spring JDBC (`JdbcClient`, no JPA or Spring Data JDBC), actuator exposing only health and info, and Flyway `V1__baseline.sql` creating `app_meta`. One problem+json error handler, the boot-time secrets check, and docker compose that requires a 32+ character `POSTGRES_PASSWORD`. Tests run on Testcontainers Postgres 16, not H2. CI has three jobs: gitleaks over full history; `./mvnw -B verify` with every secret generated at runtime; and the app build with a type check. The G2 app pins SDK 0.0.16, logs `[clearsight] ready`, and exits with the system dialog via `shutDownPageContainer(exitMode)`. Its `app.json` whitelists localhost and the Render origin. An SDK input probe logs every event's field, type and source and settles A2–A6 in `docs/DECISIONS.md`. The owner connects the Render Blueprint after merge.

- AC-1: Given the stack is up, when `GET /actuator/health` is called, then 200 `{"status":"UP"}`.
- AC-2 (local only, not CI): Given the simulator points at the dev server, when the app boots, then the console shows `[clearsight] ready` within 10 s and the header reads CLEARSIGHT.
- AC-3: Given a required secret is missing or shorter than 32 characters, when the backend starts, then startup fails naming the variable (not its value).
- AC-67: Given the backend, when `GET /nope` is called, then 404 problem+json `NOT_FOUND`; `DELETE /actuator/health` gives 405 `METHOD_NOT_ALLOWED`; no body contains a stack trace.
- AC-68: Given a fresh Postgres 16 Testcontainer, when the app starts, then Flyway version 1 succeeded and `app_meta` has `('schema','clearsight')`.
- AC-69: Given the CI workflow, then it has no secret literals, gitleaks scans full history and fails on a finding, secrets are generated at runtime and `./mvnw -B verify` passes.
- AC-70: Given `.env` without `POSTGRES_PASSWORD`, compose refuses to start naming the variable; with all values set, health is UP; the Docker image runs as non-root.
- AC-71 (local only): Given the simulator and the app in probe mode, when `probe.mjs` runs, then `docs/DECISIONS.md` has entries for A2, A3, A4, A5 and A6 and a table of the 6 input actions with field, type and source.
- AC-72 [BEST-EFFORT, owner after merge]: Given the owner connected the Render Blueprint and set secrets, then the Render URL's health returns UP and is recorded in `docs/DECISIONS.md`.

## FR-2 Sandboxes (tenant isolation)

`POST /sandboxes` (no auth, rate limited) creates an isolated sandbox with its own mock Bybit seller, orders, credits, sessions and audit chain. It returns `sandboxId` and an `sbt_` token, shown once and stored only as a peppered hash. A missing, malformed or unknown token gets 401 `UNAUTHENTICATED`. A valid token for another sandbox gets 404 `SANDBOX_NOT_FOUND`. Sandboxes live 60 min, and at most 25 are active at once.

- AC-4: Given no sandboxes, when `POST /sandboxes` is called, then 201 with `sbx_` id, `sbt_` token (at least 32 random bytes) and `expiresAt` = now + 60 min.
- AC-5: Given sandboxes A and B, when B's token is used on `/sandboxes/A/...`, then 404 `SANDBOX_NOT_FOUND` and nothing in A changes.
- AC-6: Given an expired sandbox, then 410 `SANDBOX_EXPIRED`. [BEST-EFFORT] rows deleted within 15 min, logged.
- AC-7: Given 25 active sandboxes, when another is requested, then 503 `SANDBOX_CAPACITY` with `Retry-After`.

## FR-3 Mock Bybit P2P API (signed)

An in-process `/bybit-mock` implements pending/simplifyList, order/info, order/finish and order/message/send with Bybit's HMAC-SHA256 signing. Each sandbox's key is `mk_<sandboxId>`, and its secret is derived from `BYBIT_MOCK_MASTER_SECRET`, never stored or returned. Status 10, 20 and 30 follow Bybit's docs. 50 (completed) and 40 (cancelled) are mock-defined.

- AC-8: Given a wrong or missing signature, or a timestamp outside ±recvWindow, then `ret_code` 10004 and nothing changes.
- AC-9: Given status 20, when finish is signed correctly, then `ret_code` 0 and status 50; a second call is rejected and status stays 50.
- AC-10: Given status 10, when finish is called, then non-zero `ret_code` and status stays 10.
- AC-11: Given two message sends with the same `msgUuid`, then exactly one message is stored.

## FR-4 Bybit client and order poller

The client signs every call and targets `BYBIT_BASE_URL`, which is the loopback mock. The poller runs every 2 s per active sandbox and fetches order/info for new or changed orders. Amounts convert to kobo exactly with `longValueExact`. Errors back off and lock release (fail-closed).

- AC-12: Given a new order `"186000.00"`, then within 3 s an orders row with `amount_kobo = 18600000`, status 10, `AWAITING_PAYMENT`.
- AC-13: Given `"186000.005"`, then conversion throws and the order is REVIEW `AMOUNT_UNPARSEABLE` (never rounded).
- AC-14: Given the buyer marks paid with no credit, then `BUYER_MARKED_PAID` within 3 s.
- AC-15: Given a fixed signing test vector, then `X-BAPI-SIGN` equals the expected hex.

## FR-5 Bank-alert webhook (signed, idempotent)

The webhook reads raw bytes and verifies the `Paystack-Signature` HMAC-SHA512 over `t.rawBody`, constant-time, within ±300 s, with key id `BANK_WEBHOOK_KEY_ID`. It stores the raw bytes and routes by `metadata.sandbox_id`. Rules run async.

- AC-16: Given a correctly signed payload, then 200 and one row with the exact raw bytes. [BEST-EFFORT] under 200 ms p95, logged.
- AC-17: Given a wrong signature, unknown key id, tampered byte, missing header, malformed hex or `t` 301 s off, then 401 `BAD_SIGNATURE` and no row.
- AC-18: Given the same reference twice, then 200 `duplicate:true` and no second row or rule run.
- AC-19: Given a body over 64 KB, then 413 and nothing stored.

## FR-6 Bank-alert simulator

Builds a Paystack-shaped `charge.success` marked simulated, signs it, and POSTs it to `${SELF_BASE_URL}/webhooks/bank` on loopback. New credits get `paid_at` = now. A resend (`resendOfReference`) gets a new delivery reference but copies the original transfer's `session_id`, `paid_at`, amount, sender and narration unchanged.

- AC-20: Given valid inputs, then 202 with a `SIM_` reference and `webhookStatus: 200`, visible in state within 1 s.
- AC-21: Given a sender name of 81 chars or containing `<`, `>` or digits, then 400 `VALIDATION_FAILED` naming the field.

## FR-7 Credit-to-order binding

Binding matches on amount only; rule R4 judges time, so an old transfer binds and then fails. Candidates are open orders (status 10 or 20) with no SAFE verdict yet. Exactly one exact amount binds. Two or more stay unbound, and all of them go to REVIEW `AMBIGUOUS_AMOUNT`. No exact match but exactly one status-20 candidate within ±10% of its amount binds, so R1 shows the shortfall. Otherwise the credit stays unbound and is listed. An extra credit for a SAFE order stays unbound. A re-sent alert binds normally and then fails R3.

- AC-22: Given one open order for NGN 186,000.00, when an 18600000-kobo credit arrives, then it binds and a verdict exists within 500 ms.
- AC-23: Given two open orders with the same amount, then both REVIEW `AMBIGUOUS_AMOUNT` and the credit stays unbound.
- AC-24: Given an amount no open order has, then nothing changes and the credit is listed under `unboundCredits`.
- AC-25: Given one status-20 order for NGN 232,500.00 and no exact match, when NGN 226,500.00 arrives, then it binds and is BLOCKED with R1 FAIL (S5).

## FR-8 Rules engine (pure Java)

R1 amount: exact kobo. R2 name score: PASS at least 0.92, CLOSE 0.80–0.919, FAIL below 0.80. R3 not reused: reference and `session_id`. R4 timing: `paid_at` at least order created minus 60 s. R5 memo: the narration is split on every non-letter, non-digit character (`NIP/FT` becomes `NIP`, `FT`), and any token in the crypto lexicon gives WARN. Any FAIL means BLOCKED; any CLOSE or WARN means REVIEW; otherwise SAFE. Engine errors mean BLOCKED `RULES_ERROR`. Percentages show as `floor(score × 100)`. The BLOCKED screen shows R3, then R1, then R2, then R4, whichever comes first in that order.

- AC-26 [BEST-EFFORT]: Given the 60-pair fixture, then the bucket hit rate is reported (target 60/60, logged, not gated).
- AC-27: Given buyer ADEBAYO OLUWASEUN KEHINDE: CHIDI OKAFOR is FAIL; A. O. KEHINDE is CLOSE; KEHINDE ADEBAYO O. is PASS; Adébáyọ̀ Olúwaṣeun Kẹ́hìndé is PASS; ADEBAYO TOLULOPE is FAIL.
- AC-28: Given 18000000 vs 18600000 kobo, then R1 FAIL with paid, expected and diff in the detail.
- AC-29: Given "USDT payment", then R5 WARN; given "TRUSTED SUPPLIES", no hit.
- AC-30: Given every generated rule combination, then the outcome follows FAIL to BLOCKED, else CLOSE/WARN to REVIEW, else SAFE.
- AC-31: Given the engine throws, then BLOCKED `RULES_ERROR` and release stays refused.

## FR-9 Order state machine

Every transition bumps the order's `screen_version` and is audited. Only SAFE with Bybit status 20 is releasable. If the poller sees status 50 on an open order other than RELEASING (for example, the seller released in the Bybit app from REVIEW), the order becomes RELEASED_EXTERNALLY: terminal, audited, screen S10b, no evidence pack.

```
AWAITING_PAYMENT --(Bybit 10->20, no credit)--> BUYER_MARKED_PAID
AWAITING_PAYMENT | BUYER_MARKED_PAID --(credit bound)--> CHECKING
CHECKING --(any FAIL)--> BLOCKED --(new credit bound)--> CHECKING
CHECKING --(no FAIL, any CLOSE/WARN)--> REVIEW --(new credit bound)--> CHECKING
CHECKING --(all PASS)--> SAFE
SAFE --(extra credit)--> SAFE (credit stays UNBOUND, listed for refund)
SAFE --(valid hold or confirm, status 20, current screenVersion)--> RELEASING
RELEASING --(finish ret 0, or re-read shows 50)--> RELEASED
RELEASING --(error and re-read shows 20)--> RELEASE_FAILED --(press: re-read; 20 -> retry once)--> RELEASING
any open state except RELEASING --(Bybit 50 seen by poller)--> RELEASED_EXTERNALLY
any open state --(Bybit 40 or 30)--> CLOSED
```

- AC-32: Given any state other than SAFE, when release is attempted, then 409 `NOT_RELEASABLE`.
- AC-33: Given BLOCKED (wrong name), when a correct second credit arrives, then SAFE and the first credit stays flagged.
- AC-34: Given the mock order is cancelled (40), then CLOSED and out of the glasses rotation.
- AC-73: Given REVIEW, when the mock order completes outside Clearsight (50), then RELEASED_EXTERNALLY within one poll, audited, no finish call by Clearsight, glasses show S10b.

## FR-10 Glasses pairing and session

The app shows a 6-digit code (S0). The operator enters it on the sandbox page. The app receives the session token once and stores it with `setLocalStorage`. Codes last 300 s, are single use and are stored hashed. 5 wrong codes in 10 min lock pairing. One live session per sandbox. `/pair/start` allows 10 a minute per IP hash and 200 pending pairings globally.

- AC-35: Given no stored token, then S0 shows a code within 2 s.
- AC-36: Given the code is entered within 300 s, then the next poll returns PAIRED with the token; later polls return CONSUMED without it.
- AC-37: Given an expired code, then 410 `PAIRING_EXPIRED`; after 5 wrong codes the 6th gives 429 `PAIRING_LOCKED`.
- AC-38: Given a second pairing succeeds, then the old token gets 401 `SESSION_REVOKED`.

## FR-11 Screen model API and glasses renderer

The app polls `GET /screen?since=<version>` every second and renders with `textContainerUpgrade`. `version` is the session poll cursor. `screenVersion` is the focused order's `orders.screen_version`, which only that order's changes bump. Text is ASCII, at most 180 chars per screen and at most 30 per line. Long names keep two tokens in full and shorten the rest to initials (ADEBAYO OLUWASEUN K.). If that still does not fit, the name is cut and ends with a dot. 3 failed polls show the offline screen.

- AC-39: Given a verdict change, then the simulator shows the new screen (`SCREEN <id> v<n>` logged). [BEST-EFFORT] at most 3 s p95, logged.
- AC-40: Given every screen with the longest fixture names, then at most 180 chars and at most 30 per line.
- AC-41: Given 3 failed polls, then S12 and no release input until a poll succeeds.
- AC-42: Given two open orders, when the seller swipes down, then focus and `orderId` change.

## FR-12 Release (one gesture, server-enforced)

Long press: the app listens on text, list and sys events, sends one START and one END per press, and never relies on `eventSource`. It draws the hold bar locally, and the server releases only if its own measured hold is at least 1800 ms and `clientHoldMs` is at least 2000. Double confirm (fallback): a first press arms the release, and a second, separate press within 5 s on the same per-order `screenVersion` releases. A double press or timeout cancels. Before finishing, the server checks the version, re-reads the order (status must be 20), appends the audit entry, and moves SAFE to RELEASING with a conditional update. There is exactly one finish call per order, and it is never retried blind.

- AC-43: Given SAFE + status 20, when a 2.1 s hold completes, then exactly one finish call, RELEASED, and S10 within 2 s.
- AC-44: Given a 1.5 s hold, then 409 `HOLD_TOO_SHORT`, no finish, back to S8.
- AC-45: Given a stale `screenVersion`, then 409 `STALE_SCREEN` and no finish.
- AC-46: Given 5 concurrent release requests, then exactly one finish call and 4 times 409.
- AC-47: Given finish times out but the order completed, then RELEASED after the re-read and no second finish.
- AC-48: Given the second press 5.1 s after the first, then 409 `CONFIRM_EXPIRED` and no finish.
- AC-49: Given REVIEW or BLOCKED, when a long press or two separate single presses arrive, then no finish call. A long press gets 409 `NOT_RELEASABLE`. On BLOCKED, the first press sends the notice and the second is ignored. On REVIEW, both get 409.
- AC-74: Given SAFE and an event on another order during a 2.1 s hold, then the release still succeeds (no `STALE_SCREEN`).

## FR-13 Buyer notice (second write)

On a BLOCKED screen, one press sends a templated, non-accusatory message through mock message/send with a fresh `msgUuid`, worded for the failed rule. Repeat presses within 60 s are ignored. The screen switches to S4b.

- AC-50: Given BLOCKED, when pressed once, then exactly one message, an audit `NOTICE_SENT`, and S4b with the WAT time.
- AC-51: Given a notice 20 s ago, when pressed again, then no second message.
- AC-52: Given SAFE or REVIEW, when pressed, then no notice.

## FR-14 Audit log (hash chain)

Every state change, input, notice, release and evidence build is appended with `hash = SHA-256(prev_hash || canonical_json(entry))`, chained per order. The audit endpoint recomputes the chain.

- AC-53: Given a released order, then `{"valid":true,"entries":n,"headHash":"…"}`.
- AC-54: Given one entry altered in the DB, then `valid:false` with `firstBadSeq`.

## FR-15 Evidence pack

Within 5 s of RELEASED: a ZIP of `order.json`, `bank_credit.json` (the exact verified bytes), `verdict.json`, `check_log.jsonl`, `statement.txt` (a factual template, not legal advice, with no freeze claims) and `manifest.sha256`. Every file is labelled DEMO and accounts are masked. A build failure does not undo the release (fail-open, 3 retries).

- AC-55: Given a released order, then `sha256sum -c manifest.sha256` prints OK for all 5 files.
- AC-56: Given the ZIP, then `bank_credit.json`'s raw body re-verifies against its signature header.
- AC-57: Given an order that is not RELEASED, then 409 `NOT_RELEASED`.

## FR-16 Sandbox page and scenarios

`GET /` serves one static page. It creates a sandbox, pairs the glasses, runs 6 one-click scenarios with unique amounts, shows live state and links the evidence. Steps within a scenario are 1 s apart. Each scenario runs once per sandbox; a repeat gets 409 `SCENARIO_ALREADY_RUN`. Banner: "Demo: simulated Bybit and simulated bank. Clearsight never holds funds."

- AC-58: Given a new sandbox, when the scenarios run in page order, then each expected screen appears within 5 s (E2E).
- AC-59: Given a script-like name, then it renders as text (`textContent` only).
- AC-60: Given a scenario still running, when another is clicked, then 409 `SCENARIO_BUSY`.

## FR-17 Rate limits and abuse caps

Limits are keyed by `HMAC(IP_SALT, client IP)`; raw IPs are never stored. With `TRUST_PROXY=true` (Render), the client IP is the right-most `X-Forwarded-For` entry, which Render appends. Loopback self-calls are exempt. The limits are 10 sandboxes an hour per IP, 30 actions a minute per sandbox, a 60/min webhook cap from non-loopback sources, 64 KB bodies, and 50 orders and 100 credits per sandbox.

- AC-61: Given 10 sandboxes from one IP in an hour, then the 11th gets 429 `RATE_LIMITED` with `Retry-After`.
- AC-62 [BEST-EFFORT]: Given 30 actions in a minute, the 31st gets 429 and other sandboxes are unaffected (one smoke test; the rest of the matrix is logged).
- AC-63 [BEST-EFFORT]: Given the E2E logs, then no client IP or buyer name appears at INFO.

## FR-18 Deploy and judge access

Docker on Render (web service + Postgres) over HTTPS. CORS is `*` on `/api/v1/**` with a 204 preflight. `app.json` whitelists the exact backend origin. Self-calls go to loopback: `SELF_BASE_URL=http://127.0.0.1:${PORT}` and `BYBIT_BASE_URL=http://127.0.0.1:${PORT}/bybit-mock`. The README gives the sandbox URL, simulator command, pairing steps and docker compose path, with env var names only.

- AC-64: Given the deployed URL, then the E2E script passes all 6 scenarios from a clean machine.
- AC-65: Given `OPTIONS /api/v1/screen` with an Origin, then 204 with the CORS headers.
- AC-66: Given the repo at submission, then gitleaks over full history finds nothing.

## Non-functional requirements

These p95 targets are best-effort and logged, not merge gates.

| Path | Target p95 |
| --- | --- |
| Webhook acknowledgement | under 200 ms |
| Credit to stored verdict | under 500 ms |
| Credit to glasses screen | at most 3 s |
| Input to `/input` response | under 300 ms |
| Long-press end to S10 | at most 2 s |
| RELEASED to evidence ZIP | at most 5 s |

Throughput is sized for about 40 req/s at peak (25 sandboxes). Logs are JSON with no names, raw IPs, tokens or bodies at INFO. Sandbox data is deleted after its 60-minute TTL.

Pins: `@evenrealities/even_hub_sdk` 0.0.16, `@evenrealities/evenhub-simulator` 0.9.5, `@evenrealities/evenhub-cli` 0.2.0.

### Fail-closed and fail-open

| Component | On failure | Decision |
| --- | --- | --- |
| Webhook signature, timestamp or key id | 401, nothing stored | Fail-closed |
| Rules engine exception | BLOCKED `RULES_ERROR` | Fail-closed |
| Ambiguous binding | REVIEW, credit unbound | Fail-closed |
| Release guard (stale version, status not 20, audit fails, DB conflict) | 409, no finish call | Fail-closed |
| Finish timeout | Re-read; never retry blind | Fail-closed |
| Bybit poller unreachable | Release locked | Fail-closed |
| Missing or short secrets | Refuse to start | Fail-closed |
| Glasses poll fails 3 times | Offline screen, no release input | Fail-closed |
| Rate limiter (in-memory) | Resets on restart | Fail-open |
| Evidence build | Release stands, 3 retries | Fail-open |

## Security and threat model

- Operator auth: `sbt_` token, hashed with `API_KEY_PEPPER`. A bad or missing token gets 401 `UNAUTHENTICATED`; another sandbox's valid token gets 404.
- Glasses auth: `st_` session token from pairing, hashed and revoked on re-pair or expiry. No cookies, so CORS `*` is safe.
- Webhook auth: HMAC-SHA512, ±300 s window, known key id, reference idempotency.
- Client IP: `HMAC(IP_SALT, ip)`. On Render it is the right-most `X-Forwarded-For` entry (A9, checked in S01). Loopback is exempt from caps.

| Threat | Mitigation | ACs |
| --- | --- | --- |
| T1 Spoofed bank alert | HMAC, constant-time, ±300 s, key id, 64 KB cap | 16–19 |
| T2 Replayed or reused payment | Idempotency, R3 session reuse, R4 timing | 18, 26–31 |
| T3 Forged release | Session token, sandbox scope, server-timed hold, per-order screenVersion | 43–49, 74 |
| T4 Double release | Conditional update, unique release action, re-read before retry | 46, 47 |
| T5 Cross-sandbox access | Token-to-sandbox match, 404, sandbox_id in every query | 5 |
| T6 Pairing brute force | 6 digits, 300 s, single use, lock after 5 tries | 37 |
| T7 Sandbox abuse | Per-IP-hash and per-sandbox limits, caps, TTL | 7, 61–62 |
| T8 Stored XSS | textContent only, CSP `default-src 'self'` | 59 |
| T9 Secret leakage | Env-only secrets, gitleaks, boot check, CI-generated dummies | 3, 63, 66, 69 |
| T10 Misleading claims | Statement disclaimer, DEMO labels | 55 |
| T11 Tampered evidence | SHA-256 manifest and hash chain | 53–56 |
| T12 Forged mock Bybit calls | Derived per-sandbox secret, recvWindow, 10004 | 8 |

Secrets, names only: `API_KEY_PEPPER`, `IP_SALT`, `BANK_WEBHOOK_SIGNING_SECRET`, `BYBIT_MOCK_MASTER_SECRET` and `SPRING_DATASOURCE_PASSWORD` (locally the same as `POSTGRES_PASSWORD`). The owner generates every value and sets them only in Render or a local `.env`. CI generates throwaway values at runtime. No value goes in the PRD, README, commits, logs, chat or video.

## Architecture

The G2 app is a TypeScript renderer and input forwarder. It polls `/api/v1` once a second. OrderFlow owns the state machine and calls the pure-Java rules engine, the signed loopback mock Bybit (info, finish, chat), and the audit and evidence writer. The bank simulator POSTs a signed payload to `/webhooks/bank` on loopback, which feeds OrderFlow.

Stack: Java 21, Spring Boot 3.5.x, plain Spring JDBC (`JdbcClient`), Flyway, Postgres 16, Testcontainers. The glasses app is Vite + TypeScript on SDK 0.0.16 exactly. Self-calls use loopback everywhere. The glasses app holds no logic and no secrets.

### Even G2 facts relied on

| Fact | Source |
| --- | --- |
| 576 × 288 per eye, 4-bit greyscale green | Display docs |
| At most 4 image and at most 8 other containers; exactly one `isEventCapture` | Display docs |
| `textContainerUpgrade` at most 2,000 chars, flicker-free; `textColor` 0–4 | Display docs |
| Glyphs outside the firmware font are dropped | Display docs |
| Press, double press, swipes, long press on temples and R1 ring | Device APIs docs |
| Long press events 9/10: the docs say `sysEvent` without a source, the 0.0.16 README says list/text/sys, possibly with a source. The app listens on all three and ignores the source. | Device APIs docs, SDK README |
| OS claims tap-then-long-press for its menu; treat long press as an enhancement | Device APIs docs |
| `shutDownPageContainer(exitMode)` and `setLocalStorage` exist | SDK 0.0.16 |
| `app.json` whitelist (full origin, HTTPS) plus server CORS | Networking docs |
| Simulator is not an emulator; the automation API drives the 6 inputs | Simulator docs |

### Assumptions

- A1 resolved: `shutDownPageContainer(exitMode)`, with the mode that shows the system exit dialog (`exitMode` 1).
- A2 EventSource in the WebView (only matters for stretch SSE). Settled by the S01 probe.
- A3 Whether the naira glyph exists. Screens use NGN and ASCII regardless. Settled by the S01 probe.
- A4 Lines of 30 characters fit the 576 px body without wrapping. Settled by the S01 probe.
- A5 The simulator runs headless under `xvfb-run` (CI only). Settled by the S01 probe.
- A6 `setLocalStorage` persists across restarts. Settled by the S01 probe.
- A7 Mock statuses 50 (completed) and 40 (cancelled).
- A8 Bybit signature error 10004.
- A9 Render appends the client IP as the right-most `X-Forwarded-For` entry.

## Data model

| Entity | Key fields | Constraints |
| --- | --- | --- |
| `app_meta` (V1) | key, value | PK key |
| sandboxes | id, token_hash, creator_ip_hash, expires_at | token_hash unique |
| mock_bybit_orders / messages | sandbox_id, order_id, amount, status; msg_uuid | PK sandbox + order; unique msg_uuid |
| orders | id, amount_kobo, bybit_status, state, state_reason, screen_version, raw | PK sandbox + id |
| bank_credits | reference, session_id, amount_kobo, sender_name, paid_at, raw_body, signature_header, bound_order_id | reference unique; one credit per order |
| verdicts | order_id, credit_id, outcome, name_score, checks | FK order, credit |
| pairings / device_sessions | code_hash, status, expires_at; token_hash, revoked_at, focus_order_id | one live session per sandbox |
| release_intents / actions | kind, screen_version, started_at; type, status | one open intent and one OK release per order |
| audit_log | seq, order_id, actor, event, data, prev_hash, hash | chain per sandbox + order |
| evidence_packs | order_id, zip, manifest | PK sandbox + order |

S01 creates only `app_meta`.

## API contracts

| Endpoint | Auth | Main responses |
| --- | --- | --- |
| `POST /api/v1/sandboxes` | none, limited | 201, 429, 503 |
| `GET /sandboxes/{id}/state` | sbt | 200, 401, 404, 410 |
| `POST /sandboxes/{id}/pair` | sbt | 200, 404, 410, 429 |
| `POST /sandboxes/{id}/scenarios/{name}` | sbt | 202, 400, 409 BUSY or ALREADY_RUN |
| `POST /sandboxes/{id}/orders`, mark-paid, bank-credits | sbt | 201 / 200 / 202, 400 |
| `GET …/audit`, `…/evidence.zip` | sbt | 200, 409 NOT_RELEASED |
| `POST /pair/start`, `GET /pair/{pid}` | none, limited | 201; PENDING, PAIRED, CONSUMED, 410 |
| `GET /screen?since=v` | st | 200, 204, 401 |
| `POST /input` | st | 200, 409, 401 |
| `POST /webhooks/bank` | HMAC | 200, 401, 413, 422 |
| `POST /bybit-mock/v5/p2p/…` | Bybit HMAC | Bybit envelope |

S01 exposes actuator health and info, plus the problem+json handler. The routes above arrive in later slices.

### ScreenModel

`version` is the session poll cursor. `screenVersion` is the focused order's `orders.screen_version`.

```
{
  "version": 42,
  "orderId": "1900000000000004821",
  "screenVersion": 7,
  "screen": "S4_MISMATCH",
  "header": {"text": "X  DON'T RELEASE", "brightness": 4},
  "body": {"text": "NAME MISMATCH (62%)\nPaid by: CHIDI OKAFOR\nBuyer: ADEBAYO OLUWASEUN K.\nAmount NGN 186,000.00 OK", "brightness": 3},
  "hint": {"text": "Press: send buyer notice", "brightness": 2},
  "inputs": {"CLICK": "SEND_NOTICE", "SWIPE_DOWN": "NEXT_ORDER", "SWIPE_UP": "PREV_ORDER", "DOUBLE_CLICK": "EXIT", "LONG_PRESS": null},
  "releaseLocked": true
}
```

### Input

```
POST /api/v1/input
Authorization: Bearer st_...
{"orderId":"1900000000000004822","screenVersion":7,"action":"LONG_PRESS_END","clientHoldMs":2140}
```

`action` is `CLICK`, `DOUBLE_CLICK`, `SWIPE_UP`, `SWIPE_DOWN`, `LONG_PRESS_START` or `LONG_PRESS_END`.

200 returns `accepted`, `result` and the next ScreenModel. 409 codes: `STALE_SCREEN`, `HOLD_TOO_SHORT`, `NOT_RELEASABLE`, `CONFIRM_EXPIRED`.

### Errors

```
{"type":"https://clearsight.dev/errors/hold-too-short","title":"Hold too short","status":409,
 "code":"HOLD_TOO_SHORT","detail":"Held 1500 ms; 2000 ms required."}
```

### Mock Bybit signing

`X-BAPI-SIGN` is `hex(HMAC_SHA256(secret, timestamp + apiKey + recvWindow + rawBody))`. Headers: `X-BAPI-API-KEY`, `X-BAPI-TIMESTAMP` (ms), `X-BAPI-RECV-WINDOW=5000`. Paths: `/order/pending/simplifyList`, `/order/info`, `/order/finish`, `/order/message/send`.

## Glasses UX

Every screen is one page with 3 text containers. The header (y 0, h 40, brightness 4) leads with the verdict word. The body (y 44, h 200, brightness 3) captures input. The hint (y 252, h 36, brightness 2) shows the one available action. The first word carries the state. The `--` lines in the copy below mark container boundaries and are not drawn. Every screen is ASCII, at most 139 characters, with at most 29 per line.

| Screen | Copy |
| --- | --- |
| S0 Pair | CLEARSIGHT PAIR / Pair code / Enter it on the sandbox page within 5:00 / Waiting / Double press: exit |
| S2 Locked | ORDER locked, waiting for bank credit |
| S3 Buyer says paid | No bank credit yet. Screenshots do not count |
| S4 Name mismatch | NAME MISMATCH, press to send buyer notice |
| S4b Notice sent | Notice sent, third-party payment flagged |
| S5 Amount mismatch | Paid, expected, and the shortfall |
| S6 Payment reused | This credit was matched to an earlier order |
| S6b Old transfer | Paid before this order opened |
| S7 Close match | Check the full name in the bank app |
| S8 Safe | Checks passed. Hold 2s or press, press |
| S8c Confirm armed | Press again within 5s |
| S9 Holding | Client-drawn hold bar |
| S10 Released | Evidence pack ready |
| S10b Released outside | Released outside Clearsight, no evidence pack |
| S11 Release failed | Bybit did not confirm |
| S12 Offline | Client-drawn. Release locked |

### Input map

| Gesture | SDK event | Action |
| --- | --- | --- |
| Press | `CLICK_EVENT` 0 (may arrive undefined) | Notice on red; arm, then confirm with a second separate press, on green; re-check on S11 |
| Double press | `DOUBLE_CLICK_EVENT` 3 | Cancel confirm; on idle, exit with the system dialog |
| Swipe up or down | `SCROLL_TOP` 1 / `SCROLL_BOTTOM` 2 | Previous or next open order |
| Long press and release | 9 / 10 from text, list or sys events, de-duplicated | Hold 2 s to release on green |

## Mock data

All mock data is generated and kept on our side. Nothing is written to Bybit, any bank or any third party. Every person is fictional. Seeds are deterministic, every amount is unique, and each scenario runs once per sandbox.

| Order | Buyer / amount | Bank alert | Expected |
| --- | --- | --- | --- |
| 4821 | ADEBAYO OLUWASEUN KEHINDE, 120 USDT, NGN 186,000.00 | none, then CHIDI OKAFOR | S3, then S4 |
| 4822 | NGOZI ADAEZE EZE, 100 USDT, NGN 155,000.00 | EZE NGOZI A. | S8 SAFE (0.95) |
| 4823 | ADEBAYO OLUWASEUN KEHINDE, 50 USDT, NGN 77,500.00 | A. O. KEHINDE | S7 REVIEW (0.90) |
| 4824 | IBRAHIM MUSA BELLO, 150 USDT, NGN 232,500.00, marked paid | Same name, NGN 226,500.00 | S5 (short 6,000) |
| 4790 then 4825 | FOLASADE TEMITOPE ADEYEMI, 80 USDT, NGN 124,000.00 | 4790's alert re-sent | S6 (R3 and R4 fail) |

Order 4790 is seeded through the repositories, not the webhook: mock order status 50 created 24 Nov 10:15 WAT, orders row RELEASED, bank credit reference `SIM_4790_SEED01`, a fixed session id, `paid_at` 24 Nov 10:20 WAT, NGN 124,000.00, signed at seed time and bound to 4790. Audit entries are marked SEEDED. The re-send gets a new reference and a fresh signature timestamp, and keeps the original session id and `paid_at`.

End-to-end trace, worst case (nothing released between scenarios): screenshot has no credit (S3); mismatch binds 4821 and R2 FAILs (S4); legit binds 4822 and all PASS (S8); initials binds 4823 and R2 is CLOSE (S7); short has no exact match and only 4824 is within 10% (S5); reused binds 4825 and R3 and R4 FAIL (S6).

## Demo video

| Time | Shot |
| --- | --- |
| 0:00–0:15 | Problem: fake screenshots and third-party payments |
| 0:15–0:30 | Sandbox page and simulator, pair code; simulated exchange and bank |
| 0:30–0:55 | Buyer says paid, name mismatch, one press sends the notice |
| 0:55–1:20 | Legit order, hold 2 s, released |
| 1:20–1:45 | Close match, short payment, reused payment |
| 1:45–2:10 | `sha256sum -c` OK, then one flipped byte fails |
| 2:10–2:35 | Signed webhooks, server-timed hold, exactly-one release, fail-closed, isolation |
| 2:35–2:45 | Proof before release. Evidence after. |

## Submission checklist

- Registered on DoraHacks, solo (done Nov 18)
- Public repo before submit
- README: setup, env var names, diagram, safety notes, known limits
- README states what existed before Nov 23 (idea brief, Nov 18 spec, this PRD; no code) and that agents were used under review
- Demo video at most 3:00 in the simulator
- Short description: problem, users, how it works, Track 03
- gitleaks clean; no `.env`; fictional names only
- Backend kept warm Nov 29 to Dec 3 (Demo Day Dec 3, 11:00–15:00 WAT)
- BUIDL submitted by Nov 29 18:00 WAT

## Slices

| Slice | Covers | Merge by (WAT) |
| --- | --- | --- |
| S01 Walking skeleton + deploy files + CI + SDK probe | FR-1 | Thu 10:00 |
| S02 Sandboxes + signed mock Bybit + poller | FR-2 to FR-4 | Thu 15:00 |
| S03 Webhook + simulator + binding | FR-5 to FR-7 | Thu 20:00 |
| S04 Rules + state machine | FR-8, FR-9 | Thu 23:59 |
| S05 Pairing + screens + renderer | FR-10, FR-11 | Fri 13:00 |
| S06 Release + notice + audit | FR-12 to FR-14 | Fri 20:00 |
| S07 Evidence + sandbox page | FR-15, FR-16 | Sat 11:00 |
| S08 Limits + deploy + E2E + README | FR-17, FR-18 | Sat 17:00 |

Cut order if behind: all stretch, then Render (judges run it locally), then the R5 memo rule, then swiping between orders, then the scenarios down to the 3 core ones. Never cut the webhook signature, the server-side hold with exactly-one release, sandbox isolation, or the evidence hashes.

## Risks

| Risk | Mitigation |
| --- | --- |
| Organizers reject a mock-backed Bybit demo | Ask (Q1); the client signs Bybit's exact paths |
| Review gates | 8 slices; best-effort criteria do not block |
| SDK input surprises | S01 probe; double-confirm release is MVP |
| Deploy problems found late | Render health deploy is part of S01 |
| Simulator will not run headless in CI | E2E runs locally; CI keeps the other tests |
| Render free tier sleeps | Keep-warm ping, warm-up before recording, local backup |

## Open questions

- Q1. Is a mock Bybit OK under the "testnet, paper trading or read-only data" rule? Default: yes. Build on the labelled mock.
- Q2. Where does the code live if another project already occupies the factory directory? Default: move the other project aside. The kickoff stops if that directory is not empty of Clearsight.
- Q3. Render free tier or paid for judging? Default: free tier with a keep-warm ping from Nov 28 to Dec 3, and docker compose as the fallback.
