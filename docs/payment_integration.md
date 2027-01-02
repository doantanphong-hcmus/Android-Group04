# Android payment integration

The client follows the server's `docs/Guide/payments.md`. Readers top up an in-app balance by bank transfer
(VietQR), then buy books or VIP packages from that balance. Every price, balance, and access decision comes from
the API: the app only sends what to buy or which listed top-up amount to use.

## Endpoints used

| Purpose | Endpoint |
| --- | --- |
| Balance, top-up amounts, top-up switch | `GET /me/wallet` |
| Create or reuse an unpaid top-up | `POST /payments/top-ups` |
| Buy a book or VIP package from the balance | `POST /payments/purchases` |
| Price one product | `GET /payments/quote` |
| VIP packages and periods | `GET /payments/vip-packages`, `GET /me/membership` |
| Order detail, polling, cancel | `GET /payments/orders/{reference}`, `POST /payments/orders/{reference}/cancel` |
| History and owned books | `GET /payments/orders`, `GET /me/library` |
| Book price and access flags | `GET /books/{book}` |

`GET /me/wallet/entries` (balance history) is not used yet; transaction history shows orders instead.

## Entry points

- Profile shows the server balance and membership, and links to top-up, transaction history, and VIP.
- Book details read `price_vnd`, `is_purchasable`, `is_owned`, `can_access`, and `access_reason`. A locked book offers
  purchase when it is purchasable, otherwise VIP.
- Library shows owned books from `GET /me/library`. Opening a book still goes through the server content check.
- Closing the payment sheet sends `PaymentFragment.WALLET_CHANGED`; Book details and Profile refresh on it.

## Top-up

- Only amounts from `top_up_amounts_vnd` are offered, after a confirmation dialog. Top-up is hidden while
  `top_up_enabled` is `false` or the server answers `CHECKOUT_DISABLED`.
- The QR is generated locally with ZXing from `instructions.qr_payload`, exactly as returned; no payment detail is
  sent to an external image service. Account name, account number, amount, and transfer content have copy buttons,
  with a countdown to `instructions.expires_at`.
- Payment details are shown only while the order is `pending` and its window is open.
- A pending top-up is polled every four seconds while the screen is started and refreshed on every return to the
  foreground. Polling stops at any other status.
- "I have transferred" keeps checking an `expired` order for five more minutes. The app never marks a top-up paid.
- `support.message` is shown on pending and under-review orders. Cancelling requires confirmation.
- When creation fails with a network or 5xx error, the result is treated as uncertain: a new top-up is blocked and
  the reader is sent to the history, where an existing order can be found.
- On `paid` the balance is reloaded and a receipt is shown.

## Purchase

- The quote screen shows the server price, the current balance, and the balance after purchase. If the balance is
  too low the confirm button becomes "Top up". The server's `402 INSUFFICIENT_BALANCE` is still handled the same way.
- One `request_id` (UUID) is generated per purchase and kept in `SavedStateHandle`. An uncertain failure (network
  or 5xx) offers a retry with the same `request_id`, so the server charges at most once. The ID is cleared after a
  definite answer.
- A promo code can be entered for books. Applying it sends `promo_code` with the quote, and the purchase sends the
  applied code. Confirming with a typed but unapplied code checks it first. When the server rejects a code, the book is
  priced again without it and nothing is bought until the reader confirms. An uncertain purchase keeps its code for
  the retry. The gateway rejects a quote that ignores the code it was sent.
- The gateway accepts a purchase response only when it is `paid` and matches the requested product.
- `BOOK_ALREADY_OWNED` links to owned books. After success the wallet is reloaded and the book can be opened.
- A paid purchase can be exported as an invoice: local HTML in a WebView with JavaScript, file access, and network
  loads disabled, printed through Android's print service (including Save as PDF).

## State and errors

- Mode, order reference, purchase `request_id`, and the uncertain flag survive recreation through `SavedStateHandle`.
- Errors branch on `error.code`; `request_id` comes from the error body or `X-Request-ID`.
- `401` clears the token. A response that arrives after the token changed is dropped as `UNAUTHENTICATED`.
- `TOO_MANY_REQUESTS` and `TOO_MANY_PENDING_ORDERS` block new requests until `Retry-After`, or 60 seconds.
- The payment HTTP client does not retry on connection failure.

## Verification

```powershell
.\gradlew.bat ktlintCheck lintDebug testDebugUnitTest assembleDebug
```

Unit tests: `RetrofitPaymentGatewayTest` (local HTTP server), `PaymentViewModelTest` (duplicate taps, restored
orders, uncertain creation and retry with the same `request_id`, polling, late checks, pagination),
`BookDetailAccessTest`, `PaymentInvoiceHtmlTest`, and `TopUpReceiptViewTest`.

On an isolated emulator, run the payment UI fixture (balance, top-up QR restore, purchase, owned books, exact QR
payload):

```powershell
.\gradlew.bat connectedDebugAndroidTest `
  '-PTANG_KINH_CAC_API_BASE_URL=http://localhost:18080/api/v1/' `
  '-Pandroid.testInstrumentationRunnerArguments.class=com.tangkinhcac.app.payment.PaymentFlowTest'
```

The fixture does not contact a real bank or production server. Rebuild normally afterwards to restore the
development API URL. A real receiving account, SePay notification, and support reconciliation must be verified
against the deployed service; `docs/Guide/payments.md` describes sending a test webhook locally.
