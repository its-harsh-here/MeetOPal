# Implementation Plan

Status on 2026-12-22: **every feature in `MVP.md` is built and tested locally and in CI. Not deployed.** What remains needs the owner: accounts, domain and spending approval for steps 1.5 and 4.3, real phones for 4.4, named moderators and legal advice for 4.6. Progress is recorded in section 2. Decisions O1–O9 are in `ARCHITECTURE.md` section 14, named parameters in its section 3, hosting in `DEPLOYMENT.md`.

## 1. Rules

- Phases run in order. Steps inside a phase run in order unless marked independent.
- Each step ends with something a person can see or a check that can fail.
- **No one outside the team uses the app before Phase 2 is complete**, because that is when blocking and reporting exist. **No public launch before Phase 4 is complete.**
- Tests use an injected clock, real PostgreSQL 18, real sockets where transport matters, and separate browser contexts as separate people. No sleeping in tests to wait for expiry.
- This file records progress, so another session can resume from it. A step marked ✓ is merged with its checks passing.

## 2. Phases

### Phase 0A: Review (this stage)

| Step | Outcome | Status |
| --- | --- | --- |
| 0.1 | Documents audited, stack and architecture proposed, risky assumptions probed | Done 2026-12-22 |
| 0.2 | Owner approves O1–O9 or changes them; decisions recorded | Done 2026-12-22: all approved |

### Phase 0B: Scaffolding

Done 2026-12-22. Both guards were shown to fail on a deliberate violation.

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 0.3 | `server/`, `web/`, `contract/`, `deploy/` exist. One documented command starts database, server and page. The page shows live server status | Clean clone to running page by following the README only |
| 0.4 | CI runs both builds, lint, one database test, one browser test, and builds and starts the image | A deliberately broken test fails CI |
| 0.5 | Package rules enforced by ArchUnit | A deliberate violation fails |

**Exit:** a clean clone builds and runs, CI is green, no product feature exists.

### Phase 1: Foundation, landing and identity

Depends on 0B.

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 1.1 ✓ | Consistent errors, validation, security headers, origin and content-type checks, health on 8081 | Foreign or missing `Origin` refused; `no-store` on every `/api` route |
| 1.2 ✓ | Principal table, relationship lock, instance lease, purge scheduler, log rules | Second instance stays not ready until the first stops; purge deletes only expired rows |
| 1.3 ✓ | Start creates a session; returning restores it; identity can be changed | Idle and absolute expiry at one millisecond before, at, and after the limit; a changed name outside the list is refused; the landing page sets no cookie |
| 1.4 ✓ | **Designed** landing page and identity picker, light and dark. At least three distinct compositions explored before choosing | Section 6 |
| 1.5 (waiting for owner) | Staging proves the network path. *Needs owner-provided accounts, domain and spending approval. Can run any time before Phase 2 exit* | Page and `/api` share a hostname; a socket survives 10 quiet minutes; app unreachable except through the tunnel; restart time measured; unlogged table confirmed; backup window read |

**Exit:** a visitor understands the app, picks an identity, returns tomorrow and is remembered.

### Phase 2: Matching, stranger chat and safety

Depends on Phase 1.

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 2.1 ✓ | Two visitors who press Start are paired; one alone sees waiting, then "no one right now" | S1; concurrent join, leave and end stress; no self, blocked or double pairing |
| 2.2 ✓ | They exchange messages; sent and failed states are clear; Skip and End work | S2; ordering; duplicate suppression; limits; script and bidirectional text shown harmlessly; no message text in any table |
| 2.3 ✓ | Refresh, lost network, second tab and server restart all behave as documented | Grace boundary on a test clock; replay; gap notice; tabs do not fight; restart with two live contexts |
| 2.4 ✓ | Block from chat ends it and prevents rematching | S3 for matching; block persists over restart |
| 2.5 ✓ | Report from chat, with evidence, plus the moderator page, audit and suspension | S6; idempotent retry; expired evidence unreadable; ops route refused on the public hostname and without a valid token |
| 2.6 ✓ | Online count, hidden when low. Independent | Two tabs count once; hidden below the minimum and after restart |

**Exit:** a closed test with invited people is safe to run. All six scenarios that apply so far pass.

### Phase 3: Recents, requests and connections

