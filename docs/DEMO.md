# Demo script

Record this in the Even Hub simulator. Keep the cut at or under 3:00. Every person, payment, and release in the recording is simulated. Say that on screen before the first order.

The six glasses frames below were taken from the simulator framebuffer during one run of the scenarios, in page order. The simulator stores that frame as green text on a transparent green field. These files are the same pixels drawn on black so the words can be read.

## Before you record

1. Start the API with `docker compose up --build` and open [http://127.0.0.1:18080/](http://127.0.0.1:18080/).
2. Start the glasses app with `cd apps/g2 && npm run dev`.
3. Point the simulator at `http://127.0.0.1:43123/?api=http://127.0.0.1:18080`.
4. On the sandbox page, create a sandbox and type the 6-digit code from the glasses.
5. Run the six scenario buttons from top to bottom. Do not skip.

To check the same path without the simulator:

```
node tools/e2e/scenarios.mjs http://127.0.0.1:18080
```

## Shot list

| Time | What to show | What to say |
| --- | --- | --- |
| 0:00–0:15 | The sandbox banner. | Sellers release USDT after the buyer taps "I have paid". Edited screenshots and payments from someone else are how the money is lost. |
| 0:15–0:30 | Pair code on the glasses, then the code entered on the page. | This is a simulated exchange and a simulated bank. Clearsight never holds funds. |
| 0:30–0:55 | Scenario 1, then scenario 2. | The buyer says paid, and there is still no bank credit. The next credit is from a different name, so release stays locked. One press sends a plain notice. |
| 0:55–1:20 | Scenario 3, the SAFE screen. Hold for 2 seconds. | The name and the amount match. Hold to release. The server times the hold and calls finish once. |
| 1:20–1:45 | Scenarios 4, 5, and 6. | A close match stays in review. A short payment shows the gap. A reused transfer stays blocked. |
| 1:45–2:10 | Download the evidence zip for the seeded released order 4790. | `sha256sum -c manifest.sha256` prints OK. Change one byte and the check fails. |
| 2:10–2:35 | The sandbox page, still on the same sandbox. | The webhook is signed. The hold is measured on the server. A second release is refused. Another sandbox cannot see this one. |
| 2:35–2:45 | The SAFE screen before the hold, then the zip after a release. | The proof is the bank credit and the verdict. The zip comes after release, and a failed zip does not undo it. |

## The six screens

Buyer says paid. No bank credit yet.

![Buyer says paid](screens/s3-buyer-says-paid.png)

The credit name does not match the buyer.

![Name mismatch](screens/s4-name-mismatch.png)

Name and amount match. Hold 2 seconds, or press twice.

![Legit payment](screens/s8-legit.png)

The initials are close. Release stays locked.

![Close match](screens/s7-close-match.png)

The transfer is short by NGN 6,000.00.

![Short payment](screens/s5-short.png)

This payment was already used on an earlier order.

![Reused payment](screens/s6-reused.png)

## Evidence check

On the sandbox page, download the evidence for order 4790. It is seeded as already released.

```
unzip evidence-4790.zip -d pack
cd pack
sha256sum -c manifest.sha256
```

Every line, including `evidence.pdf`, should end in OK. Then:

```
printf 'x' | dd of=order.json bs=1 seek=20 conv=notrunc
sha256sum -c manifest.sha256
```

`order.json` should fail. The statement file says DEMO and that it is not legal advice. It does not claim a freeze.
