# Decisions

## PRD source

The S01 kickoff pointed at an uploaded `PRD.md`. That file was not on the workspace disk. `docs/PRD.md` is PRD v2, transcribed from the Clearsight PRD canvas updated on 2026-11-25. That canvas already includes the independent review fixes (AC-67 through AC-74).

## Owner checks

- AC-2 is local only. This run does not treat it as passed. Point the Even Hub simulator at the G2 dev server and confirm the console shows `[clearsight] ready` within 10 seconds and the header reads CLEARSIGHT.
- AC-72 is for the owner after connect. Connect the Render Blueprint (`render.yaml`), set the secret variables, and record the public health URL here once `GET /actuator/health` returns UP.

## S01 probe (A2–A6)

<!-- probe:begin -->
Ran `tools/sim-e2e/probe.mjs` against `@evenrealities/evenhub-simulator@0.9.5` with the app at `http://127.0.0.1:43123/?probe=1` under `xvfb-run`.

| Assumption | Finding |
| --- | --- |
| A2 EventSource in the WebView | simulator WebView typeof EventSource is function |
| A3 Whether the naira glyph exists in the glasses font | could not verify, the simulator does not report firmware-font glyph drops. Screens use NGN and ASCII. |
| A4 Lines of 30 characters fit the 576 px body without wrapping | could not verify, the simulator font is not the glasses firmware font and this run did not measure wrapping. |
| A5 The simulator runs headless under xvfb-run | verified here: the simulator answered /api/ping under xvfb-run. CI does not run the simulator. |
| A6 setLocalStorage persists across restarts | in-session round trip succeeded; the marker did not survive a simulator restart. In-session roundTrip=true. |

| Action | Field | Type | Source |
| --- | --- | --- | --- |
| CLICK | sysEvent | null | TOUCH_EVENT_FROM_GLASSES_R |
| SWIPE_UP | textEvent | SCROLL_TOP_EVENT | null |
| SWIPE_DOWN | textEvent | SCROLL_BOTTOM_EVENT | null |
| LONG_PRESS_START | sysEvent | LONG_PRESS_EVENT | null |
| LONG_PRESS_END | sysEvent | LONG_PRESS_RELEASE_EVENT | null |
| DOUBLE_CLICK | sysEvent | DOUBLE_CLICK_EVENT | TOUCH_EVENT_FROM_GLASSES_R |
<!-- probe:end -->

## S07 and S08

Evidence is a zip of the five record files, a one-page `evidence.pdf`, and `manifest.sha256`. The PDF repeats the statement: DEMO, not legal advice, no freeze claim. `bank_credit.json` is the exact webhook body that was verified. The signature header travels in `order.json` and `verdict.json`, and a later check ignores the 300-second window so a seeded pack still verifies. A failed build is retried three times and does not change the order. The statement is labelled DEMO, says it is not legal advice, and does not mention a freeze. Accounts are shown as `****0902`.

The simulator glasses framebuffer is green text on a transparent green field. `docs/screens/` keeps those frames composited onto black so the words can be read. The pixels are the simulator capture, not a redraw.

The six scenarios run only in page order: buyer says paid (S3), name mismatch (S4), legit payment (S8), close match (S7), short payment (S5), reused payment (S6). A repeat is `SCENARIO_ALREADY_RUN`. A click while one is running is `SCENARIO_BUSY`. A skip is `SCENARIO_OUT_OF_ORDER`. Each step waits one second, then the screen must be back within the rest of the five-second budget. The page sets order text with `textContent` and the response CSP is `default-src 'self'`.

Sandbox creation stays at 10 an hour per IP hash. Sandbox POSTs are capped at 30 a minute, and that counter is per sandbox. Webhook posts from outside loopback are capped at 60 a minute, keyed by the IP hash. Loopback self-calls are exempt. A sandbox holds at most 50 orders and 100 credits. CORS on `/api/v1/**` answers preflight with 204 and `Access-Control-Allow-Origin: *`.

## S05 and S06

