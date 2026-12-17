# Community integration

The Android community uses the public server contract in
[docs/Guide/community.md](https://github.com/doantanphong-hcmus/Tang-Kinh-Cac-Server/blob/main/docs/Guide/community.md).
No server implementation files are required by this integration.

## Implemented client flows

The feed, discussion, comments, and composer retain the original community layout and artwork from before
`eb63ec4`. The hero, horizontal tabs, floating compose button, serif typography, editor cards, and bottom
draft/publish actions bind to the server-backed ViewModels. Search, own posts, drafts, saved posts, notifications,
and refresh are available from the feed overflow menu. Topic selection and multiple image previews are small
additions to the original composer. Generic avatar placeholders replace the old sample identities.

Discussion author names open the server profile, where follow/unfollow is available. The comment composer sends
text; it does not expose the old decorative photo action because the comment API accepts text only.

- Public, discovery, following, topic, author, own-post, draft, and saved-post feeds.
- Search and incremental page loading with stale-response protection. Post requests explicitly use `per_page=20`.
- Scrolling within three rows of the end prefetches one page; an underfilled viewport is checked after rows are
  committed. In-flight requests, the final page, errors, and rate-limit cooldowns prevent automatic repeat requests.
  Failed pages preserve the visible feed and retry the same page manually. Empty pages stop further prefetching.
- Published feeds preserve the server's publish-time descending order and descending-ID tie-breaker across pages.
  Android does not sort by `created_at`: a draft can be created well before it is published. Drafts and saved posts
  retain the Guide's creation-time and save-time ordering respectively.
- Recycled feed/thread rows, cancelled image jobs on recycling, and at most three concurrent image downloads/decodes.
- Post detail, creation, editing, publication, and author-only deletion.
- Public/private visibility, up to three server-managed topics, and optional catalog-book association.
- Upload of up to five JPEG/PNG/WebP images, 5 MiB and 8000 by 8000 pixels each.
- Protected image loading with same-origin checks and bounded, sampled decoding.
- Nested comments and replies, paginated at each level, with author-only editing and deletion.
- Server-owned comment totals, likes, reposts, bookmarks, and follow state.
- Author profiles, follow/unfollow, notifications, individual read state, and mark-all-read.
- Vietnamese, Chinese, Korean, and Japanese UI strings.

Presentation state lives in screen ViewModels. Production community sample catalogs and process-global reaction
counters have been removed. `BackendCommunityRepository` validates input before delegating to
`RetrofitCommunityGateway`; Retrofit DTOs remain in the remote package. The gateway shares the application's
authenticated HTTP client. Signed EPUB/audio delivery is unrelated to community images, which require bearer auth.

Writes are not retried automatically. Failed saves retain editor contents and uploaded image IDs. An attached
image is detached by a successful post update before deletion is requested. Abandoned uploads are cleaned up on
editor disposal when possible; the server's 24-hour cleanup covers process death and failed cleanup requests.

## Comment deletion contract

The requested product behavior is to remove an entire reply subtree when its parent is deleted. The currently
published server Guide instead specifies a deleted placeholder with reachable replies. The Android client follows
the current API response and does not pretend that other readers' replies were deleted.

To support subtree deletion, the server must implement it atomically in `DELETE /community/comments/{comment}`,
enforce ownership of the selected parent, update the post's aggregate comment count, invalidate affected
notification targets, and document the new semantics. Calling DELETE on descendants from Android cannot implement
this rule: readers do not own other readers' replies, pagination may hide descendants, and partial failures would
leave inconsistent state. The client deletion confirmation, placeholder tests, and thread refresh should then be
updated to the new contract.

The current Guide also does not provide an endpoint for resolving the ancestor chain of an arbitrary comment ID.
A notification opens its post and highlights its comment when that comment is loaded; older/deeper replies remain
reachable through the reply pagination controls.

## Verification

Standard project gates:

```powershell
.\gradlew.bat ktlintCheck lintDebug testDebugUnitTest assembleDebug
```

`RetrofitCommunityGatewayTest` uses a loopback HTTP server. ViewModel tests use an isolated fake gateway, including
out-of-order responses, duplicate taps, failed writes, pagination overlap, nested replies, and server counters.

Run the HTTP/UI smoke test on an isolated emulator (it logs in with a local fixture account):

```powershell
.\gradlew.bat connectedDebugAndroidTest `
  -PTANG_KINH_CAC_API_BASE_URL=http://localhost:18080/api/v1/ `
  -Pandroid.testInstrumentationRunnerArguments.class=com.tangkinhcac.app.community.CommunityFlowTest
```

The test starts its own loopback API inside the emulator and does not call the real backend. Without that base-URL
override it is skipped. Rebuild normally afterward to restore the development API URL in the generated APK.
