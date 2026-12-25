# System Architecture

Status: **approved by the owner on 2026-12-22**, including decisions O1–O9. Scope comes from `MVP.md`, visual direction from `DESIGN.md`. Versions and evidence labels are defined in `TECH_STACK.md`. Hosting is in `DEPLOYMENT.md`. Scenarios and tests are in `IMPLEMENTATION_PLAN.md`.

Decision markers: **[C]** confirmed requirement from the brief, **[E]** engineering decision we own, **[O]** owner decision, approved (listed in section 14).

## 1. Overview

One Spring Boot application, one PostgreSQL database and one static web app. Cloudflare serves the web app and is the only way in. PostgreSQL decides who is paired, blocked or connected. The application process holds live sockets and the text of current stranger chats, and nothing else that matters.

```mermaid
flowchart LR
  B[Browser<br/>static web app]
  subgraph CF[Cloudflare edge]
    S[Static assets]
    T[Tunnel route<br/>/api/* and /ws]
    X[Access<br/>ops hostname]
  end
  subgraph FLY[Fly.io private network, one region]
    C[cloudflared]
    subgraph APP[Spring Boot app, one active instance]
      R[realtime]
      D[domain modules]
      M[(memory: sockets,<br/>live chat text,<br/>rate limits)]
    end
    P[(PostgreSQL 18)]
  end
  G[Grafana Cloud<br/>alerts]
  B -- HTTPS --> S
  B -- HTTPS and WSS --> T
  O[Moderator] -- HTTPS --> X
  T --> C
  X --> C
  C -- HTTP and WS --> R
  R --> D
  D --- M
  D --> P
  G -. reads metrics .-> FLY
```

| Component | Owns | Does not own |
| --- | --- | --- |
| Web app | Rendering, the transcript of the current tab, retry of unacknowledged sends | Any permission, expiry or matching rule |
| Cloudflare | DNS, public TLS, static files, coarse IP rate limit, moderator sign-in | Application state |
| Spring Boot app | Sockets, live stranger-chat text, all rules, scheduled deletion | Durable truth about pairs |
| PostgreSQL | Principals, queue, active-chat records, recents, requests, connections, blocks, connected messages, reports | Stranger-chat text, except report evidence |

## 2. Audit of the original documents

| # | Finding | Type | Consequence | Resolution and location |
| --- | --- | --- | --- | --- |
| F1 | `MVP.md` 4.8 says a blocked pair "must never be matched again", while 4.1 requires anonymity without accounts. Someone who clears cookies is a new principal. | Contradiction | The promise cannot be kept literally without identity checks or fingerprinting, both of which are excluded | Exact guarantee in section 5; owner decision O1 |
| F2 | `MVP.md` 5 wants no stranger messages after a chat ends, while 4.8 wants reports with evidence. An abuser can send abuse and end the chat instantly. | Contradiction | Strict deletion lets abusers erase the evidence | Five-minute in-memory hold, usable only by a report; section 9; owner decision O3 |
| F3 | Expiry must be enforced by the system, but point-in-time backups keep deleted rows for days. | Missing failure behaviour | "Expired" content would return after a restore | Unlogged table and absolute expiry timestamps; section 10 |
| F4 | `DEPLOYMENT.md` 5 says not to rely on memory for state that must survive restarts, while stranger text must not be stored. | Apparent contradiction | None once split: pairing survives in the database, text is deliberately lost | Sections 6 and 7 |
| F5 | The original plan put reporting and abuse controls in Phase 4, after matching, chat and connections. | Sequencing gap | A test audience could be exposed without safety tools | Blocking and reporting move into Phase 2; `IMPLEMENTATION_PLAN.md` |
| F6 | Always-on matching with few visitors usually finds nobody. | Open choice | An empty waiting screen is the likeliest first impression | Section 6 quantifies it; owner decision O5 |
| F7 | Connection labels, request expiry, message lifetime, report retention and limits were undecided. | Open choice | Cannot build consistently | Sections 8 to 11; owner decisions O2, O3, O6 |
| F8 | The brief does not mention age, terms, or who handles reports. | Missing requirement | A public anonymous chat has legal and safety duties that code cannot settle | Owner decisions O8 and O9 |
| F9 | Warm Bone on Terracotta measures 3.45:1. | Missing constraint | Small button labels would fail accessibility | Pairing rules in `TECH_STACK.md` section 5; the palette is unchanged |

## 3. Fixed parameters

This is the only place these values are defined. Other documents and code configuration refer to them by name.