Pairing codes are stored as HMAC-SHA256. The session token is kept in plaintext only until the glasses poll that returns PAIRED, then that column is cleared. The operator and the glasses are different clients, so the token has to sit somewhere for that one poll. A second pairing revokes the previous session. Wrong-code rows are committed on their own, because a rejected confirm rolls back its request transaction.

The glasses listen for click, swipe, and long press the way the probe recorded them. A click is a sys event with a null type. Swipes are scroll events on the capturing text container. Long press start and release are accepted from text, list, and sys events and de-duplicated. A double press cancels a confirm or exits. Two separate single presses are the confirm, which is what AC-49 requires.

Screen lines are capped at 29 characters and 139 characters per screen, inside the 30 and 180 limits. Blocked headers read BLOCKED so the longest fixture name still fits. Screen ids follow the UX table (S4, S5, S8), and amounts are written as NGN. `screenVersion` belongs to the focused order. An event on another order does not change it, so a hold in progress does not go stale.

The poller leaves RELEASING and RELEASE_FAILED untouched. Otherwise a finish that has already moved the mock order to status 50 would be projected back to awaiting payment before the release could record RELEASED. Finish is called once, from the gesture, and a timeout re-reads the order instead of calling finish again. `POST /sandboxes/{id}/orders/{orderId}/release` is still only the earlier pre-check and does not call finish. The 3 second screen-update budget is logged and is not a build gate. `setLocalStorage` is used for the session token; the probe already showed it does not survive a new simulator process.

## S03 and S04

Bank alerts are signed as HMAC-SHA512 over `timestamp + "." + raw body`, with header `Paystack-Signature: t=<epoch>,v1=<key id>:<hex>`. The live webhook also requires the timestamp within 300 seconds. The seeded 4790 credit is signed at its original paid_at, and re-verification checks the HMAC without that window. Reference uniqueness is per sandbox, so each sandbox can carry `SIM_4790_SEED01`. A later credit can refer to an order that already has a flagged credit; that is how a wrong-name credit stays on record when a correct one clears the order. Name scores compare tokens in both directions. An initial scores 0.85, which is what makes `A. O. KEHINDE` 0.900 and `EZE NGOZI A.` 0.950. The 60-pair fixture logged 60/60 and is not a merge gate. A release attempt on the sandbox endpoint refuses anything that is not SAFE with Bybit status 20. That endpoint still does not call Bybit finish. The gesture in S06 does. The poller treats Bybit status 50 on an open order as released outside Clearsight, and status 40 or 30 as closed.

## S02

Sandbox tokens and client IPs are stored only as HMAC-SHA256. The mock Bybit signing secret is derived from `BYBIT_MOCK_MASTER_SECRET` and the API key, and it is not stored. `amount_kobo` is null when the naira string is not an exact number of kobo, so an unparseable amount is never rounded. Order 4790 is seeded as a completed DEMO mock order and a RELEASED projection at 24 Nov 2026 10:15 WAT. Its bank credit and SEEDED audit row wait for the webhook slice, which owns those tables. NGN 226,500 is that later bank credit for order 4824, not a second Bybit amount. Sandbox creation enforces the 10-per-hour per IP-hash limit and the 25 active cap. The other rate limits stay in FR-17. Expired sandbox rows are deleted by a 60-second job, inside the 15-minute best-effort window.

The table is what simulator 0.9.5 delivered to SDK 0.0.16 while the body container was capturing events. Swipes arrived as `textEvent`. Long press start and release arrived as `sysEvent` with no source. Click and double click arrived as `sysEvent`; click's type was null, which matches the SDK turning `CLICK_EVENT` (0) into `undefined`, and double click kept `DOUBLE_CLICK_EVENT` plus source `TOUCH_EVENT_FROM_GLASSES_R`. The app listens for double click on text, list, and sys events and calls `shutDownPageContainer(1)`, the mode that shows the system exit dialog. `setLocalStorage` round-tripped inside one simulator process and the marker was gone after a new process. The probe also saw the `[clearsight] ready` line. The glasses header was not read off the framebuffer, so AC-2 stays with the owner.
