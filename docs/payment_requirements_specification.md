# Payment and Content Access Requirements

- **Project:** Tang Kinh Cac
- **Date:** 2026-12-05
- **Status:** Business requirements for backend review
- **Scope:** MVP book purchases, VIP membership, and direct VND payments

## 1. Business model

Tang Kinh Cac uses a freemium model combining free content, time-limited VIP access, and individual book purchases.
All prices and payments use real Vietnamese dong (VND). There is no virtual currency, exchange rate, wallet balance,
or top-up mechanism. This specification replaces the earlier Ngan Luong top-up requirements.

This document defines business outcomes and user needs. Backend engineers choose the API, data model, and technical
implementation that satisfy these requirements.

## 2. Content and ownership

| Content | Access requirement |
| --- | --- |
| Free books | Read Ebook and listen to Audiobook without purchase or VIP membership |
| VIP library | Read and listen while VIP membership is valid, or through an independently purchased entitlement |
| Premium retail books | Purchase individually unless explicitly included in the VIP library |

VIP membership does not automatically unlock every Premium title. The catalog must make each book's availability,
retail price when offered, and eligibility for VIP access clear before the user chooses how to access it.

A completed individual purchase must:

- Unlock both Ebook and Audiobook of the same work, with one payment.
- Grant permanent ownership linked to the purchasing account and add the work to its personal library.
- Remain valid after VIP expires, on another device, and if the work leaves the VIP library.
- Prevent charging the account again for a work it already owns.

VIP access and purchased ownership are independent. When VIP expires, unpurchased VIP books become inaccessible,
but reading history and favorites remain. Expiry or a VIP-library change must not revoke purchased ownership.
Access decisions must apply consistently to Ebook delivery and Audiobook playback, not only catalog labels.

## 3. Pricing and VIP benefits

Individual book prices are listed directly in VND. Prices will be decided later based on licensing, length, Ebook
quality, Audiobook production cost, and exclusivity; there is no approved default book price.

VIP includes unlimited reading and listening within the VIP library and a **10% discount on individual Premium
book purchases**. Previously purchased works remain accessible after membership ends.

| Proposed VIP package | Indicative price | Duration and benefit |
| --- | --- | --- |
| 1 month | 69,000 VND | VIP-library access for 30 days |
| 3 months | 179,000 VND | VIP-library access for the configured package duration |
| 1 year | 599,000 VND | VIP-library access for the configured package duration; an optional selected gift book may be offered |

These VIP prices are indicative, not final. Prices may change with library size, licensing costs, or promotions.
The exact duration of the 3-month and annual packages must be agreed before sale and shown as an expiry date.
The optional annual gift is not a guaranteed MVP benefit: offer it only when an eligible selection and claim rules
have been defined. No other promotion or discount stacking is specified for the MVP.

Before payment, show the product, standard price, applicable discount, final amount in VND, benefits, duration where
relevant, and renewal behavior. Amounts must be whole VND with a consistent, documented rounding rule for discounts.

The server determines the price and whether VIP is active when the order is created. The order preserves the quoted
price, discount, benefits, and duration for its stated payment window. Later price changes or VIP expiry must not
silently alter that order. A new order uses the then-current terms.

## 4. VIP activation and renewal

- Activate VIP only after payment is confirmed. Display its start and expiry times.
- A new membership starts when payment is confirmed; delayed processing must not consume the purchased duration.
- Renewing active VIP extends its current expiry by the purchased duration, preserving remaining time.
- Renewing expired VIP starts a new period when payment is confirmed.
- Each confirmed payment applies its membership period once, including when multiple payments are processed together.
- MVP renewal requires a new payment confirmed by the user; there is no automatic bank debit. State this before purchase.

Membership expiry and renewal must not change independently purchased book ownership.

## 5. Payment experience