| Name | Value | Marker | Reason and downside |
| --- | --- | --- | --- |
| `session.idle` | 30 days | O4 | Returning users keep recents and connections. Longer means more stored data |
| `session.absolute` | 180 days | O4 | Bounds how long one pseudonymous history exists. Connections end then |
| `socket.ping` / `socket.dead` | 20 s / 50 s | E | Two missed pings before we give up; stays under Cloudflare's idle close, whose length is not published for non-Enterprise plans (commonly reported as 100 s) |
| `chat.reconnect_grace` | 60 s | E | Survives an app switch or network change. The partner can leave at any time |
| `chat.restart_grace` | 120 s | E | Covers a deploy. Counted from when the new instance is ready |
| `chat.idle_end` | 15 min without a message | E | Clears abandoned tabs |
| `chat.buffer` | last 50 messages, in memory | E | Refresh and reconnect. Older text is not replayed |
| `chat.report_hold` | 5 min after end, in memory | O3 | See section 9 |
| `queue.max_wait` | 3 min | E | Then an explicit "no one right now" with one tap to continue. Removes absent visitors |
| `match.rematch_cooldown` | 5 min | O5 | Prevents skipping back into the same person. Can mean a wait when only two people are online |
| `recent.max` / `recent.ttl` | 5 / 7 days | C / O4 | |
| `request.ttl` | 48 h | O6 | Reaches someone who returns the next day |
| `connection.max` | 20 per person | E | Keeps this from becoming a social network |
| `connection_message.ttl` | 24 h | O2 | See section 8 |
| `connection_message.max` | 200 unexpired per connection | E | Bounds storage; the oldest is dropped first |
| `message.max` | 1,000 code points, 16 KiB frame | E | |
| `evidence.max` / `evidence.ttl` | last 20 messages / 30 days | O3 | |
| `report.ttl` / `audit.ttl` | 90 / 180 days | O3 | Text is gone after 30 days; the outcome remains to spot repeats |
| `ended_chat.ttl` | 1 h | E | Needed for rematch cooldown and report hold |
| `presence.min_shown` | 10 people | O7 | Below this the count is hidden |
| `purge.interval` | 60 s | E | Physical deletion lag, never access lag |

**Clock.** The active application instance's UTC clock is the single authority. It is injected as `java.time.Clock`, so tests control it. Every expiry is written once as an absolute `expires_at`. Access is allowed only while `now < expires_at`; at equality it is expired. The browser corrects its display timers using the server time in `session.ready`.

## 4. Application structure

Repository layout: `server/` (Maven), `web/` (Vite), `contract/` (shared JSON examples), `deploy/` (container and host configuration), documents at the root.

The base Java package is `app`, which does not depend on the provisional product name. The displayed name comes from one constant in the web app and one server property.

```mermaid
flowchart TD
  realtime --> matching
  realtime --> chat
  realtime --> people
  matching --> chat
  matching --> connections
  chat --> people
  connections --> chat
  connections --> people
  safety --> chat
  safety --> connections
  safety --> people
  matching --> people
  chat --> platform
  people --> platform
  connections --> platform
  safety --> platform
  realtime --> platform
```

| Package | Responsibility |
| --- | --- |
| `app.platform` | Clock, configuration, error shape, session cookie filter, origin check, rate limiter, relationship lock, instance lease, the `ClientPush` interface, purge scheduler |
| `app.people` | Principals, sessions, identities, suspension, block lookup |
| `app.chat` | Live chat text and state, chat records, recents |
| `app.matching` | Queue and pairing |
| `app.connections` | Requests, connections, connected messages |
| `app.safety` | Blocking, reports, evidence, moderator endpoints |
| `app.realtime` | WebSocket endpoint, socket registry, presence; implements `ClientPush` |

Rules, enforced by ArchUnit: no cycles; only the arrows above; domain packages never import Spring WebSocket types; each package has a public service and package-private internals. Domain code sends events through `ClientPush`, which is a genuine boundary because `realtime` depends on the domain and not the reverse.

## 5. Sessions and identity

Four separate things that must not be confused:

| Concept | What it is | Changes when |
| --- | --- | --- |
| Principal | Random server-side ID for "this browser profile". Never sent to other people | Cookie lost or session expired |
| Session credential | 256-bit random token in a cookie. Only its SHA-256 hash is stored | Never rotated; replaced with a new principal |
| Display identity | Current name and avatar | The person changes it from home |
| Encounter snapshot | Copy of name and avatar taken at match time | Never |

**Creation.** No cookie is set for reading the landing page. `POST /api/session` runs when the visitor presses Start. The cookie is `__Host-sid; Secure; HttpOnly; SameSite=Lax; Path=/`.

**Renewal and expiry.** Use extends `session.idle`, written at most hourly. `session.absolute` never extends. On expiry the principal is deleted, and with it recents, requests, connections, messages and its blocks. The token is not rotated: rotation with several tabs and lost responses logs people out, and the token is unreadable to scripts.

