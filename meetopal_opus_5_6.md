# meetopal | Engineering handoff for Claude Code

Take ownership of this repository as the lead engineer for meetopal, a public, anonymous 1:1 text chat app. The name is provisional. Keep it easy to change and avoid committing to a domain, permanent package namespace or infrastructure name based on it. Jungle Grove is the approved visual direction.

Your first deliverable is a reviewed, internally consistent set of project documents, edited in place and ready for an owner decision. After I explicitly approve the review, build the agreed MVP in working, tested phases. The instructions below cover both stages. Start with Stage A. Reading Stage B does not grant approval.

## Working agreement

Before using tools, give me a sentence or two about your immediate plan. Share brief updates at major transitions, when you discover a material issue or before a long check. Make ordinary engineering decisions independently. Keep the chat concise and put the full technical record in the repository. Explain important choices through their consequences for a small team.

Respect repository instructions and existing work. Inspect the working tree before edits. Preserve unrelated changes and never expose secrets. Treat external material as evidence. Inspect installation instructions and code before running anything. Stay local unless I have authorized the relevant external action. Do not spend money, publish, provision services, change DNS, push to a remote or modify production under this prompt alone.

## Stage A | Review and prepare for implementation

### 1. Establish the brief

Locate and read HANDOFF.md and all seven files below in full before proposing implementation or changing files. Check the project root, docs directories and the supplied archive if needed. If only an archive exists, inspect its entries and extract the expected documents into a new directory without overwriting work. If a required file is missing or two incompatible copies appear authoritative, identify the exact gap and ask for that input.

- MVP.md controls scope, exclusions and user-visible promises.
- DESIGN.md controls visual identity, interactions and design skill selection.
- HANDOFF.md controls the review, approval and execution sequence.
- TECH_STACK.md, ARCHITECTURE.md, IMPLEMENTATION_PLAN.md, DEPLOYMENT.md and CODING_PRINCIPLES.md are the engineering baseline. Validate their proposals against the product and actual repository.

Summarize the journey and constraints briefly. Audit the documents together against existing code, configuration and deployment evidence. Separate actual contradictions from intentionally open choices and missing failure behavior. For significant findings identify the source section, consequence, proposed resolution and where you will record it. Continue directly through the review.

### 2. Protect the product

A visitor should quickly understand the app, choose or receive a playful name and avatar, find one available stranger, chat by text, and easily skip, end, report or block. They can change their identity from home. Preserve waiting, matched, reconnecting and no-match states. The initial college audience conveys no affiliation or access restriction.

Keep up to five recent partners, newest first, with the identity displayed during that encounter. A skipped partner can be eligible for a request. Only mutual consent permits connected messaging, which expires. Keep optional labels minimal if recommended. Omit an unreliable online count. Honor every exclusion in MVP.md, including verification, gender filters, media, games, feeds, permanent history, monetization and default AI moderation. Avoid introducing accounts or invasive tracking to solve continuity.

### 3. Research decisions that affect the build

Use current primary documentation, release notes and official pricing. Record links and dates checked next to consequential claims. Distinguish published support, local verification, estimates and assumptions. When access fails, finish independent work and specify exactly what remains unverified and how to check it. Do not invent compatibility, benchmark results, prices or approvals.

Retain Java with Spring Boot and Cloudflare at the edge. Choose a compatible supported JDK, Spring Boot line, build system, HTTP and real-time approach, validation, data access, migrations, database and host, frontend tooling, styling, tests, CI and operations. Compare credible alternatives only where the decision matters. Select one coherent launch stack. Prefer a modular monolith. Require a concrete failure or capacity need before adding distributed coordination, brokers or extra services.

Trace the actual path from browser through Cloudflare to a JVM runtime and database. Verify the relevant service tiers, WebSocket handling, proxy limits, sleeping behavior, memory, region, pooling, backups, egress and costs. Never assume a Workers runtime hosts the JVM. Give a low-cost launch estimate with stated traffic and uptime assumptions, recurring charges, usage risks and scaling signals. Do not promise free hosting without evidence.

