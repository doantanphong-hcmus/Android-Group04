# Android payment integration

The client follows the server's `docs/Guide/payments.md` and the linked OpenAPI contract.
Prices and access decisions come from the API. There is no virtual currency or top-up flow.

## Entry points and behavior

- Book details load current catalog prices and `can_access` / `is_owned` before offering purchase or content actions.
- Profile links to transaction history, owned books, and VIP packages and purchased periods.
- Checkout shows a server quote before creating an order. Only the product identifier is submitted.
- Orders show frozen prices, bank details, the exact server QR payload, expiry, support, review and refund state.
- QR generation uses ZXing locally; no payment details are sent to an external image service.
- An order reference survives recreation through `SavedStateHandle`. Order history restores purchases after a new login.
- Pending orders poll every four seconds while the screen is started. Foreground transitions refresh the order.
- A reader who reports a transfer can continue checking an expired order for five minutes. This never marks it paid.
- Cancellation and starting another order require explicit confirmation. Received money is never treated as refunded by cancellation.
- Only a paid order with fulfilment shows success. Revoked fulfilment does not offer an access action.
- Owned books remain independent of VIP. Reading cached content also requires a fresh server authorization check.
- All audiobooks use the server track endpoint; the former simulated playback has been removed.

## Verification

```powershell
.\gradlew.bat ktlintCheck lintDebug testDebugUnitTest assembleDebug
```

Gateway tests use a local HTTP server. ViewModel tests cover duplicate taps, restored orders, polling failures,
late confirmation checks, pagination and ownership access without VIP.

On an isolated emulator, run the payment UI fixture and QR round-trip test:

```powershell
.\gradlew.bat connectedDebugAndroidTest `
  '-PTANG_KINH_CAC_API_BASE_URL=http://localhost:18080/api/v1/' `
  '-Pandroid.testInstrumentationRunnerArguments.class=com.tangkinhcac.app.payment.PaymentFlowTest'
```

The UI fixture does not contact a real bank or production server. Rebuild normally afterwards to restore the
development API URL. A real receiving VA, SePay notification and support reconciliation must be verified against
the deployed service separately.
