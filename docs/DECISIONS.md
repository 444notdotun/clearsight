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

## S02

Sandbox tokens and client IPs are stored only as HMAC-SHA256. The mock Bybit signing secret is derived from `BYBIT_MOCK_MASTER_SECRET` and the API key, and it is not stored. `amount_kobo` is null when the naira string is not an exact number of kobo, so an unparseable amount is never rounded. Order 4790 is seeded as a completed DEMO mock order and a RELEASED projection at 24 Nov 2026 10:15 WAT. Its bank credit and SEEDED audit row wait for the webhook slice, which owns those tables. NGN 226,500 is that later bank credit for order 4824, not a second Bybit amount. Sandbox creation enforces the 10-per-hour per IP-hash limit and the 25 active cap. The other rate limits stay in FR-17. Expired sandbox rows are deleted by a 60-second job, inside the 15-minute best-effort window.

The table is what simulator 0.9.5 delivered to SDK 0.0.16 while the body container was capturing events. Swipes arrived as `textEvent`. Long press start and release arrived as `sysEvent` with no source. Click and double click arrived as `sysEvent`; click's type was null, which matches the SDK turning `CLICK_EVENT` (0) into `undefined`, and double click kept `DOUBLE_CLICK_EVENT` plus source `TOUCH_EVENT_FROM_GLASSES_R`. The app listens for double click on text, list, and sys events and calls `shutDownPageContainer(1)`, the mode that shows the system exit dialog. `setLocalStorage` round-tripped inside one simulator process and the marker was gone after a new process. The probe also saw the `[clearsight] ready` line. The glasses header was not read off the framebuffer, so AC-2 stays with the owner.