**Changing identity.** Only from home, only while neither queued nor chatting (otherwise 409). Existing snapshots stay unchanged.

**Names [O7].** Names are generated from a curated list and can be shuffled or picked, not typed. The server validates them against the same list. This removes abusive names as a moderation problem. The cost is less expression, and two people may share a name.

**Tabs.** All tabs share one principal. One tab is live at a time: the newest connection takes over, the older tab closes with code 4009 and shows "Open in another tab" with a "Use here" button. A superseded tab never reconnects by itself, so tabs cannot fight. Sends from a superseded socket are refused.

**Refresh or lost memory.** The page asks for state and is returned to the current chat or queue. The server replays up to `chat.buffer`.

### Exactly who a block covers [O1]

A block is stored between two principals, in both directions, with no expiry of its own. While both principals exist they can never be matched, request, connect or message. If either principal is deleted, that principal can never return, so removing the row does not reopen the pair.

**Gap:** if either person clears cookies, uses another browser or device, or private browsing, the server sees a new principal and the two humans can meet again. The approved wording is: *"You won't be matched with this person again on this browser. If either of you clears site data or uses another device, we can't recognise you."* Closing the gap needs accounts (excluded), fingerprinting (invasive) or IP matching (would block whole campuses). None is recommended.

## 6. Matching

**Immediate, always on [O5].** No launch window is built. The brief left this open, and the honest risk is an empty room. If visitors press Start at a steady random rate and wait up to `queue.max_wait`, the chance that someone else arrives in time is `1 - e^(-3r)`:

| Starts per minute (`r`) | 0.2 | 0.5 | 1 |
| --- | --- | --- | --- |
| Chance of a match | 45% | 78% | 95% |

So the product feels alive at about 60 starts per hour. The owner can concentrate visitors by announcing a time. That needs no code.

**Policy.** First come, first served. Eligible means: live socket, not suspended, not self, not blocked in either direction, not already connected to each other, and not paired with each other within `match.rematch_cooldown`. Order is `enqueued_at`, then principal ID.

**Atomicity.** Every operation that changes who may talk to whom runs in one database transaction that first takes the *relationship lock*, `pg_advisory_xact_lock`. That covers join, leave, end, block, send request, accept, decline and remove connection. These operations are therefore totally ordered. Stranger messages do not take it.

Joining does the following in that transaction:

1. If the principal has an active chat, return it. If queued, return the waiting state. This makes retries harmless.
2. Select the oldest eligible queue entry.
3. If found: delete both queue entries, insert the chat with both snapshots, commit, then notify. If not: insert a queue entry.

Backstops hold even if the lock is ever forgotten: a partial unique index allows one active chat per principal, a check constraint forbids self-pairs, and the queue has one row per principal. One global lock is chosen over row locking because it is easy to reason about; section 12 gives its limit.

**Leaving the queue.** Cancel, socket close, and `queue.max_wait` all delete the entry. A reconnecting client that was searching joins again and loses its place. A partner whose connection just died can be matched for up to `socket.dead`; the other person sees "reconnecting" and can move on.

**One active instance.** An instance must hold a session-level advisory lock (the *lease*) on a dedicated direct connection before it accepts sockets or matches. A second instance waits as a standby and reports not ready. If the lease connection fails, the instance stops matching at once and retries for 30 s while existing chats keep relaying. If it cannot get the lease back, or another instance holds it, it closes its sockets with code 1012.

**Restart and deploy.** The old instance sends `server.draining`, closes sockets with code 1012 and exits, releasing the lease. The new one clears the queue, purges expired rows, gives every active chat `chat.restart_grace`, then becomes ready. Clients reconnect with random backoff. The conversation continues, but the server's text buffer is gone.

## 7. Stranger chat

```mermaid
sequenceDiagram
  participant A as Browser A
  participant S as App
  participant DB as PostgreSQL
  participant B as Browser B
  A->>S: queue.join
  S->>DB: lock, no candidate, insert queue entry
  S-->>A: queue.waiting
  B->>S: queue.join
  S->>DB: lock, take A, insert chat, commit
  S-->>A: chat.matched
  S-->>B: chat.matched
  A->>S: chat.send (clientMessageId m1)
  S-->>B: chat.message (seq 1)
  S-->>A: chat.accepted (m1, seq 1)
  Note over B: network drops
  S-->>A: chat.partner (reconnecting, deadline)
  A->>S: chat.send (m2)
  S-->>A: chat.accepted (m2, seq 2)
  B->>S: new socket, chat.resume (lastSeq 1)
  S-->>B: chat.resumed, then chat.message (seq 2)
  S-->>A: chat.partner (connected)
```

**Where text lives.** Only in application memory (`chat.buffer`) and in the two open pages. It is not written to browser storage.