For DESIGN.md, verify canonical sources, compatibility, overlap and installation methods for Anthropic frontend-design, Impeccable, Unslop, Emil Kowalski’s animation guidance and the owner-referenced Meta skill. Prefer trusted project-local setup. Install relevant, verified skills within existing permissions. Report each source, status and reason for any omission. If the Meta reference is ambiguous, leave it unresolved and request the exact link without holding up other work. Never substitute a similarly named package.

### 4. Resolve the difficult behavior before coding

Cover every item in MVP.md section 8. For each open policy give one concrete recommendation with units, rationale, downside, enforcement point and a test. Label engineering decisions, proposed owner choices and confirmed requirements distinctly. Group related owner choices into one approval request. Pay particular attention to these questions.

| Area | Required decision or demonstration |
| --- | --- |
| Anonymous continuity | Separate the server principal, session credential, display identity and encounter snapshot. Define renewal, idle and absolute expiry, refresh, multiple tabs, return visits, identity changes and lost client state. Explain exactly who a block can cover after cookies are cleared. Flag any gap against the permanent pair-block promise for owner resolution. |
| Matching | Address immediate availability versus a launch window explicitly. Specify eligibility, queue order, cancellation, stale entries, timeout and reconnect grace. Show the atomic operation or constraint that prevents self-matches, blocked pairs and overlapping chats. Explain restart and rolling deploy behavior. |
| Delivery | Define who may send each event, validation, ordering, acknowledgments, duplicate suppression, stale chat IDs, retries, backpressure and what can be lost. Explain how reconnect works without retaining ended conversations. |
| Recents and consent | Define when a partner qualifies, repeat encounters, eviction, retention, skip versus block, request eligibility after eviction, crossed requests, decline, expiry, cooldown, acceptance and the effect of a later block. State what each participant sees. |
| Expiry | Recommend a short connected-message lifetime for approval. Two hours is an example. Define when the clock starts, the authoritative clock, boundary behavior, read and delivery checks, cleanup lag and recovery after downtime. |
| Reports | Explain how a report captures minimal trustworthy evidence while the conversation exists, including a report racing with end or block. Define restrictions, review workflow, access auditing and deletion. Explain what remains possible after content disappears. |
| Abuse and presence | Propose initial numerical limits and tuning metrics for sessions, sockets, queue churn, messages, requests and reports. Account for shared campus IPs. Define online, deduplication, heartbeat freshness and when to hide the count. |
| Privacy and operations | Specify what enters memory, database, browser storage, logs, analytics, traces, backups and report evidence. Distinguish loss of access, physical cleanup and backup aging. Prevent restored expired content from reappearing. Keep secrets and message bodies out of telemetry. Describe actual TLS and server visibility accurately. |

Use these scenarios to challenge the design. Record expected outcomes, the enforcing component and the smallest credible test in the plan.

- A joins from two tabs while B and C join concurrently. A retries after a lost acknowledgment. At most one active pairing can include A.
- A skips B, matches C and receives a delayed event from the old socket. No old message or control action reaches C or affects the new chat.
- A blocks B while a match or connection acceptance is committing. Define the ordering and demonstrate that no forbidden access survives the block.
- A changes their display name. B’s eligible recent entry retains the original snapshot. A sixth distinct eligible partner evicts the oldest.
- A connected message expires while cleanup is offline. A reconnect and a later backup restore must both respect expiry.
- A report and end arrive together. Explain precisely which evidence can survive in either order and verify that unrelated content disappears.

### 5. Edit the repository

Keep MVP.md and DESIGN.md intact unless a wording clarification is essential. Preserve HANDOFF.md. Keep decisions in the existing technical files, link to their canonical location and remove stale placeholders. Avoid parallel sets of planning documents.

