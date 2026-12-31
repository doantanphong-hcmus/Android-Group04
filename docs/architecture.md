# Tàng Kinh Các Architecture

## Application Architecture

- Single-activity Android application
- Fragment and XML-based user interface
- MVVM presentation pattern
- Repository pattern for data access
- Room for local caching and offline data

## Backend Architecture

- Laravel REST API in a separate repository
- PostgreSQL as the authoritative structured data store
- Laravel Sanctum bearer tokens for mobile authentication
- Object or filesystem storage for covers, EPUB files, and audiobook files
- Retrofit and OkHttp as the Android API client

## Data Flow

```mermaid
flowchart LR
    UI[Fragment and XML] --> VM[ViewModel]
    VM --> REPO[Repository]
    REPO --> ROOM[(Room cache)]
    REPO --> GATEWAY[Gateway interface]
    GATEWAY --> HTTP[Retrofit and OkHttp]
    HTTP --> API[Laravel REST API]
    API --> DB[(PostgreSQL)]
    API --> FILES[(File storage)]
```

## Main Navigation

- Home displays `CatalogFragment`: the existing book discovery, search, country, and access filters.
- Library displays `LibraryFragment`: personal collection shortcuts and books owned by the current account.
  Owned books use `GET /me/library` through the existing payment ViewModel and repository, including pagination,
  loading, empty, and failure states. Opening a book still checks the server's content entitlement.
- Download management, book favorites, playlists, and bundles currently show an
  explicit unavailable state because the published Guide has no collection-management APIs for these sections.
- Reading and listening checkpoints are stored locally in Room, separately for each authenticated account,
  book, and mode. The session stores the account ID alongside its encrypted token; replacing or clearing the
  token clears that identity. Existing sessions recover the ID through the normal authenticated user endpoint.
  Reading uses the EPUB spine path and character offset, not a pixel scroll position; listening uses the track
  ID, milliseconds, and speed. Active sessions checkpoint every five seconds and on chapter/transport changes
  or exit. Audio checkpoints are owned by the playback service, including background playback and stop/close.
  An application-owned writer preserves checkpoint order when a screen closes. Storage failures are visible
  and later checkpoints can retry. Room migrates schemas 1 and 2 to 3 without clearing existing data.
  Library History has Reading/Listening tabs, newest activity first, progress, completion, and resume actions,
  loading twenty entries at a time. Opening history still uses the normal server content access checks.
  Old unscoped reader preferences are not assigned to an account. History is device-local; there is no server
  synchronization or mock history. Clearing app data removes these checkpoints.
- Reader text selection offers a note editor with the selected passage and optional commentary.
  Notes persist in Room per account and appear in Library Bookmarks, newest first, twenty at a time.
  Users can edit, delete with confirmation, or reopen the passage with a highlight. Navigation uses the
  chapter's stable ID and character offset, checking the quote and relocating to its nearest exact match
  within that chapter when text moves. A missing passage leaves the note intact and resumes normal reading
  with a message. Content access still passes through the normal server entitlement check.
  Notes are device-local, with no server synchronization; clearing app data removes them.
- The expanded audiobook player hides the app navigation and mini player, including after rotation.
  Landscape driving mode places the cover beside large playback controls and keeps the Back button.
  The mini player shares the media session, supports seeking and available previous/next parts, and closes
  by stopping playback and clearing the queue. Community pagination is automatic, with a bottom spinner
  while additional pages load and the existing status action for retrying failures.
  The book-barcode button opens `IsbnScannerDialog` with runtime CAMERA permission, CameraX preview, and bundled
  ML Kit EAN-13 decoding. Analysis prefers 1920x1080 with a lower-resolution fallback, keeps only the latest frame,
  and preserves frame rotation. Only the candidate region is copied and rotated for independent ZXing decoding,
  avoiding full-frame pixel copies on every detection. Each candidate is independently decoded using ZXing core
  with adaptive binarization, rotation, and inverted-polarity retries. Independent agreement permits confirmation
  after two distinct frames over at least 80 ms; otherwise three matching ML Kit readings over at least 180 ms
  are required. A missing independent decode does not veto stable readings; conflicting valid codes reset agreement.
  Brief unreadable frames are tolerated for up to one second, and agreement resets when the camera stops.
  The full image is searched for candidates. Only unambiguous valid 978/979 ISBN checksums trigger lookup;
  tap-to-focus and pinch-to-zoom use CameraX where supported by the camera. ZXing core remains for payment QR generation.
  Confirmation freezes the preview and zooms toward the detected barcode for 240 ms before opening lookup.
  CameraX coordinate transforms align the zoom with preview cropping and rotation. Lookup shows indeterminate
  progress and fades in the WebView after its document finishes loading; it does not simulate server progress.
  A decoded barcode opens `IsbnReviewDialog`, which validates ISBN-10/ISBN-13 and calls the authenticated
  `POST /books/isbn-lookup` endpoint. Readers can also enter or correct an ISBN manually.
  `IsbnLookupViewModel` owns loading, errors, results, and the `Retry-After` countdown; the dedicated Retrofit
  client has a 65-second timeout and no automatic retries. No mock asset or scan history is stored.
  Lookup failures use the server error code with an HTTP fallback. Rate limits retain their countdown,
  server failures and unexpected HTTP responses have distinct messages, and only unavailability is shown as busy.
  Errors retain a bounded request identifier from `X-Request-ID` or `error.request_id` for selectable support text.
  Raw provider messages and response bodies are not displayed.
  The server uses Tavily search and AI synthesis; the app renders escaped text in its existing offline WebView.
  Missing books and books without reviews are distinct normal states. No borrowing API is assumed.
- Profile contains account identity, membership, transactions, settings, and community links. Prototype reading
  progress, sample bookshelves, and sample notes have been removed from Profile.
  Avatar and cover editing uploads the `image` multipart field to `POST /me/avatar` or `POST /me/cover`.
  `ProfileViewModel` retains selection and upload state across view recreation, blocks duplicate submissions,
  and adopts the updated user only after success. Failed uploads retain the previous user and selected URI.
  User URLs come from auth responses and are loaded without bearer credentials through a public image client.
  Invalid image links trigger at most one user refresh per URL. Files are bounded to 5 MiB and 8000 by 8000 pixels;
  previews are sampled and decoded off the UI thread. Name and biography editing remain a local UI preview.

## Backend Capabilities

- Account registration, login, logout, and authenticated profile access
- Book, author, and genre metadata
- Authorized EPUB discovery and download
- Audiobook metadata and ordered audio-track access
- Community feeds, posts, comments, follows, and notifications
- Direct VND purchases, VIP membership, and owned-book access

Community and payment integration details are documented in [Community Integration](community_integration.md)
and [Payment Integration](payment_integration.md). Rankings and other domain capabilities will be added behind
new gateways when their requirements are implemented.

## Detailed Design

The gateway boundaries, request flows, data ownership, and initial relational model are defined in
[Laravel Backend Architecture Decision](laravel_backend_architecture.md).

The server implementation contract is defined in
[Backend Requirements Specification](backend_requirements_specification.md).

Account-based synchronization of the local reading/listening history is proposed in
[Reading and Listening Progress Service Requirements](reading_listening_progress_requirements_specification.md).
Those endpoints are not called by the current local-only implementation; integration follows the released server Guide.