**Order and delivery.** The server gives each chat an increasing `seq` under a per-chat lock. `chat.accepted` means "the server has it", not "they read it", and the UI says "Sent", never "Read" or "Delivered".

**Retry.** The client resends an unacknowledged message with the same `clientMessageId` after 10 s and on reconnect. The server remembers the last 200 IDs per sender and answers a repeat with the original `seq`. After a restart that memory is gone, so the receiving page also drops repeated IDs.

**What can be lost.** Messages older than the buffer after a refresh; accepted messages that had not reached a disconnected partner when the server restarts; anything unsent when a page closes. If replay is incomplete, `chat.resumed` carries `gap: true` and the page shows "Some messages may be missing".

**Stale events.** Every chat event carries `chatId`. The server rejects any that is not the sender's current active chat, and takes the sender from the socket and never from the payload. The page ignores events for any other `chatId`.

**Ending.** Skip, end, block, idle, or grace timeout all follow one procedure:

1. Under the chat lock, mark the chat closing. Sends are now refused and nothing more is relayed.
2. Commit the database change: chat ended, recents updated, block row if any.
3. Tell both sides, then move the text into `chat.report_hold`.

If the commit fails, the chat reopens and the caller gets an error. So once a person sees "ended" or "blocked", no later message can arrive from that chat. The other person sees "Your chat has ended" in every case, never the reason.

**Backpressure.** Each socket has a 64 KB outgoing buffer and a 10 s send limit. A slow socket is closed and must resume.

## 8. Recents, requests and connections

**Recents.** An ended chat enters both lists if at least one message was accepted. So an accidental skip after "hi" is recoverable, while an instant skip with nothing said is not listed. One entry per partner: meeting again moves the entry to the top with the newest snapshot. A sixth distinct partner evicts the oldest. Entries also expire at `recent.ttl`. Skipping has no effect on eligibility; blocking removes the entry from both lists.

**Requests [O6].**

| Rule | Behaviour |
| --- | --- |
| Who can send | Anyone with the partner in their recents, no block, not already connected |
| How often | One per encounter in each direction. After decline or expiry, only a new encounter makes a new request possible |
| After eviction | A sent request survives. The recipient sees the sender's snapshot from that encounter |
| Crossed requests | The second person's request is treated as acceptance |
| Decline | The sender keeps seeing "Request sent" until it expires. They are not told. If the person who declined later asks too, that is both people's consent and connects them |
| Expiry | The sender sees "No response". The recipient's copy disappears |
| Acceptance | Creates the connection in the same transaction that checks blocks. Both are told |

**Labels.** The smallest clear design: a connection keeps both encounter snapshots and has no custom labels **[O6]**. Later identity changes do not appear, so an old connection cannot be linked to someone's new name.

**Block against accept.** Both take the relationship lock, so one is fully first. Accept first: the connection exists briefly, then the block deletes it and its messages. Block first: accept finds the request gone and returns `not_available`. A send racing a block either commits first and is deleted with the connection, or fails on the foreign key. Both orders were probed.

```mermaid
sequenceDiagram
  participant A as A accepts
  participant DB as PostgreSQL
  participant B as B blocks
  B->>DB: take relationship lock
  A->>DB: wait for lock
  B->>DB: insert block, delete request, connection, recents
  B->>DB: commit
  DB-->>A: lock granted
  A->>DB: request missing
  A-->>A: 409 not_available
```

**Connected messages, 24 hours [O2].** The clock starts when the server stores the message, separately for each message, whether or not it was read. Two hours was the example in the brief, but two anonymous people are rarely online in the same two hours, so most messages would vanish unread. Twenty-four hours allows "I'll reply tomorrow". The cost is up to a day of readable text on the server.

Reads, live delivery and replays all check `expires_at` at that moment. Open pages remove a message at its expiry. Cleanup every `purge.interval` only reclaims space: if cleanup is down, access still ends on time. Messages may disappear early after a database crash (section 10), and the interface says "kept for up to 24 hours".

A connection lasts until either person removes it, blocks, or their session expires. The interface does not show whether a connected person is online or has read anything.

## 9. Reports and moderation

**Evidence is taken from the server's copy, never from the reporter's upload.** For a stranger chat that is the in-memory buffer. For a connection it is the unexpired rows.

A report stores: category, optional note (500 characters), both principal IDs, both snapshots, times, and the last `evidence.max` messages from both sides of that conversation. Before sending, the page states that these messages will be shared with moderators. No IP address is stored. "Report and block" is one action.

**Why hold text for five minutes after the end [O3].** Without it, sending abuse and pressing End removes the proof. The held text is in memory only, cannot be read by either person, is used only if one of them files a report, and is then discarded. After the hold, a report contains no text.