Depends on Phase 2.

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 3.1 ✓ | Up to five recents with the identity from that chat; block and report from the list | S4; repeat partner moves to top; expiry; silent chats not listed |
| 3.2 ✓ | Send, accept, decline; crossed requests connect | Every state transition; no second request after expiry and purge; S3 for acceptance; sender cannot detect a decline; limits |
| 3.3 ✓ | Connected people exchange messages that expire; remove, block and report work | S5; access refused after removal or block; per-message expiry; evidence limited to unexpired rows |

**Exit:** the whole journey in `MVP.md` section 3 works in two browsers.

### Phase 3.5: Play and a free trial (owner request of 2026-12-25)

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 3.51 ✓ | Playful landing, waiting game, creature moves, growing plant, collection (O10) | Game and growth rules; moves on both screens; keyboard play; reduced motion |
| 3.52 ✓ | One container that fits a free host, with a moderator password and daily totals (O11) | Same limits as the host; overlapping update; path traversal; password |
| 3.53 ✓ | The trial is online (2026-12-25) | Walkthrough with two browsers on the live site |
| 3.54 ✓ | Questions, games, reactions, writing signs, finds, sounds, invites, installable (O12) | Game rules; hidden choices stay hidden; a refresh keeps the game; smallest phone in both themes |
| 3.55 (waiting for owner) | Invited people have used the trial | `DEPLOYMENT.md` section 12 |

### Phase 4: Hardening, polish and release

Depends on Phase 3.

| Step | Outcome and acceptance | Checks |
| --- | --- | --- |
| 4.1 ✓ | All limits and automatic restriction active | Each limit at its boundary; 200 people behind one IP are not blocked |
| 4.2 ✓ | Privacy verified; rules and privacy pages match real behaviour | Marker strings through every path, then scan logs, tables and browser storage; every retention row has a passing test |
| 4.3 (local part done) | Release, rollback, restore and secret rotation rehearsed on staging | Each runbook run once, with times recorded in `DEPLOYMENT.md`; restored database shows no expired content |
| 4.4 (real phones left) | Final design and accessibility pass on every screen | Section 6 |
| 4.5 ✓ | Load check at twice the launch target | 1,000 sockets, 100 chats sending: acknowledgment p95 under 250 ms, memory under 70% |
| 4.6 | Release review with the owner | Section 7 |

## 3. Challenge scenarios

All six are now covered by automated tests against the real application; the last column names them.

| # | Scenario | Expected outcome | Enforced by | Smallest credible test | Covered by |
| --- | --- | --- | --- | --- | --- |
| S1 | A joins from two tabs while B and C join; A retries after a lost acknowledgment | One active chat at most includes A. The older tab is superseded. The retry returns the existing chat | Relationship lock; `one_active_chat` index; join returns current state | Database test: barrier-started joins for A, A, B, C, repeated, asserting one pair. Control run without the lock must hit the index | `ChatTest.racingJoinsNeverPutAnyoneInTwoChats`, `theDatabaseRefusesASecondActiveChatEvenWithoutTheLock` |
| S2 | A skips B and matches C; a delayed event arrives from A's old socket | Refused as stale. Nothing reaches C, and the new chat is unaffected | Socket registry (superseded sockets cannot send); `chatId` check; page ignores other chats | Socket test: capture an old `chat.send` and `chat.end`, send after the new match on old and new sockets, assert C receives nothing | `ChatTest.skippingMovesOnAndLateEventsTouchNobody` |
| S3 | A blocks B while a match or acceptance is committing | Whichever takes the lock second sees the first. Final state never has both a block and an active chat, request, connection or message. After A sees "blocked", nothing arrives from B | Relationship lock; foreign key cascade; chat closing step before commit | Database test forcing **each** order with two held transactions, plus randomised rounds | `SafetyTest` and `ConnectionsTest.whicheverComesFirstABlockAlwaysWinsOver...` |
| S4 | A changes name; then the owner of the list meets a sixth partner | B's entry for A keeps the old name. The oldest of six is evicted. Repeat partners do not use a second place | Snapshot columns; `recent` primary key; eviction in the end-chat transaction | Database test with six partners and one repeat | `ConnectionsTest.aRecentKeepsTheIdentityFromThatChat`, `aSixthPersonReplacesTheOldestAndARepeatMovesToTheTop` |
| S5 | A connected message expires while cleanup is stopped; the user reconnects; later a backup is restored | Unreadable at expiry in list, live delivery and replay. After restore the table is empty; other expired rows are unreadable and purged before readiness | `expires_at` check on every read and send; unlogged table; startup purge | Test clock at the boundary with purge disabled; restore drill with marker rows | `ConnectionsTest.eachMessageExpiresByItselfEvenIfNothingCleansUp`; restore drill |
| S6 | Report and end arrive together | Within the hold, both orders store the same last 20 messages. After the hold or a restart, only details without text. No other conversation is stored, and held text is gone after 5 min | Chat lock; `chat.report_hold`; single evidence transaction | Force both orders; compare evidence; run a second chat with marker text and assert it is absent; advance the clock and assert the buffer is empty | `SafetyTest.reportAndEndInEitherOrderKeepTheSameEvidence`, `aReportKeepsTheLastTwentyMessagesOfThatChatOnly` |

