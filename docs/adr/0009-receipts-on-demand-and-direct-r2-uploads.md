# 0009. PDF receipts made on demand; photos uploaded straight to R2

- Status: accepted
- Date: 2026-12-17

## Context
The owner chose not to store receipts ("generate when the button is clicked") and to use Cloudflare R2
for photos, also during local development (Phase 2 answers).

## Decision
- **Receipts:** `GET /api/v1/orders/{id}/receipt` builds the PDF from the order every time (Thymeleaf
  XHTML template → Flying Saucer + OpenPDF). Only the buyer and the seller can get it, and only after
  payment. Nothing is written to storage.
- **Photos:** the API signs a 10-minute `PUT` URL for one key; the browser uploads directly to R2; the
  API then checks the object (`HEAD`: exists, type, size) before attaching it. Listings and dispute
  evidence use the same flow. `ObjectStorage` has an `r2` and a `simulated` implementation (tests).
- Local development uses the real bucket with a dev-only key; production gets its own bucket and keys.

## Consequences
- A receipt always shows the order's current state, at a small CPU cost per download.
- Large files never pass through the API, and the browser never sees storage keys.
- The bucket needs a CORS rule for the web app's origin before browser uploads work.
- Built-in PDF fonts have no ₦ sign, so receipts print `NGN`; embedding a font would fix it later.