| Moment of report | Evidence |
| --- | --- |
| During the chat | Last 20 messages at that moment |
| Report first, end second (or the reverse) within 5 min | The same last 20 messages; both read the same held buffer under the chat lock |
| More than 5 min after end, or after a server restart | Category, note, identities and times only. The page says text is no longer available |
| After a connected message expired | Unexpired messages only |

The evidence copy and report are written in one transaction with an idempotency key, so a retry does not create a second report. Other conversations are never included.

**Review.** A single plain page on a separate hostname behind Cloudflare Access lists open reports, shows one report, and offers: dismiss, suspend for 24 hours, suspend until the session expires. It is not a console: no search, no user browsing, no live chat access. The app verifies the Access token itself, and every view and action is recorded with the moderator's sign-in address. Someone with direct database credentials could bypass this log, so those are limited to the operators named in `DEPLOYMENT.md`.

**Automatic restriction.** Three different reporters within 24 hours pause a person's matching for 24 hours pending review. Risk: a group could abuse this, so each reporter must have actually chatted with the person, and a moderator can lift it.

**Honest limit.** Suspension attaches to a principal, so clearing cookies evades it. Session-creation limits slow repeat offenders but do not stop them. If evasion becomes common, the prepared next step is Cloudflare Turnstile on `POST /api/session`.

## 10. Data model and lifecycle

Key constraints (types shortened):

```sql
principal(id uuid pk, token_hash bytea unique, name, avatar,
          created_at, idle_expires_at, absolute_expires_at, suspended_until)
queue_entry(principal_id uuid pk, enqueued_at)
chat(id uuid pk, low_id, high_id, started_at, ended_at, end_reason,
     check (low_id < high_id))
chat_member(chat_id, principal_id, name, avatar, active bool, pk (chat_id, principal_id))
recent(owner_id, partner_id, encounter_id, partner_name, partner_avatar,
       own_name, own_avatar, requested_at, ended_at, expires_at,
       pk (owner_id, partner_id))
connection_request(id uuid pk, low_id, high_id, sender_id, encounter_id, snapshots,
                   created_at, declined_at, expires_at, unique (sender_id, encounter_id))
connection(id uuid pk, low_id, high_id, snapshots, created_at, unique (low_id, high_id))
block(low_id, high_id, blocker_id, created_at, pk (low_id, high_id, blocker_id))
report(id uuid pk, reporter_id, request_id, reported_id, source, category, note,
       names, has_text, state, created_at, expires_at,   -- no foreign key to principal
       unique (reporter_id, request_id))
report_evidence(report_id, ordinal, from_reported bool, body, sent_at, expires_at)
report_audit(id, report_id, moderator, action, at, expires_at)

create unlogged table connection_message(
  id uuid pk, connection_id uuid references connection on delete cascade,
  sender_id, client_message_id, body, created_at, expires_at,
  unique (connection_id, sender_id, client_message_id));

create unique index one_active_chat  on chat_member(principal_id) where active;
create unique index one_open_request on connection_request(low_id, high_id)
  where declined_at is null;
create index queue_order   on queue_entry(enqueued_at, principal_id);
create index recent_order  on recent(owner_id, ended_at desc);
create index rematch       on chat(low_id, high_id, ended_at);
create index message_order on connection_message(connection_id, id);
-- plus an index on expires_at for every table the purge job reads
```

`recent.requested_at` is what enforces one request per encounter. It outlives the request row, which is purged at 48 hours, and is cleared only when a new encounter replaces the entry. Expired open requests are deleted inside the same transaction before a new one is inserted, so `one_open_request` cannot be held by a dead row.

### Retention matrix

