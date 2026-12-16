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
- Listening history, download management, book bookmarks/favorites, playlists, and bundles currently show an
  explicit unavailable state because the published Guide has no collection-management APIs for these sections.
  The book-barcode scanner is visible and disabled. No borrowing API is assumed.
- Profile contains account identity, membership, transactions, settings, and community links. Prototype reading
  progress, sample bookshelves, and sample notes have been removed from Profile.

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