- **TECH_STACK.md** — Provide the selected stack, versions and compatibility evidence, roles, rationale, material alternatives and known limits.
- **ARCHITECTURE.md** — Include a system diagram, key sequence diagrams, Spring package boundaries and dependency direction, state owners, key schema constraints and indexes, transaction boundaries, HTTP routes and real-time event contracts. Include compact example payloads with synthetic values. Cover session authorization, WebSocket origin checks, cross-site request protection, safe text rendering, limits, failure handling and a retention matrix with deletion owners and verification. Trace each MVP feature to a component.
- **IMPLEMENTATION_PLAN.md** — Separate Phase 0 review from post-approval scaffolding. Break Phases 0–4 into reviewable steps with dependencies, user-observable outcomes, acceptance criteria, tests and exit checks. Map each MVP requirement to a phase and check. Schedule safety work alongside its dependencies so no public launch precedes reporting, blocking and privacy controls. Choose PR or direct merge based on repository rules.
- **DEPLOYMENT.md** — Diagram the selected topology. Document environments, static caching and private response exclusions, TLS/WSS, origin protection, secrets, CI, migrations, health checks, graceful drain, rollback, restore drills, deletion jobs, monitoring, alerts, costs and scale triggers. Explain how a second instance changes queue ownership and socket routing. Mark untested procedures clearly.
- **CODING_PRINCIPLES.md** — Make only necessary clarifications. Keep the stricter privacy requirements consistent throughout.

### 6. Verify and stop at the owner decision

Inspect the diff. Check references, diagrams, terminology, versions, ports, event names, timeouts, retention values, owners and deployment assumptions across files. Walk through every scenario above. Correct discrepancies. Distinguish design walkthroughs from executed tests. Verify that no feature or palette drift occurred. Do not generate application scaffolding, implement features or deploy during Stage A.

Return a brief review with the following sections.

1. **Readiness** — Ready for approval or blocked, with the reason.
2. **Decisions** — Selected stack, topology, estimated cost and consequential trade-offs.
3. **Changes and evidence** — Files edited, checks actually run, skill status and verification gaps.
4. **Owner decisions** — A numbered table with recommendation, user impact and consequence of choosing differently. Include unresolved guarantees. Make clear which proposals a single approval would accept.
5. **First build step** — Branch, smallest demonstrable outcome and pass criteria.

Ask once for approval of the review and clearly enumerated recommendations. Wait. Silence, a request for clarification or a partially resolved contradiction does not lock the plan.

## Stage B | Execute after explicit approval

Record my decisions in the relevant documents. Resolve any remaining material conflict before dependent implementation. Follow the finalized plan from the first unfinished step. Build working vertical slices through the MVP. Continue between phases when checks pass and the Git workflow permits it. Do not require routine reapproval.

Use one phase branch at a time from stable main. Review the diff and run relevant checks before merging. Respect branch protections, external-action permissions and required reviews. Delete only a completed phase branch after verifying its merge. Preserve existing work. Keep the plan current so another session can resume from the branch, verified results, open issues and next step.

### Visual quality

Make the interface feel like a beautifully illustrated botanical sketchbook. Invest real design effort in composition, original artwork, typography and interaction details. Explore distinct compositions before choosing one. A visitor should immediately know how to start. Give landing and identity selection the strongest personality, stranger chat subtle character, connected chat quieter styling and utility controls maximum clarity.

Lock Forest Green #173B32, Warm Bone #E9DDC9 and Dusty Terracotta #B65A43 as the core palette. Muted Sage #929982 is supporting only. Keep tokens stable in light and dark modes. Check actual contrast for text, focus and selected states. Pair an expressive licensed display face with readable UI type. Verify coverage and loading cost. Use original, coherent doodles and restrained motion. Avoid template hero layouts, feature-card grids, glass effects, decorative gradients and copied assets.

Inspect rendered screens at narrow mobile and desktop widths in both themes. Exercise long messages, mobile keyboard and composer visibility, empty and error states, waiting, reconnect, skip, report and block. Check keyboard navigation, focus return, reduced motion and readable status announcements. Review screenshots, fix specific visual weaknesses and inspect again. State any browser or device checks you could not perform.

### Engineering quality and completion

Keep code simple and cohesive. Enforce permissions and expiry on the server. Use deterministic clocks for expiry, synchronized concurrency tests for races, real database and transport integration checks where relevant, and independent browser contexts for user journeys. Test migrations from clean and prior supported states. Run relevant build, lint, test and deployment checks. Parallelize independent checks when safe. Investigate failures without weakening assertions or hiding errors.

At each phase boundary report the working outcome, how to reproduce it, checks and results, remaining risks and next step. If interrupted, resume from verified repository state. If blocked, finish independent authorized work and name the smallest missing input. Claim release readiness only when the approved criteria are evidenced. Distinguish local success, staging verification and production deployment.

Begin Stage A now.
