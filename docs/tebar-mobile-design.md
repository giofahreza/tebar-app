# Tebar Mobile Client: Design

Status: **version 1 and phases 2–4 implemented** in `../mobile` (Android). Written 30 December 2026. Sections 13 and 14 list where the app differs from this plan.

A Kotlin mobile client for the [Tebar REST API](https://docs.tebar.app/api) that keeps data cached on the phone. It is an unofficial client: each user signs in with their own Tebar account.

Sources: [OpenAPI spec](https://api.tebar.app/v1/openapi.json) (the source of truth for request and response shapes), [API docs](https://docs.tebar.app/api), [terms](https://tebar.app/terms), [privacy policy](https://tebar.app/privacy). What was checked on the real service is listed in section 13.

## 1. Assumptions to confirm

Decided by the owner:

- Same app name, icon and style as `../content-ai`.
- Menu and pages follow what Tebar offers.
- Keep the calendar.

The rest were chosen for this draft, not requested. Change any that are wrong.

| # | Assumption | Why |
|---|---|---|
| A1 | Version 1 is home, calendar, posting and comments | The core daily loop. DMs, statistics and the rest come later. |
| A2 | Kotlin Multiplatform + Compose, Android first | Same stack as `../content-ai/mobile`; iOS stays possible. |
| A3 | Sign-in with a pasted API key | Simplest. "Sign in with Tebar" (OAuth) was added later, see section 14. |
| A4 | Offline reading; writes need a connection | Avoids duplicate or late posts from a send queue. |
| A5 | No server of our own | So no instant push notifications. |
| A6 | One Tebar workspace (the default profile) | Workspace switching is for agencies. |

The goal of the app, meaning what it should do that the web dashboard does not, is still open. It may change A1 and A5.

## 2. Features

### Version 1

| Feature | What the user can do | Offline |
|---|---|---|
| Sign in | Paste an API key, see which account and access level it has | Stays signed in |
| Home | Post status summary, comments needing a reply, accounts to reconnect, recent posts | View |
| Accounts | See connected social accounts and which need reconnecting | View |
| Calendar | Schedule, day, 3-day, week, month and history views of posts, filtered by account | View cached ranges |
| Post detail | Text, media, status per account, errors, links to the live post | View |
| Compose | Text, photos and videos, choose accounts, different text per account, publish now or schedule | Unsent text is kept |
| Manage posts | Edit or cancel a scheduled post, retry failed accounts | No |
| Comments | List needing a reply, reply, mark done, hide, like | View |
| Settings | Last sync time, clear cache, sign out | Yes |

### Later

| Phase | Features |
|---|---|
| 2 | Background checks with local notifications (new comments, failed posts), media library, ideas board |
| 3 | Instagram and Messenger DMs (paid plans), saved replies |
| 4 | Statistics, DM automations, short links, more per-platform posting options |

### Not planned

Billing, team members, AI agent and Knowledge setup (none found in the API). Connecting social accounts stays on the web dashboard.

### Posting options in version 1

Some platforms reject a post without extra fields, so version 1 needs these:

| Platform | Required | Note |
|---|---|---|
| YouTube | `title`, `made_for_kids` | Always ask the user for `made_for_kids`. |
| Pinterest | `board_id`, one photo | Boards from `GET /v1/accounts/{id}/pinterest/boards`. |
| TikTok | `privacy_level` (non-business accounts, direct posting) | Show the settings from `GET /v1/accounts/{id}/tiktok/creator-info` before posting. |
| X | none | Each post is charged from the Tebar balance. Show this before sending. |

Other options (polls, threads, Story format and so on) are phase 4. Check the spec for further platform rules before building Compose; the server validates every target before saving.

## 3. Look, menu and pages

Reference app: `../content-ai/mobile`. Below, `shared/` means `shared/src/commonMain/kotlin/us/qif/contentai/shared/`.

### 3.1 Name and icon

| Item | Value | Source in `content-ai/mobile` |
|---|---|---|
| App name | **Content AI** | `android:label` in `androidApp/src/main/AndroidManifest.xml`, `app_title` in `strings.xml` |
| Launcher icon | The same "iO" megaphone on purple | Copy `ic_launcher.png` from all five `androidApp/src/main/res/mipmap-*` folders |
| Application ID | **Must differ**, for example `us.qif.contentai.tebar` | The original is `us.qif.contentai`; reusing it would make one app overwrite the other |

With both apps installed, the phone shows two entries with the same name and icon.

### 3.2 Style

> Replaced: the five main pages now follow a newer design mockup. See section 15.

Copy the style as it is. No new colors, fonts or components where one already exists.

- Material 3, **dark theme only**, default typography.
- Colors (`ContentAiColors` in `shared/ContentAiApp.kt`):

| Role | Value | Role | Value |
|---|---|---|---|
| primary | `#8FD8CF` | onPrimary | `#003731` |
| secondary | `#FFB59A` | onSecondary | `#55200F` |
| tertiary | `#B8C6FF` | error | `#FFB4AB` |
| background | `#10181B` | onBackground | `#E1E9EB` |
| surface | `#151F22` | onSurface | `#E1E9EB` |
| surfaceVariant | `#26363A` | onSurfaceVariant | `#B8C8CC` |
| outline | `#87999D` | | |

- Rounded corners: 12 dp on cards and date chips, 8 dp on month cells.
- Layout: top bar with page title and actions; bottom bar on phones; side rail from 680 dp wide (the calendar keeps the bottom bar).
- Components from `shared/UiComponents.kt`: `PageIntro`, `AsyncContent`, `AccountPicker`, `PostCard`, `StatisticCard`, `ActionButton`, `ActionEmptyState`, `InlineActionNotice`, `ChoiceDropdown`, `FormTextField`, `ToggleRow`.
- Android activity theme: `@android:style/Theme.Material.Light.NoActionBar`, as in the original. Compose draws the dark theme over it.

### 3.3 Menu

Five bottom items, as in `content-ai`. The two that have no Tebar equivalent are replaced.

| `content-ai` | This app | Reason |
|---|---|---|
| Home | **Home** | Same role |
| Calendar | **Calendar** | Kept |
| Schedules (recurring workflows) | **Posts** | Tebar has scheduled posts, no recurring schedules in its API |
| Activity (workflow runs) | **Comments** | No runs in Tebar; comments need daily attention |
| Settings | **Settings** | Same role |

### 3.4 Pages

```
Connect (first run)
   │
   ▼
┌────────┬──────────┬────────┬──────────┬──────────┐
│ Home   │ Calendar │ Posts  │ Comments │ Settings │
└───┬────┴────┬─────┴───┬────┴────┬─────┴──────────┘
    │         │         │         └─ Comment detail + reply
    └─────────┴─────────┴─ Post detail ─ Compose (edit)
                        └─ Compose (new, "+" or "New Post")
```

| Page | Content | Top bar actions |
|---|---|---|
| Connect | API key field, or "Sign in with Tebar" | none |
| Home | Status chart, count cards, accounts to reconnect, recent posts | Notifications; the photo opens Statistics, Ideas and Media |
| Calendar | See 3.5 | Search, new post |
| Posts | Filters: All, Scheduled, Drafts, Published, Failed; account picker | Search, new post |
| Comments | Comments or Messages; Needs reply or Done; account picker | Search, tune menu |
| Settings | Account, access level, last update, connected accounts, saved replies, automations, short links, notifications, clear cache | Sign out, with a two-step confirmation |

Lists refresh by pulling down. "Failed" includes partly failed posts.

### 3.5 Calendar

Keep `shared/CalendarScreen.kt` and `shared/CalendarProjection.kt` in look and behaviour:

- Views: Schedule, Day, 3 days, Week, Month, History.
- Swipe left or right to move; Today button; tap a month day to open it; Back returns to month.
- Account picker including "All accounts", date strip, month legend, event cards.

What changes, because the data is different:

| `content-ai` | This app |
|---|---|
| Two event kinds: post and recurring schedule | Two event kinds: **published** and **scheduled** post |
| Legend: posts (tertiary), schedules (primary) | Legend: published (tertiary), scheduled (primary); failed uses the error color (section 15 changes the colours) |
| Tap a schedule to open its editor | Tap any event to open Post detail |
| Data from its own API | Data from the local database; History pages `GET /v1/posts?exclude_status=scheduled` |

## 4. Architecture

```
Compose screens
      │ observe
State holders
      │
Repositories ──── write ───► Tebar API (Ktor)
      │  ▲                        │
read  │  └──── refresh ───────────┘
      ▼
Local database + media files
```

**Rule:** screens read only from the local database. The network updates the database, and the screens follow. This gives instant startup and offline reading with one code path.

| Part | Choice | Reuse from `content-ai` |
|---|---|---|
| UI | Compose Multiplatform, Material 3 | Theme, navigation shell, shared components, calendar (section 3) |
| Network | Ktor client, kotlinx.serialization | Client setup and error mapping pattern |
| Secrets | Android Keystore / iOS Keychain | `SecureCredentialStore`, `AndroidCredentialStore` |
| Database | Room (new; SQLDelight is the alternative) | None, `content-ai` has no data cache |
| Images | Coil (new) with a disk cache | None |
| Background (phase 2) | WorkManager (Android) | None |


## 5. Local storage

### 5.1 What goes where

| Data | Where |
|---|---|
| API key | Keystore / Keychain only. Never in the database or logs. |
| Accounts, posts, comments, drafts, sync times | Database in app-private storage |
| Thumbnails and avatars | Image disk cache |
| Thumbnails of published posts | Kept as files, because Tebar can delete the media later |
| Full videos | Not cached |

Exclude the database and media files from Android cloud backup. The database is not encrypted in version 1; it relies on Android app sandboxing.

### 5.2 Tables

Each row keeps the server's JSON plus the few columns the sync rules need.

| Table | Key | Columns |
|---|---|---|
| `account` | `id` | `json` |
| `post` | `id` | `json`, `status`, `effectiveAt`, `fetchedAt` |
| `comment` | `id` | `json`, `accountId`, `replyStatus`, `commentedAt`, `fetchedAt` |
| `meta` | `key` | `value`: signed-in user, scopes, the unsent post, counts, last sync times |
| `item` (phases 2–4) | `kind`, `id` | `json`, `parent`, `position`, `fetchedAt`: media, ideas, messages, saved replies, statistics, automations, links |

The unsent post (one at a time) is local only and holds its media paths, uploaded media ids and idempotency key.

### 5.3 Sync rules

The API has **no "changed since" filter and no deletion feed**, so each resource has its own rule.

| Resource | Refresh when | How |
|---|---|---|
| Accounts | A screen that lists them opens, older than 5 minutes | Replace the whole list |
| Home | Home opened, older than 2 minutes (posts: 5), or the refresh button | `GET /v1/posts/counts`, `GET /v1/comments/counts`, and one `GET /v1/posts` for the newest posts; the chart and recent posts use cached posts |
| Calendar range | Range opened, older than 5 minutes, or pull | `GET /v1/posts?from=&to=` for the visible range (the API allows 45 days). Insert or update all results. |
| Posts tab | Tab opened, older than 5 minutes, or pull | `GET /v1/posts?status=`, follow `next_cursor` as the user scrolls |
| Server drafts | Posts tab, Drafts filter | `GET /v1/posts?status=draft` |
| Open comments | Comments tab, older than 2 minutes, or pull | `GET /v1/comments?status=open`, follow `next_cursor` |
| Done comments | User opens "Done" | Page on demand |
| One post or comment | Detail opened, or after a write | Fetch by id and update |

Removing stale rows:

- **Posts:** a cached post in the fetched range that is missing from the response is checked with `GET /v1/posts/{id}`. On `404`, delete it; otherwise update it. If a range returns the maximum of 500, split it and fetch again.
- **Open comments:** only after all pages load successfully, fetch each cached open comment that was missing with `GET /v1/comments/{id}` and update or delete it.
- **Accounts:** when an account disappears from the list, delete its posts' targets and its comments.
- A failed or partial refresh **never deletes anything**.

Old comments and published posts outside the visited ranges can be out of date. Each listing also rechecks a few cached posts that it should have held but did not. The main pages show "Last updated" beside a failed refresh, and Settings always shows it.

### 5.4 Retention

| Event | Action |
|---|---|
| Sign out | Delete the key, database, drafts and media files |
| Different account signs in | Same as sign out, before the first sync |
| Account disconnected | Delete its cached data |
| YouTube data not refreshed for 30 days | Delete it ([YouTube developer policy](https://developers.google.com/youtube/terms/developer-policies)) |
| Settings → Clear cache | Delete cached data and files; keep the key and unsent drafts |

## 6. Flows

### 6.1 Sign in

```mermaid
sequenceDiagram
    actor U as User
    participant A as App
    participant T as Tebar API
    U->>A: paste API key
    A->>T: GET /v1/me
    alt 200
        A->>A: store key securely
        A->>T: GET /v1/accounts
        A->>A: save to database, open Calendar
    else 401
        A->>U: key is not valid
    else 403 plan_required
        A->>U: API needs a paid plan or trial
    end
```

If the key is read-only (`auth.scopes` lacks `write`), hide all write actions.

### 6.2 Open a screen

```mermaid
flowchart LR
    A[Open screen] --> B[Show cached data]
    B --> C{Stale or pulled?}
    C -- no --> D[Done]
    C -- yes --> E[Call API]
    E -- ok --> F[Update database, screen updates]
    E -- offline or error --> G[Keep cache, show last updated time]
```

### 6.3 Compose and schedule

```mermaid
sequenceDiagram
    actor U as User
    participant A as App
    participant T as Tebar API
    U->>A: write text, pick media and accounts
    A->>A: save compose_draft
    U->>A: Schedule
    loop each media file not yet uploaded
        A->>T: upload (see 6.4)
        T-->>A: media id
        A->>A: remember media id in draft
    end
    A->>A: create Idempotency-Key, save it
    A->>T: POST /v1/posts
    alt 200 or 201
        A->>A: save post, delete draft
    else timeout or no answer
        A->>T: retry with the SAME key and body
    else 400 / 403 / 422
        A->>U: show the error on the field or account
    end
```

- The key is created once per send attempt and stored, so a retry after the app is killed cannot create a second post.
- If the user edits the post after a failed attempt, create a new key. The same key with a different body returns `409 idempotency_conflict`.
- Pick times in the phone's time zone; they are sent and received as UTC.

### 6.4 Media upload

| File | Method |
|---|---|
| Photo (JPEG/PNG, up to 8 MB) | `POST /v1/media/upload?name=` with the raw bytes |
| Video | `POST /v1/media/uploads`, `PUT /v1/media/{id}/parts/{part}`, `POST /v1/media/{id}/complete` |

- Parts are 1-based. All but the last are exactly `part_size` bytes.
- `complete` is safe to call again. `409 media_processing` means wait and retry.
- Convert unsupported formats such as HEIC or WebP to JPEG before uploading.
- Stream large files; never load a whole video into memory.

### 6.5 Reply to a comment

```mermaid
sequenceDiagram
    actor U as User
    participant A as App
    participant T as Tebar API
    U->>A: send reply
    A->>T: POST /v1/comments/{id}/reply
    alt 200
        A->>A: update the comment
    else no answer
        A->>T: GET /v1/comments/{id}
        A->>U: show whether the reply is there before allowing resend
    end
```

No duplicate protection is documented for text replies, so **never retry them automatically**. Replies with media are Threads only, return `202`, and are followed with `GET /v1/replies/{id}` (phase 2 or later).

### 6.6 Background check (phase 2)

WorkManager runs no more often than every 15 minutes. It calls `GET /v1/comments/counts` and `GET /v1/posts?status=failed`, then shows a local notification for what is new. Android may delay it. Instant push would need a relay server that receives Tebar webhooks and sends FCM messages.

## 7. Endpoints used

Base URL `https://api.tebar.app`. Header on every call: `Authorization: Bearer <key>`. JSON is `snake_case`. Lists return `{ data, next_cursor }`.

### Version 1

| Method | Path | Scope | Used for |
|---|---|---|---|
| GET | `/v1/me` | read | Check the key and its access |
| GET | `/v1/accounts` | read | Account list |
| GET | `/v1/accounts/{id}/publishing-limit` | read | Posting quota in Compose |
| GET | `/v1/accounts/{id}/pinterest/boards` | read | Board picker |
| GET | `/v1/accounts/{id}/tiktok/creator-info` | read | TikTok settings |
| GET | `/v1/posts` | read | Home, calendar, Posts tab, drafts |
| GET | `/v1/posts/counts` | read | Scheduled count on Home |
| GET | `/v1/posts/{id}` | read | Post detail, status after publish |
| POST | `/v1/posts` | write | Publish, schedule |
| PATCH | `/v1/posts/{id}` | write | Edit scheduled, draft or failed post |
| DELETE | `/v1/posts/{id}` | write | Cancel |
| POST | `/v1/posts/{id}/retry` | write | Retry failed accounts |
| POST | `/v1/media/upload` | write | Upload a photo |
| POST | `/v1/media/uploads` | write | Start a video upload |
| PUT | `/v1/media/{id}/parts/{part}` | write | Upload one part |
| POST | `/v1/media/{id}/complete` | write | Finish a video upload |
| GET | `/v1/comments` | read | Comment list |
| GET | `/v1/comments/{id}` | read | Comment detail and recheck |
| GET | `/v1/comments/counts` | read | Badge |
| POST | `/v1/comments/{id}/reply` | write | Reply |
| PATCH | `/v1/comments/{id}` | write | Change reply status |
| POST | `/v1/comments/{id}/hide` | write | Hide or unhide |
| POST | `/v1/comments/{id}/like` | write | Like (Facebook Page, TikTok business) |
| POST | `/v1/comments/sync` | read | "Load latest" button (once a minute) |
| GET | `/v1/comments/sync` | read | Poll when sync returns `202` |

### Later phases

| Area | Paths |
|---|---|
| Media library | `/v1/media`, `/v1/media/{id}` (delete), `/v1/media/usage`, `/v1/media/from-url` |
| Ideas | `/v1/ideas/board`, `/v1/ideas`, `/v1/idea-columns` |
| DMs | `/v1/inbox/conversations`, `/v1/inbox/conversations/{id}/messages`, `/v1/inbox/saved-replies` |
| Statistics | `/v1/insights/summary`, `/v1/accounts/{id}/post-insights`, `/v1/accounts/{id}/posts` |
| Automations, links | `/v1/automations`, `/v1/links` |

## 8. Errors and limits

Errors are `{ "error": { "code", "message", "details" } }`. Decide behaviour on `code`, which is stable, not on `message`.

| Response | App behaviour |
|---|---|
| `401` | Ask for the key again. Keep the cache until a different account signs in. |
| `403 plan_required` | Explain that the API needs a paid plan. Cache stays readable. |
| `403 insufficient_scope` | Hide write actions. |
| `403 account_suspended` | Read and delete only. |
| `422 account_expired` | Mark the account "reconnect on web". |
| `429` | Wait for `Retry-After`. |
| Post target `failed` | Show `error_message`, offer retry. |
| Post target `pending` with `retry_after` | Show "waiting for platform limit", not failed. |

The rate limit is 60 requests a minute plus 5 per active social account, shared by all keys and AI connections of the Tebar user. A normal refresh uses about five.

## 9. Security and terms

- Ask for a read and write key only if the user wants to post; a read key works for viewing.
- Never log the key or comment text. Treat comment text as untrusted: show it as plain text.
- Talk to Tebar directly over HTTPS. The app sends no data anywhere else.
- Tebar's terms allow your own app on its API. Do not share keys, present the app as official, or hide that it runs on Tebar.
- Publishing to an app store needs its own privacy policy.

## 10. Open questions and risks

| Item | How to settle it |
|---|---|
| What should the app do that the dashboard does not? | Product decision |
| Do real responses match the spec? | Call the read endpoints with a trial key before writing models |
| Does OAuth accept an app redirect link? | **Yes.** The real service registered a client with `us.qif.contentai.tebar://oauth` and forwarded the authorize request to its consent page. |
| Are `from`/`to` matched on `scheduled_at`, else `created_at`? | **Answered by the spec:** `scheduled_at`, else `queued_at`, else `created_at` |
| Can text replies be duplicated on resend? | Ask Tebar support, or test on your own post |
| The API may change | Ignore unknown JSON fields and unknown status values |

## 11. Version 1 is done when

1. A valid key signs in; an invalid key shows a clear error.
2. Home, calendar, posts and comments open from cache in airplane mode.
3. A post with a photo can be scheduled and appears on the Tebar dashboard.
4. Killing the app or losing the network during send never creates a second post.
5. A comment reply appears on the platform.
6. A post deleted on the dashboard disappears from the app after refresh.
7. Sign out leaves no cached data on the phone.
8. Name, icon, colors and layout match `content-ai` side by side, and both apps can be installed together.
9. All six calendar views and swiping work as in `content-ai`.

## 12. Build order

1. Project skeleton with the `content-ai` theme, icon and navigation shell; sign in; accounts.
2. Database, sync rules, calendar, post detail, then Home and Posts.
3. Compose, media upload, post management.
4. Comments.
5. Offline, retention and error checks against section 11.

## 13. Differences in the built version 1

| Plan | Built | Why |
|---|---|---|
| Posting quota in Compose | Shown when the platform reports one | The spec does not define the response. Both shapes the app reads (`used`/`limit`, and Meta's `quota_usage`/`quota_total`) are assumptions; LinkedIn and TikTok answer `422 not_supported`. |
| Pull to refresh | Pull to refresh on the main lists | See section 15. |
| iOS stays possible | No iOS target declared | It cannot be built on this Linux machine. |
| Same as `content-ai`: Android 8 and up | Android 9 and up | Photo conversion uses `ImageDecoder`. |
| `content-ai` shows times in Asia/Jakarta | The phone's time zone | Users may be anywhere. |
| `422 account_expired` marks the account | The server's message is shown; the next account refresh marks it | |
| `429` waits for `Retry-After` | The wait time is shown; nothing retries by itself | |

### Checked against the real service (31 December 2026)

| Done criterion | Result |
|---|---|
| 3. Photo post scheduled and visible on Tebar | **Passed.** Scheduled with a photo from the app on LinkedIn, then canceled from the app. |
| 5. Comment reply appears on the platform | **Not tested.** The connected accounts have no comments. LinkedIn personal profiles provide none, so this needs a comment on a TikTok post. |

Also passed on the real service: every read screen, and creating and deleting a saved reply, an idea, a short link and a media file. Video upload and immediate publishing were not tried.

## 14. Phases 2–4 as built

All four phases share the rules of version 1: screens read the cache, writes go to the API and then the cache, and a failed or partial refresh deletes nothing. The database moved to version 2 with a migration that only adds the `item` table, so an unsent post survives the update.

| Phase | Built |
|---|---|
| 2 | Optional notifications for new comments and failed posts (off by default, in Settings); media library with "Add to post"; ideas board with "Write post" |
| 3 | DMs behind a "Messages" switch on Comments (read, reply, open or done); saved replies, also pickable while replying |
| 4 | Statistics; automations (list, on/off, create, edit, delete, recent runs); short links with clicks; optional posting settings per platform under "More options" |

New pages open from: Statistics, Ideas and Media from the photo on Home (section 15); Saved replies, Automations and Short links from Settings.

### Limits

| Area | Limit |
|---|---|
| Notifications | Android runs the check about every 15 minutes and may delay it, and only on a network it considers working. New comments are found by a rise in the open count, so one new comment and one handled between two checks go unnoticed. Partly failed posts count as failed. The first check only sets the starting point. Notifications show counts, never comment text. |
| DMs | Text, photos and videos can be sent; a failed message can be resent. Received attachments are named, not shown. |
| Comment replies with media | Threads only. The app waits up to two minutes for the result, then says the reply is queued. |
| Automations | All trigger and action settings of the spec that have a form: chosen posts, wordings, buttons, cards, follow step, public replies. Timing, reactions and `post_target` scopes set on the web are kept but cannot be edited. |
| Posting options | The options the spec lists per platform. |
| Plans | DMs, automations and links may need a paid plan. The app shows a message when Tebar refuses. |
| Sign-in | API key, or "Sign in with Tebar" (OAuth with PKCE, redirect `us.qif.contentai.tebar://oauth`). A new client is registered at each sign-in. |
| Suspended account | Writing is turned off after Tebar says so; deleting and canceling stay. |

### Verification

| Check | Result |
|---|---|
| Unit tests | All pass |
| Android emulator (API 30), against a local fake server | Sign-in with key and browser, token renewal, sign-out, upgrade from version 1 with an unsent post, comments and a photo reply, DMs, saved replies, statistics, automations, short links, ideas, media, composing and scheduling, editing and canceling, the calendar views and swiping, offline, suspended account, and both notifications |
| Sign out leaves no data | Passed: no cached text in the database files afterwards |
| Real service | See section 13. No DM, automation, comment reply or publish was tried there. |
| Real "Sign in with Tebar" | Client registration accepted and the authorize page reached. **Completing it needs the owner's login, so it is untested.** |
| Android emulator, further checks | Killing the app in the middle of a send (one post, same idempotency key), video upload in parts, tablet layout, and the notification permission prompt on Android 13 (deny and allow) |
| Not covered | A physical phone, and a side-by-side comparison with Content AI (criterion 8), whose source was not available |

## 15. Design revamp

The five main pages follow a mockup supplied on 31 December 2026, which replaces the `content-ai` look (sections 3.2, 3.3 and criterion 8). It was compared screen by screen on an emulator at 1080 × 2368, density 440.

- Dark navy with a violet accent (`ui/Theme.kt`); shared pieces in `ui/Chrome.kt`.
- Each main page has its own header. Lists refresh by pulling down.
- Statistics, Ideas and Media open from the photo on Home. Sign out is only in Settings.
- Posts has an "All" filter and opens on it. Posts, comments and the calendar can be searched, within what is on the phone.
- Calendar: Month and Week tabs; the "Schedule" chip holds Schedule, History, 3 days and Day. Tapping the month name goes back to today.
- "Connect Account" opens the Tebar dashboard, because the API cannot connect an account for the signed-in user.
- "Last updated" now appears on the main pages only next to a failed refresh.

Icons are drawn to match in `ui/LineIcons.kt`. Where the app differs from the mockup on purpose: month-grid dots use the legend's colours so failed posts stand out, the mockup's misspelled words are spelled correctly, and the status and gesture bars are Android's own. Fonts and fine detail are not pixel-identical.

## 16. Add from link

The composer can attach a file by web address (`POST /v1/media/from-url`), for example from Google Drive. A Drive share link is turned into the direct download address (`model/MediaLink.kt`). The file must be shared with anyone who has the link. Tebar still keeps its own copy, and the plan's video size limit applies. A real Drive file has not been tried.

## 17. Status on December 31, 2026

- The user accepted the redesign as it is; the remaining differences from the mockup need no further work.
- The user accepted that items only they can test stay untested for now: publishing, replying, DMs and running an automation on the real service, real sign-in on a phone, a real Google Drive file, and the comparison with Content AI.
- Fixed: comment reply automations now send `timing` (30 s to 2 min); the real service refuses them without it.

## 18. Behaviour added after checking this document against the app

| Area | Behaviour |
|---|---|
| History (calendar) | Every post that is no longer waiting to be sent, including today's. |
| Deleted on the web | A listing rechecks up to 10 cached posts it should have held; the ones Tebar no longer knows are removed. |
| 30-day limit for YouTube data | Applied at sign-in, at app start and each time Home refreshes. |
| Removed account | Its automation runs are removed too. An unsent post shows it as "Removed account", tap to take it out. |
| TikTok | Shows what is turned off in the creator's settings and the longest video. Posting is blocked when TikTok says the account cannot post. |
| Errors | An error that names an account is shown under that account. A key that may only read switches the app to read only. |
| Photos and files | A photo over 8 MB and a file that cannot be read are reported. Local copies are deleted once no longer needed. |
| Repeating a send | A send that got no answer can be repeated after its scheduled time has passed, without making a second post. |
| Failed posts | The edit button reads "Save and send again", because saving sends the post again. |
| Messages | Pull to refresh. |
| Settings | Shows the access level and the last update time. |

An unsent direct message is kept when the cache is cleared, like an unsent post.
