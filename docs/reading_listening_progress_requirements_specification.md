# Reading and Listening Progress Service Requirements

- **Project:** Tang Kinh Cac
- **Status:** Proposed server contract; not an implemented API
- **Scope:** Account-based progress synchronization and reading/listening history
- **Client baseline:** Android already persists progress locally in Room; no mock history is used

## 1. Outcome and ownership

A reader can leave a book, reopen it, or sign in on another device and continue reading or listening.
Library History has separate Reading and Listening tabs, newest activity first, with completion and resume actions.
Reading and listening positions are independent, including for the same book.

The server must persist one current checkpoint per **authenticated user + canonical book ID + mode**.
Progress is user data, not a temporary cache. A restart or deployment must not erase it.
The Android Room schema is not a required server database design.

| Android responsibilities | Server responsibilities |
| --- | --- |
| Capture reading position, playback position, speed, and completion | Authenticate the caller and isolate every operation by that user |
| Save locally immediately, including without a network connection | Store checkpoints durably and issue monotonically increasing revisions |
| Restore position using the matching content version | Validate request fields, content identity, and current content entitlement |
| Queue and coalesce synchronization; retain unsent local progress | Atomically reject stale writes and return the current checkpoint |
| Merge history by book and mode, render errors and conflicts | Return paginated history, book summaries, and resume availability |

This service does not deliver EPUB/audio bytes, grant ownership, extend VIP membership, or prove that a book was read.
Reuse the existing catalog, entitlement, media delivery, authentication, and JSON error services.
No event log, reading-time analytics, recommendations, batch API, WebSocket, new third-party service, or history deletion
endpoint is required for this version. Progress must not be used to award money, points, or access rights.

## 2. API conventions

Use `/api/v1`, bearer authentication, `snake_case`, and the existing `data` / `meta` / `error` envelopes.
Return `X-Request-ID` on every response and the matching `error.request_id` on errors.
The user identity comes exclusively from the bearer token. Do not accept `user_id` in requests or query parameters.

`{book}` accepts a numeric book ID or a current catalog slug, resolving to the same checkpoint.
Use the numeric book ID internally so a slug rename cannot create duplicate progress.
Android synchronization uses numeric IDs once resolved from content descriptors or history; mutable slugs are not
durable outbox identities.
`{mode}` and the history `mode` query accept only `reading` or `listening`.
All timestamps are RFC 3339 UTC strings. Positions and revisions are JSON integers; fractions and speed are numbers.

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `GET` | `/me/progress/{book}/{mode}` | Fetch this account's checkpoint for one book and mode |
| `PUT` | `/me/progress/{book}/{mode}` | Create or replace a checkpoint using its expected revision |
| `GET` | `/me/history?mode=reading&page=1&per_page=20` | Fetch reading history |
| `GET` | `/me/history?mode=listening&page=1&per_page=20` | Fetch listening history |

`GET` endpoints are read-only: viewing history or opening a resume prompt must not alter progress or activity dates.

## 3. Content identity: required additions to existing descriptors

### 3.1 Reading

The existing EPUB descriptor already provides `file_id`, `version`, and `checksum_sha256`.
All three identify the edition to which a reading position belongs. Preserve their current meanings and types.
Uploading a new EPUB must update this identity even if its title or filename is unchanged.

Reading positions use a chapter's ZIP entry path and a **UTF-16 code-unit offset in extracted plain text**.
Offsets are not pixels, page numbers, Unicode code-point counts, HTML offsets, or EPUB CFI values.
The server stores the chapter path as an opaque identifier and never opens it as a filesystem path or URL.
Preserve case and encoding; do not normalize, URL-decode, truncate, or rewrite the supplied identifier.