## 4. Requirement coverage

| `MVP.md` | Step | Main check |
| --- | --- | --- |
| 4.1 Landing and entry; honest count | 1.4, 2.6 | First-use browser journey; count rules |
| 4.2 Identity | 1.3, 1.4 | Persistence and list validation |
| 4.3 Matching | 2.1, 2.3, 2.4 | S1, S3 |
| 4.4 Stranger chat | 2.2, 2.3 | S2, restart journey |
| 4.5 Recents | 3.1 | S4 |
| 4.6 Requests | 3.2 | S3, state transitions |
| 4.7 Connected messages | 3.3 | S5 |
| 4.8 Blocking, reporting, abuse | 2.4, 2.5, 4.1 | S3, S6, limits |
| 5 Privacy and lifecycle | 1.2, 2.5, 3.3, 4.2, 4.3 | Retention tests, log scan, restore drill |
| 6 Exclusions | Every review | Compare the diff with the list |
| 7 Quality | 4.3, 4.4, 4.5 | Runbooks, accessibility, load |
| 8 Open decisions | 0.2 | `ARCHITECTURE.md` sections 3 and 14 |

## 5. Git workflow

- `main` stays releasable. Owner's instruction of 2026-12-22: **every commit gets its own pull request, which is merged automatically once its checks pass.** So each commit must be complete, reviewed and tested by itself.
- One working branch at a time, restarted from the current `main` after each merge. Merges are squashed, so `main` has one commit per pull request.
- A pull request with a failing check is fixed, never merged.
- If the GitHub plan allows it for this private repository, protect `main`: require CI, forbid force pushes. Otherwise the pull-request rule is by agreement.
- Pushing, opening and merging pull requests in this repository is approved. Deploying, creating accounts and spending are not.

## 6. Visual and accessibility checks

Applied in 1.4, to each new screen, and in full at 4.4.

- Screens viewed at 360 px and 1280 px wide, light and dark, and compared with `DESIGN.md` sections 6, 7 and 10. Weaknesses are written down, fixed and viewed again.
- States: waiting, matched, reconnecting, ended, no match, empty lists, error, slow down, reported, blocked.
- 1,000-character and unbroken messages. The composer stays visible with a mobile keyboard. Real iOS and Android devices are needed for this; browser emulation is not enough, and any gap is reported.
- Whole journey by keyboard; focus returns after dialogs; new messages and status changes are announced without repeating the history; reduced motion respected.
- Contrast measured against the rules in `TECH_STACK.md` section 5; axe reports no serious issue.
- First load: under 150 KB of compressed script and 120 KB of fonts.

## 7. Done

**A step** is done when its acceptance is met, its checks pass, and affected documents are updated.

**A phase** is done when all steps are done, scenarios that apply pass, the exit statement has been demonstrated, and the report lists what works, how to reproduce it, results, risks and the next step.

**Public launch** needs all of: Phase 4 done on staging; two named moderators (O8); audience rules and legal advice settled (O9); domain and final name chosen; alerts reaching a person; restore drill passed.

## 8. Risks

| Risk | Response |
| --- | --- |
| Empty room at launch | Invite groups at an announced time; watch wait time and match rate |
| Abusers return with cleared cookies | Session limits now; Turnstile is the prepared next step |
| Restart slower on real hardware than probed | Measured in 1.5, before Phase 2 depends on it |
| Host behaves differently from its documentation | Same; Render is the second choice, and the app is an ordinary container |
| Accounts or domain arrive late | Only 1.5 and Phase 4 release steps wait; everything else continues locally |