"Gone from backups" assumes a backup window of about 10 days. That figure comes from a [2025 user report](https://community.fly.io/t/managed-postgres-backup-recovery-window/25903), not Fly's documentation, and must be confirmed at provisioning.

| Data | Stored in | Access ends | Physically deleted by | Gone from backups | Verified by |
| --- | --- | --- | --- | --- | --- |
| Stranger-chat text | App memory, open pages | Chat end | `chat`: at 5 min, or restart | Never there | Integration test: no body in any table |
| Connected messages | Unlogged table | `expires_at` (24 h) | `connections` purge, within 60 s | Never there | Clock test; restore drill |
| Report evidence text | Table | 30 days | `safety` purge | +10 days | Clock test; restore drill |
| Report record, audit | Table | 90 / 180 days | `safety` purge | +10 days | Clock test |
| Recents | Table | 7 days, eviction or block | `chat` purge | +10 days | Clock test |
| Requests | Table | 48 h | `connections` purge | +10 days | Clock test |
| Principal, connections, blocks | Table | 30 days idle, 180 absolute | `people` purge | +10 days | Clock test |
| Ended chat record (who, when; no text) | Table | 1 h | `chat` purge | +10 days | Clock test |
| IP addresses | App memory (rate limits) | 1 h | Cache expiry | Never there | Code review; log scan |
| Reactions, questions and games in a stranger chat | Memory | Chat end | `chat`: at 5 min, or restart | Never there | `ChatTest` |
| Daily totals (no link to anyone) | Table | Kept | Kept | Kept | `StatsTest` |
| Application logs, metrics | Fly, Grafana | Provider retention | Provider | n/a | Automated log scan |

PostgreSQL marks deleted rows and reuses the space later, so bytes can remain inside live database files until vacuum. `connection_message` and `report_evidence` use aggressive autovacuum settings. We do not claim forensic erasure. Cloudflare and Fly process connection metadata, including IP addresses, under their own policies.

**After a restore.** Rows carry absolute `expires_at` values, so expired rows are unreadable at once, and the purge runs before the app becomes ready. Connected messages are absent entirely. The opposite risk is real: a restore to an earlier moment **loses blocks and suspensions made since then**. We restore to the latest possible point and record the lost interval.

**Database crash or failover.** Connected messages are lost. All other data survives.

## 11. Interfaces

### HTTP

JSON only. Every response under `/api` carries `Cache-Control: no-store`. Errors use problem details with a stable `code`.

| Method and path | Purpose | Notable failures |
| --- | --- | --- |
| `POST /api/session` | Create or resume; sets cookie | 429 |
| `GET /api/session` | Own identity and state; 204 for an unknown browser | |
| `PUT /api/session/identity` | Change name and avatar | 409 `busy` |
| `GET /api/presence` | Online count, or hidden | |
| `GET /api/recents` | Up to five | |
| `GET /api/requests`, `POST /api/requests` | List; send by `encounterId` | 409 `not_available`, 429 |
| `POST /api/requests/{id}/accept`, `/decline` | Respond | 409 `not_available`, `connection_limit` |
| `GET /api/connections`, `DELETE /api/connections/{id}` | List; remove | |
| `GET`, `POST /api/connections/{id}/messages` | Read; send | 404, 413, 429 |
| `POST /api/blocks` | Block by chat, recent, request or connection | 404 |
| `POST /api/reports` | Report, optionally with block | 404; 429 `report_limit`, in which case the block still happens |
| `/ops/api/reports...` | Moderator page; ops hostname only | 403 |
| `GET /ws` | WebSocket upgrade | 401, 403 |

Other people are always referred to by encounter, request or connection ID, never by principal ID. An ID that is not yours returns the same 404 as one that does not exist. Health and metrics are on port 8081, which the tunnel does not route. The app listens on 8080.

### WebSocket events

Envelope: `{"type": "...", "data": {...}}`. Unknown types are ignored by the page and rejected by the server.

| From page | Data | Allowed when |
| --- | --- | --- |
| `queue.join` | none | Idle |
| `queue.leave` | none | Any time; no effect if not waiting |
| `chat.send` | `chatId, clientMessageId, text` | Active member of that chat |
| `chat.move` | `chatId, move` (one of six) | Same; extra ones are dropped |
| `chat.react` | `chatId, messageId, reaction` (one of five, or null to take it back) | Same; only to the other person's messages still in the buffer |
| `chat.writing` | `chatId` | Same; sent at most every 2.5 s, never with the text |
| `table.start` | `chatId, kind` (`QUESTION`, `RATHER`, `SNAP`, `TRIO`) | Same; replaces what is there |
| `table.play` | `chatId, round, choice` | Same; a choice for an earlier round changes nothing |
| `table.clear` | `chatId` | Same |
| `chat.end` | `chatId, requeue` | Same; `requeue: true` is Skip |
| `chat.resume` | `chatId, epoch, lastSeq` | Same, once per socket |
| `ping` | none | When the page becomes visible or the network returns |

| From server | Data |
| --- | --- |
| `session.ready` | `protocol, serverTime, identity, state, since?, chat?` |
| `queue.waiting` | `since` |
| `queue.timed_out` | none |
| `chat.matched` | `chatId, epoch, partner, startedAt` |
| `chat.accepted` | `chatId, clientMessageId, seq, at` |
| `chat.rejected` | `chatId, clientMessageId, code` |
| `chat.message` | `chatId, seq, messageId, mine, text, at` |
| `chat.partner` | `chatId, status, deadline?` |
| `chat.move` | `chatId, move`; never stored or repeated |
| `chat.reaction` | `chatId, messageId, mine, reaction`; `chat.message` also carries `myReaction, theirReaction` |
| `chat.writing` | `chatId`; never stored or repeated |
| `chat.table` | `chatId, table`, as this person may see it. A hidden choice of the other person is only "has picked" until both have |
| `chat.resumed` | `chatId, epoch, gap` |
| `chat.ended` | `chatId, reportUntil` |
| `connection.message` | `connectionId, messageId, text, at, expiresAt` |
| `home.changed` | none; the page refetches lists |
| `server.draining` | none |
| `pong` | `serverTime` |
| `error` | `code` |

```json
{"type":"chat.send","data":{"chatId":"0197a1c2-0000-7000-8000-000000000001","clientMessageId":"5f0c9a4e-0000-4000-8000-000000000001","text":"hello there"}}
{"type":"chat.accepted","data":{"chatId":"0197a1c2-0000-7000-8000-000000000001","clientMessageId":"5f0c9a4e-0000-4000-8000-000000000001","seq":7,"at":"2027-01-15T10:00:00Z"}}
{"type":"chat.matched","data":{"chatId":"0197a1c2-0000-7000-8000-000000000001","epoch":"e1","partner":{"name":"Cosmic Frog","avatar":"frog-02"},"startedAt":"2027-01-15T09:58:00Z"}}
{"type":"chat.partner","data":{"chatId":"0197a1c2-0000-7000-8000-000000000001","status":"reconnecting","deadline":"2027-01-15T10:01:00Z"}}
```

`epoch` identifies the server process that holds the buffer. If it changed, the page knows `seq` restarted. Close codes: 4001 session invalid, 4009 opened elsewhere, 1008 policy, 1012 restarting.

**Liveness.** The server sends protocol pings, which browsers answer even in throttled background tabs. JavaScript cannot see those, so the page detects a dead link through missing acknowledgments and an application `ping` when it becomes visible or the network returns.

**Presence.** The count is the number of principals with a live socket, so extra tabs count once and people only reading the landing page are not counted. It is shown at `presence.min_shown` or above, and hidden for two minutes after a restart. It reads "12 people are here now".

## 12. Limits, failures and scale

### Initial limits

Limits are token buckets in memory: burst, then refill. Per-person limits do the real work. IP limits are deliberately loose because a campus can share one address.

| Action | Per person | Per IP | Response |
| --- | --- | --- | --- |
| Create session | n/a | 100, then 300/hour | 429 |
| Open socket | 10, then 10/min | 600 open | 429 |
| Join or skip | 10, then 10/min | n/a | Short pause shown |
| Stranger message | 8, then 1/s | n/a | `chat.rejected: slow_down` |
| Creature move | 6, then 1 per 1.5 s | n/a | Dropped |
| Reaction | 10, then 1 per 1 s | n/a | Dropped |
| Sign of writing | 6, then 1 per 2 s | n/a | Dropped |
| Question or game | 12, then 1 per 0.7 s | n/a | Dropped |
| Connected message | 8, then 1/s | n/a | 429 |
| Connection request | 10/day; 20 waiting per recipient | n/a | 429 |
| Report | 5/hour | n/a | 429; block still works |
| Other API calls | 60, then 2/s | 1,200/min | 429 |

IPv6 counts per /64. Tune weekly from: 429 rate by action, skips per person per hour, median chat length, reports per 100 chats, sessions per IP bucket (as a histogram, never the address). Loosen a limit if more than 1% of sessions hit it without reports against them.

### Failure handling

| Failure | Behaviour |
| --- | --- |
| Browser loses network | Reconnect with random backoff from 0.5 s to 15 s; partner sees "reconnecting" for up to 60 s |
| App crashes or deploys | Chats resume within `chat.restart_grace`; text buffer, queue places and report holds are lost |
| Database unreachable | Existing chats relay for up to 30 s, then sockets close (code 1012) and resume when the database returns. Joins, blocks and reports fail visibly and are never shown as successful |
| Cloudflare restarts an edge server | Same as network loss |
| Purge stops | Access still ends on time; alert after 10 min |
| Two instances start | The lease admits one |

### Scale triggers

| Signal | Step |
| --- | --- |
| Uptime matters more than about $9 a month | Add a warm standby machine. The lease already supports it |
| Over 1,500 sockets, or memory over 70% | Move to 2 GB. Measured: 508 MB with 1,000 sockets and 100 busy chats |
| CPU burst balance falls during normal use | Move to a dedicated CPU |
| Relationship operations over 200/s or lock wait p95 over 50 ms | Replace the global lock with row locks. Probed ceiling was about 1,100/s |
| One machine is not enough | Several active instances. The database already owns the queue. Then add message routing between instances, and move rate limits and chat text to shared memory. This is a real project, not a setting |

## 13. Security and privacy boundaries

- **Network.** The app has no public address. Only the tunnel reaches it, so `CF-Connecting-IP` can be trusted. The database is on the private network.
- **Cross-site requests.** Cookies are `SameSite=Lax`. Every state-changing request must also have our exact `Origin` and `Content-Type: application/json`. Spring's token-based CSRF is off because this replaces it.
- **WebSocket.** The upgrade requires a valid session and an exact `Origin` match. An expired session closes its open socket. Suspension ends the current chat and refuses joining and sending.
- **Text safety.** Messages render as text nodes only, with no HTML, Markdown or clickable links. The server removes control characters and bidirectional overrides. A strict Content Security Policy allows only our own origin.
- **Logs and telemetry.** Never message text, notes, tokens, cookies, IP addresses or display names. Allowed: event type, error code, durations, counts, and a random request ID. An automated test sends marker strings through every path and scans the logs.
- **Encryption, stated accurately.** Traffic is encrypted from browser to Cloudflare, in the tunnel, and inside Fly's private network. It is **not end-to-end encrypted**: Cloudflare and our server handle messages in readable form, and a person with server access could technically read a live chat. The privacy page must say so.
- **Browser storage.** The session cookie, the theme and sound preferences, and the collection from O10 and O12: kinds of creatures, plant sizes, finds and a best score. No names, times or messages. It can be cleared from the home page.

### MVP feature trace

| `MVP.md` | Component | Plan step |
| --- | --- | --- |
| 4.1 Landing, entry, count | Web app, `people`, `realtime` presence | 1.4, 2.6 |
| 4.2 Identity | `people` | 1.3, 1.4 |
| 4.3 Matching | `matching` | 2.1 |
| 4.4 Stranger chat | `chat`, `realtime` | 2.2, 2.3 |
| 4.5 Recents | `chat` | 3.1 |
| 4.6 Requests | `connections` | 3.2 |
| 4.7 Connected messages | `connections` | 3.3 |
| 4.8 Block, report, abuse | `safety`, rate limiter | 2.4, 2.5, 4.1 |
| 5 Privacy | Section 10, purge, log scan | 1.2, 2.5, 3.3, 4.2 |

## 14. Owner decisions

**O1 to O9 were approved on 2026-12-22. O10 to O12 follow the owner's requests of 2026-12-25.** Changing one needs a new owner decision, recorded here.

| # | Decision | Recommendation | Impact on people | If you choose differently |
| --- | --- | --- | --- | --- |
| O1 | What "never matched again" means | Permanent between two browser profiles, with the wording in section 5 | Honest but not absolute | An absolute promise needs accounts or fingerprinting, both out of scope |
| O2 | Connected-message lifetime | 24 hours from sending; may vanish earlier after a database failure | Next-day replies work | 2 h: most messages expire unread. 72 h: more text at risk |
| O3 | Report evidence | Hold ended chats 5 min in memory for reports only; store the last 20 messages for 30 days, the record for 90 | Hit-and-run abuse can be reported | No hold: strictest privacy, but abusers can erase proof by leaving |
| O4 | Being remembered | 30 days idle, 180 days maximum; recents last 7 days | Returning visitors keep connections | Shorter: more privacy, more lost connections |
| O5 | Matching model | Always on, no launch window; same pair not repeated for 5 min | Can feel empty below about 60 starts an hour | A scheduled window needs new screens and a scope change |
| O6 | Connection requests | 48 hours, one per encounter, silent decline, no custom labels | Little pressure, little spam | Labels add a screen and new abuse text |
| O7 | Names and count | Generated names only; count hidden below 10 | No abusive names, no embarrassing "2 online" | Typed names need filtering and moderation |
| O8 | Moderation | You name at least two moderators who check daily; three reporters pause matching for 24 h | Reports are actually read | Without named people, do not launch publicly |
| O9 | Audience rules | A visible "18 or over" line and short rules at Start, with no verification; legal advice before public launch | One sentence of friction | Allowing minors changes the legal and safety design |
| O10 | Play (2026-12-25) | Poke-able creatures, hide-and-seek, a firefly game while waiting, six creature moves in chat, a plant that grows by taking turns, and a collection kept in the browser | A reason to stay while waiting and a nudge towards real conversation | Without it, waiting is an empty screen. **Deliberately left out:** streaks, leaderboards, and rewards for the number of chats or messages, because they pay people to skip, spam and compare |
| O11 | A free trial first (2026-12-25) | Render's free plan, one container, one shared moderator password, invited people only | Real use before any spending. The first visitor after a quiet spell waits about a minute | Paid hosting from the start costs about $16 a month and removes the waiting |
| O12 | More to do together (2026-12-25) | In a stranger chat: a shared question, three small games, five reactions, and a sign that the other person is writing. Around it: finds, optional sounds, a tab title that calls people back, an invite button, and an installable site | Breaks the silence after "hi" and brings people back from other tabs | Fewer features are easier to judge in a trial. **Deliberately left out:** pictures, voice and links (they need moderation nobody is there to do), read receipts (still excluded by `MVP.md`), and typed game text |