The current Android extraction format is `tkc-plain-text-v1`, defined by
[`BookReaderRepository.parseEpub`](../app/src/main/java/com/tangkinhcac/app/data/repository/BookReaderRepository.kt).
It follows the spine, skips script/style/nav content, normalizes whitespace, and removes the displayed heading
from chapter body text. Other clients must use that same extraction format before applying its character offsets.
A future extraction change must use a new `text_format`; matching EPUB bytes alone is insufficient.
The server does not need to parse EPUB chapters or reproduce this text transformation.

### 3.2 Listening

Add an opaque, nonempty `audio_revision` string, maximum 128 characters, to:

- `GET /books/{book}/audiobook`: `data.audio_revision`.
- `GET /books/{book}/audio-tracks`: `meta.book_id` and `meta.audio_revision`; keep the existing `data` array unchanged.

These values must describe the content returned in that response. The revision must change whenever active track IDs,
order, bytes/checksums, durations, or availability change. The server chooses how to generate it; do not hash media files
on each request. A client can obtain the revision and ordered tracks in one track-list request.

Use the existing numeric track ID as the resume identity, not its title or array index.
All audio positions in this service use milliseconds. Canonical `duration_ms` equals the existing track
`duration_seconds * 1000`; do not mix seconds and milliseconds.

## 4. Checkpoint writes

### 4.1 Common request fields

Every `PUT` body contains these fields and exactly one mode-specific object.
Reject client book metadata, signed URLs, response-only fields, or a position object for the wrong mode with `422`.

| Field | Rules |
| --- | --- |
| `base_revision` | Required integer, 0 through 9,007,199,254,740,991; 0 means no checkpoint existed when the client last fetched it |
| `mutation_id` | Required UUID generated for this immutable upload attempt; preserve it across retries |
| `recorded_at` | Required UTC timestamp of the actual local activity, not the upload/retry time; year 1970 or later |
| `completed` | Required boolean; may become false again when the reader deliberately restarts or moves back |
| `reading` | Required only in `reading` mode; absent in `listening` mode |
| `listening` | Required only in `listening` mode; absent in `reading` mode |

Reading example:

```json
{
  "base_revision": 0,
  "mutation_id": "9cd35df2-f168-4fa8-8c13-8eed8da714e1",
  "recorded_at": "2026-12-17T09:00:00Z",
  "completed": false,
  "reading": {
    "epub_file_id": 10,
    "epub_version": 2,
    "epub_checksum_sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
    "text_format": "tkc-plain-text-v1",
    "chapter_id": "OEBPS/chapter-2.xhtml",
    "chapter_title": "Chapter 2",
    "chapter_index": 1,
    "chapter_count": 2,
    "char_offset": 150,
    "chapter_length": 300,
    "progress_fraction": 0.625
  }
}
```

| Reading field | Rules |
| --- | --- |
| `epub_file_id`, `epub_version` | Positive integers matching the current EPUB descriptor |
| `epub_checksum_sha256` | Exactly 64 lowercase hexadecimal characters, matching that descriptor |
| `text_format` | Required identifier matching `[a-z0-9-]{1,64}`; store and echo it without interpreting text |
| `chapter_id` | Nonblank string, at most 2048 characters, no control characters; the exact ZIP entry path used by the reader |
| `chapter_title` | Plain text, at most 500 characters; may be empty; never rendered as trusted HTML |
| `chapter_index`, `chapter_count` | Zero-based integer index; count 1 through 100,000; `0 <= index < count` |
| `char_offset`, `chapter_length` | Integers, `0 <= offset <= length <= 2,147,483,647`, measured in UTF-16 code units |
| `progress_fraction` | Finite number in `[0,1]`; client estimate of whole-book progress, not a trusted statistic |

When reading is completed, require index = count - 1, offset = chapter length, and fraction = 1.
Do not require the server to verify chapter text length, path membership, or chapter count by parsing the EPUB.
Those are client-reported position hints within an authenticated, version-matched progress record.

Listening example:

```json
{
  "base_revision": 0,
  "mutation_id": "551e3dce-6c13-43e7-97a5-3414404829b7",
  "recorded_at": "2026-12-17T09:05:00Z",
  "completed": false,
  "listening": {
    "audio_revision": "audio-r7",
    "track_id": 22,
    "position_ms": 45000,
    "speed": 1.5
  }
}
```

The track must be active and belong to this book and revision. Require integer `position_ms` between 0 and its
canonical duration inclusive, and finite `speed` between 0.5 and 2 inclusive. Reject out-of-range values rather than
silently changing a checkpoint. Derive track title, zero-based index, count, duration, and whole-book fraction from
server track metadata and its published order. Fraction is preceding track durations plus current position, divided
by total duration; if total duration is zero, return 0, or 1 when completed.
Completion requires the last active track at its canonical duration and returns fraction = 1.

### 4.2 Atomic revision and retry rules

Every accepted new mutation returns `200`, including first creation. Creation starts at revision 1; each subsequent
accepted mutation increments it by exactly one. All validation and the conditional write must be atomic.
Two simultaneous writes with the same base revision cannot both succeed.

1. Authenticate and validate the request structure.
2. If this record's latest accepted `mutation_id` matches, compare the original request fields, including its original
   `base_revision`. An identical retry returns the same checkpoint and revision with `meta.replayed: true`.
   It does not change timestamps or repeat side effects. Reusing that latest ID for a different body returns
   `409 PROGRESS_MUTATION_REUSED` without writing.
   Compare parsed field values, not raw JSON bytes; whitespace and object-key order are irrelevant.
3. Otherwise require `base_revision` to equal the current revision, or 0 if the record does not exist.
   A mismatch returns `409 PROGRESS_CONFLICT` with the current checkpoint. Do not silently merge or overwrite it.
4. For a new mutation, check book visibility, current content entitlement, and the submitted content identity.
   An edition/revision mismatch returns `409 PROGRESS_CONTENT_CHANGED`; do not reset or replace the old checkpoint.
5. Save the checkpoint, revision, latest mutation ID, and the original request fields needed to recognize its retry.

Only the latest mutation requires retry recognition. An older retry after another mutation was accepted returns
`PROGRESS_CONFLICT`, with no write. A permanent mutation ledger is not required.
Recognizing a previously accepted identical retry is allowed after access or content changes: return the checkpoint
with its current availability, without authorizing playback or performing another write.

The server's revision decides write conflicts. Do not use client timestamps, the furthest position, or the largest
fraction as the winner. Moving backwards, restarting a completed book, and selecting an earlier part are valid actions.
Changing position in reading mode never changes the listening record, or vice versa.

### 4.3 Timestamps and history ordering

- `updated_at`: server UTC time of the accepted write. A replay does not change it.
- `recorded_at`: retain the client-reported activity time for that accepted write.
- `last_activity_at`: for creation, `min(recorded_at, server_now)`; for updates,
  `max(previous_last_activity_at, min(recorded_at, server_now))`.
- History orders by `last_activity_at DESC, book_id DESC`. Offline uploads retain their activity dates instead of
  appearing in arbitrary upload order. Dates from a device with an incorrect clock are approximate; they never
  decide concurrency or authorization. Future device times cannot pin an entry above future real activity.

## 5. Canonical responses and availability

`GET` and successful `PUT` return the same checkpoint shape. The book summary comes from the server, not the writer.
The following is the successful response to the reading example for book 1:

```json
{
  "data": {
    "book": {
      "id": 1,
      "slug": "truyen-kieu",
      "title": "Truyen Kieu",
      "cover_url": null
    },
    "mode": "reading",
    "revision": 1,
    "mutation_id": "9cd35df2-f168-4fa8-8c13-8eed8da714e1",
    "recorded_at": "2026-12-17T09:00:00Z",
    "last_activity_at": "2026-12-17T09:00:00Z",
    "updated_at": "2026-12-17T09:00:02Z",
    "completed": false,
    "progress_fraction": 0.625,
    "can_resume": true,
    "resume_block_reason": null,
    "reading": {
      "epub_file_id": 10,
      "epub_version": 2,
      "epub_checksum_sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      "text_format": "tkc-plain-text-v1",
      "chapter_id": "OEBPS/chapter-2.xhtml",
      "chapter_title": "Chapter 2",
      "chapter_index": 1,
      "chapter_count": 2,
      "char_offset": 150,
      "chapter_length": 300,
      "progress_fraction": 0.625
    },
    "listening": null
  },
  "meta": { "replayed": false }
}
```

For listening, `reading` is null, and `listening` contains the following fields:

```json
{
  "audio_revision": "audio-r7",
  "track_id": 22,
  "track_title": "Part 2",
  "track_index": 1,
  "track_count": 2,
  "position_ms": 45000,
  "duration_ms": 200000,
  "speed": 1.5
}
```

Response-only `meta.replayed` is false for a new mutation and true for an identical latest retry.
It may be omitted on `GET`. `mutation_id` in a record is the latest accepted mutation ID.
No response includes a user ID, token, signed EPUB/audio URL, or book content.
`cover_url` is nullable; its access policy must match the existing catalog policy and be documented in the Guide.

An authenticated `GET` with no checkpoint returns **`200 {"data": null}`**, including for a book removed from the catalog
when no retained checkpoint exists. It must not create a row. Invalid route/query syntax still returns `422`.
Reads of retained checkpoints do not require continuing VIP access: their positions and previously visible book
summaries belong to the account. Resume availability is evaluated at response time:

| Condition, in this priority order | `can_resume` | `resume_block_reason` |
| --- | --- | --- |
| Book unpublished/deleted, or this mode has no active content | false | `CONTENT_UNAVAILABLE` |
| Account currently lacks entitlement | false | `CONTENT_ACCESS_DENIED` |
| Stored EPUB identity or audio revision differs from active content | false | `PROGRESS_CONTENT_CHANGED` |
| Content and entitlement match | true | null |

Keep unavailable history instead of silently deleting it. Retain the previous book ID, slug, and title when the live
book is gone; return null for an unavailable cover. Do not expose unpublished replacement metadata.
Numeric book IDs from retained history must still resolve to their checkpoints even if normal catalog route binding
would reject that book. Clients use numeric IDs for these lookups; an obsolete slug need not keep resolving.

`can_resume` means server-side content and entitlement match, not that a reading client supports `text_format`.
Android must also check its text format and verify the chapter/track before applying an offset. A completed record can
still have `can_resume: true`; the UI offers Read Again / Listen Again and writes a new incomplete position on activity.
Existing EPUB/audio endpoints remain the final content-access authority and must be called normally when opening.

## 6. Paginated history

`mode` is required. `page` defaults to 1 and must be a positive integer.
`per_page` defaults to 20 and accepts integers from 1 through 50; invalid values return `422`.
Include only this account's checkpoints for the requested mode, using the ordering in section 4.3.
Return one row per book; include completed and currently unavailable entries.

```json
{
  "data": [],
  "meta": {
    "current_page": 1,
    "per_page": 20,
    "total": 0,
    "last_page": 1
  }
}
```

For nonempty results, each `data` item is the canonical checkpoint object from section 5; do not wrap it in another
`data` object. `total` counts matching checkpoints, not catalog books. Empty and beyond-last-page requests return an
empty array with the requested page number and consistent totals; `last_page` is at least 1.
Do not return all history and ask Android to paginate it. Use database filtering and pagination, and avoid a separate
book/entitlement query for each returned row.

Page-based history can move while another device writes. Android deduplicates by canonical book ID and mode and
refreshes page 1 to reconcile movement; a frozen cross-page snapshot is not required for this version.

## 7. Errors and throttling