Use live bank transfers through VietQR with SePay confirmation, receiving through the configured BIDV personal VA.
The recipient details must correspond to the linked VA eligible for transaction notifications.
Users may use a bank application, or MoMo as a QR-scanning transfer application when compatible with that VA.

The required user journey is:

1. Select a book or VIP package and review its exact price and benefits.
2. Create a payment order for the authenticated account.
3. See a readable QR, recipient name and account, exact amount, transfer reference, and payment deadline.
4. Transfer money, then view the order's confirmation status.
5. On confirmed payment, receive the purchased book or VIP period without needing to repeat the purchase.

Allow copying transfer details when QR scanning is unavailable. Closing the app, changing devices, or losing the
network must not lose an order or prevent fulfilment. Users can retrieve the current result after signing in again.
A QR scan, screenshot, client claim, or return to the app is not proof of payment.

## 6. Reliability and exceptional situations

Payment confirmation, fulfilment, and access must remain consistent. A confirmed purchase must not be permanently
recorded as complete while the corresponding entitlement is missing. Repeat requests or repeated payment notices
must not duplicate charges requested by the application, ownership grants, or membership extensions.

| Situation | Required behavior |
| --- | --- |
| Correct payment matches an eligible order | Confirm payment and grant exactly the promised ownership or membership |
| Payment notice or user request is repeated | Return the existing outcome without duplicate fulfilment |
| User already owns the selected book | Show existing access; do not create a new payable purchase |
| Different pending orders for the same book are paid | Grant ownership once; retain the additional payment for reconciliation |
| Amount is too low or too high, reference is missing/ambiguous, or recipient does not match | Do not guess an entitlement; preserve received-payment evidence for reconciliation |
| Money arrives after the payment deadline | Reconcile it; never discard the funds or silently change the promised product |
| Confirmation arrives late for payment made within the window | Honor the original quote once the payment is verified |
| User reports a debit but confirmation is unavailable | Show unconfirmed status and a support/reconciliation route; do not instruct them to pay again |
| Payment window expires or the user leaves checkout | Do not treat this as proof that no money moved; late payments remain traceable |
| A book or package becomes unavailable during payment | Preserve the order's promise where fulfilment is possible; otherwise reconcile or refund explicitly |
| Sender bank is not a SePay-linked receiving bank | Do not reject solely for that reason; evaluate the actual incoming transfer |

Unconfirmed, confirmed, expired, under-review, cancelled, and refunded outcomes must be distinguishable where
applicable. Cancelling an unpaid order does not move money; refunding received money is a separate operation.
Support must be able to trace unresolved payments and record a resolution without deleting financial history.
Payment evidence must be authenticated, account access protected, and corrections/refunds traceable to the original
transaction. Users cannot change prices, mark their own orders paid, or grant themselves ownership/VIP.

## 7. History and refunds

Users must be able to view their own:

- Book purchase history and owned works.
- VIP registration and renewal history, current membership status, and expiry.
- Product, amount paid, discount where applicable, transaction time, and current payment/fulfilment status.
- Cancellation and refund status, including pending versus completed refunds.

Refund eligibility, deadlines, partial refunds, fees, and treatment of consumed VIP time require a business decision
before paid products are offered. A completed refund must have an explicit outcome for the entitlement it funded;
it must not remove access granted by a different purchase or still-valid VIP membership.
No automated refund interface or separate admin dashboard is prescribed; a reliable, auditable resolution is required.

## 8. Decisions still needed

- Final VIP prices, each book's sale price, and which titles are free, VIP-eligible, or individually purchasable.
- Exact 3-month/annual durations, payment-window duration, and the whole-VND rounding rule for the VIP discount.
- Customer-facing cancellation/refund terms and any annual gift-book offer.

The backend integration documentation must explain the resulting prices, eligibility, order outcomes, access rights,
and errors sufficiently for Android to present this experience. API paths, database structures, and provider-handling
mechanisms are backend implementation decisions, not requirements imposed by this document.