| Status / code | Meaning and client action |
| --- | --- |
| `400 BAD_REQUEST` | Malformed JSON; correct serialization |
| `401 UNAUTHENTICATED` | No valid session; pause sync and use the existing sign-in flow |
| `403 CONTENT_ACCESS_DENIED` | A new write lacks current content access; retain local progress, do not retry blindly |
| `404 BOOK_NOT_FOUND` | New write targets a missing/unpublished book |
| `404 EPUB_NOT_FOUND` / `AUDIOBOOK_NOT_FOUND` | New write targets a mode without active content |
| `409 PROGRESS_CONFLICT` | Expected revision is stale; keep local progress and inspect `error.current` |
| `409 PROGRESS_CONTENT_CHANGED` | Content identity changed; fetch the new descriptor/tracks before another attempt |
| `409 PROGRESS_MUTATION_REUSED` | Latest mutation ID reused for a different request; fix the client request lifecycle |
| `422 VALIDATION_ERROR` | Invalid mode, field, range, or a track not belonging to this book; include field errors |
| `429 TOO_MANY_REQUESTS` | Honor `Retry-After` in seconds; keep queued progress |
| `500 INTERNAL_SERVER_ERROR` / `503 SERVICE_UNAVAILABLE` | Keep queued progress; finite retries with backoff and jitter |

A revision conflict extends the existing error envelope as follows. `current` uses the canonical response object,
or null when no checkpoint exists. Do not return another account's record or the last writer's device identity.

```json
{
  "error": {
    "code": "PROGRESS_CONFLICT",
    "message": "The checkpoint has changed. Fetch the current checkpoint before retrying.",
    "current_revision": 4,
    "current": {
      "book": {
        "id": 1,
        "slug": "truyen-kieu",
        "title": "Truyen Kieu",
        "cover_url": null
      },
      "mode": "reading",
      "revision": 4,
      "mutation_id": "763ad038-b1f7-4e03-9091-47315ff65b54",
      "recorded_at": "2026-12-17T09:10:00Z",
      "last_activity_at": "2026-12-17T09:10:00Z",
      "updated_at": "2026-12-17T09:10:01Z",
      "completed": false,
      "progress_fraction": 0.875,
      "can_resume": true,
      "resume_block_reason": null,
      "reading": {
        "epub_file_id": 10,
        "epub_version": 2,
        "epub_checksum_sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        "text_format": "tkc-plain-text-v1",
        "chapter_id": "OEBPS/chapter-2.xhtml",
        "chapter_title": "Chapter 2",
        "chapter_index": 1,
        "chapter_count": 2,
        "char_offset": 250,
        "chapter_length": 300,
        "progress_fraction": 0.875
      },
      "listening": null
    },
    "request_id": "progress-conflict-example"
  }
}
```

`current_revision` must equal `current.revision`; a null `current` requires revision 0.
`PROGRESS_CONTENT_CHANGED` also includes `current_revision` and `current`, which can be 0/null on a first write.
Do not reuse the field error envelope to return an untyped provider/database exception.

Support at least 60 write requests per minute per authenticated user across books and modes, shared across devices.
Use a separate budget from media streaming, payments, and ISBN lookup. Publish the actual limit in the Guide;
return `429` with `Retry-After` when exhausted. This supports a client syncing active progress every 15 seconds,
transport/exit checkpoints, and a bounded initial upload without sending every local five-second checkpoint.
Do not log raw reading history, chapter text, bearer tokens, or signed media URLs. Request IDs and safe error codes
are sufficient for normal integration diagnostics.

## 8. Android synchronization behavior expected by this contract

The current Android build has local persistence only. Enabling these endpoints requires a subsequent client change:

1. Add canonical numeric book IDs, content identities, `text_format`, server revisions, and immutable pending mutation
   metadata to local storage. Current local checkpoints do not contain all these fields.
2. Keep saving locally every five seconds and on position/transport changes or exit. Upload the latest dirty checkpoint
   at most once every 15 seconds during activity, plus significant changes/exit when practical; never block playback,
   reading, or navigation on an upload. Use at most one in-flight write per book/mode.
3. Fetch the remote checkpoint before the first upload for that key, then track the last acknowledged revision.
   Do not blindly send `base_revision: 0` on each app launch.
4. Freeze the body and mutation ID when sending it. A timeout or transient retry resends that same body and ID.
   Checkpoints created meanwhile stay local and become a new mutation after the previous acknowledgement.
   Do not let an acknowledgement replace a newer local position or clear an unrelated pending mutation.
5. On `PROGRESS_CONFLICT`, stop automatic uploads for that key and retain both versions. Do not automatically rebase
   an old offline position onto the returned revision. Offer the synced position or an explicit Keep This Device choice;
   the latter creates a new mutation using the fetched revision. Other books/modes can continue syncing.
6. On content change, do not apply old character offsets or milliseconds to the replacement content. Keep the historical
   checkpoint, obtain current content, and start a fresh position after user activity. Never invent content identity for
   an older local-only checkpoint. Existing unversioned checkpoints stay local until the user reopens the matching book
   and a checkpoint can be captured against a known content version.
7. Scope pending writes and cached history to the original account. Logout stops its sync work; never relabel queued
   mutations with the next user's token. Signing into that same account again can resume its pending sync.

The server does not infer deletion from an empty device library or missing local history. There is no delete/clear
synchronization in this version. Signed stream URL refreshes do not constitute audio content changes.

## 9. Acceptance criteria and server handoff

The service is ready for Android integration when automated tests cover:

1. First write at revision 0 creates revision 1; GET returns the same position after a service restart.
2. Another user cannot read, update, list, or discover that checkpoint; extra client `user_id` is rejected.
3. Reading and listening for the same book remain independent; ID and slug target the same record.
4. Two writes against revision 1 produce one revision-2 success and one conflict containing revision 2.
5. Identical latest retries return the same revision/activity dates; changed-body ID reuse is rejected.
   A delayed older retry after revision 3 returns a conflict without changing history.
6. Moving backwards, restarting a completed book, speed changes, pause/exit checkpoints, and zero-duration content
   follow the documented ranges. Nonfinite numbers, invalid offsets, unknown modes, and another book's track fail safely.
7. An EPUB replacement or track revision change rejects old-version writes without replacing stored progress.
   Fresh lookups mark the retained checkpoint unavailable for direct resume.
8. VIP expiry or content removal keeps history visible with the correct resume-block reason and no signed media URLs.
9. Empty, completed, unavailable, multiple-account, equal-time, and multi-page history follow filtering, totals, bounds,
   and ordering. Duplicate retries and GETs do not reorder history; old offline imports preserve activity dates.
10. Concurrent changes cannot bypass entitlement/version validation; throttling has `Retry-After`; failures have matching
    request IDs and do not partially apply a mutation.

Please deliver the API implementation, persistent storage/migration, updated OpenAPI contract, and a new
`docs/Guide/progress.md` linked from the Guide index. Include complete reading/listening request and response examples,
descriptor revision additions, all error codes, throttling, and the acceptance-test results.
Notify Android when that Guide is published; the endpoint names here remain proposals until the released Guide confirms them.

## References

- [Existing API conventions](https://github.com/doantanphong-hcmus/Tang-Kinh-Cac-Server/blob/main/docs/Guide/conventions-and-errors.md)
- [Existing EPUB descriptor](https://github.com/doantanphong-hcmus/Tang-Kinh-Cac-Server/blob/main/docs/Guide/epub.md)
- [Existing audiobook descriptors](https://github.com/doantanphong-hcmus/Tang-Kinh-Cac-Server/blob/main/docs/Guide/audiobooks.md)
- [Current Android progress model](../app/src/main/java/com/tangkinhcac/app/data/model/BookProgress.kt)
- [Current local implementation](architecture.md)
