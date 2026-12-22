# Technology Stack

Status: **approved by the owner on 2026-12-22**, including decisions O1–O9. All links were checked on 2026-12-22 unless stated otherwise.

How to read the evidence labels used in every engineering document:

| Label | Meaning |
| --- | --- |
| Published | Stated by the vendor's or project's own documentation |
| Probed | Measured here on 2026-12-22 with throwaway code outside the repository (section 6) |
| Estimate | Calculated from published figures and stated assumptions |
| Unverified | Not confirmed; the way to confirm it is given |

## 1. Selected stack

| Role | Choice | Version | Why this one |
| --- | --- | --- | --- |
| Language/runtime | Java, Eclipse Temurin | 25 LTS (25.0.5.1) | Current LTS, [supported to 2033-09](https://endoflife.date/eclipse-temurin). Java 27 is newer but ends 2027-03. |
| Backend framework | Spring Boot | 4.2.1 | Current line, [OSS support to 2027-12-31](https://spring.io/projects/spring-boot#support), [Java 17–27](https://docs.spring.io/spring-boot/system-requirements.html). 4.1 loses OSS support five months earlier. |
| HTTP | Spring MVC on Tomcat 11, virtual threads | Boot-managed | Blocking code stays simple. WebFlux adds a second programming model with no need at this load. |
| Real time | Spring `WebSocketHandler`, JSON text frames | Boot-managed | See section 2. |
| Sessions and request security | Spring Security filter chain with our own cookie lookup | Boot-managed (7.2.1) | Provides headers and a default-deny chain. No login, no Spring Session. |
| Validation, errors | Jakarta Validation, RFC 9457 problem details | Boot-managed | One consistent error shape. |
| Data access | `JdbcClient` with explicit SQL | Boot-managed | Correctness depends on locks, partial indexes and conditional writes that must be visible in the code. JPA would hide them. |
| Database | PostgreSQL | 18 (18.7 probed) | See section 3. |
| Migrations | Flyway Community, `flyway-database-postgresql` | Boot-managed (12.11.0) | [Verified by Flyway up to PostgreSQL 18](https://documentation.red-gate.com/flyway/reference/database-driver-reference/postgresql-database). |
| In-memory counters | Caffeine plus a small token bucket | Boot-managed (3.3.1) | Rate limits live in one process. A shared cache is not needed. |
| Backend build | Maven Wrapper | 3.9.x | One module and standard plugins. Gradle's advantages do not apply. |
| Frontend | React, TypeScript | 19.3.1, 7.1.2 | Large support base. The app has a few stateful screens. |
| Frontend build | Vite on Node.js | 8.4.5 on Node 24 LTS | Static output, no server rendering. |
| Routing | React Router | 8.5.5 | Real URLs and a correct Back button. |
| Client state | React state and one reducer for the socket session | none | No state library until a concrete problem appears. |
| Styling | CSS Modules and CSS custom properties | none | The design is bespoke. A utility or component library pulls it toward the template look `DESIGN.md` rejects. |
| Motion | CSS transitions | none | Restrained motion does not justify a library. |
| Formatting, linting | Biome (web), Spotless (Java) | 2.6.11, 3.12.0 | Biome does not depend on the TypeScript compiler API, which changed in TypeScript 7. |
| Unit/integration tests | JUnit, AssertJ, Testcontainers; Vitest | Boot-managed; 5.1.2 | Real PostgreSQL 18, never H2. |
| Boundary tests | ArchUnit | 1.5.1 | Enforces the package rules in `ARCHITECTURE.md` section 4. |
| Browser tests | Playwright with axe | 1.66.1, 4.14.1 | Independent browser contexts act as separate strangers. |
| Package manager | npm with a lockfile | bundled with Node 24 | No workspace features needed. |
| Backend host | Fly.io Machine, container | shared-cpu-1x, 1 GB | See section 4 and `DEPLOYMENT.md`. |
| Edge | Cloudflare DNS, TLS, static assets, Tunnel, WAF, Access | Free plans | See `DEPLOYMENT.md`. |
| Metrics, alerts | Micrometer, Fly-managed Prometheus, Grafana Cloud Free | Boot-managed | Fly [has no built-in alerting](https://fly.io/docs/monitoring/metrics), so Grafana evaluates the rules. |
| CI | GitHub Actions | hosted | The repository is already on GitHub. |

"Boot-managed" means we do not set a version, so the Spring Boot upgrade is the only upgrade. Exact patch versions are locked by the build files at scaffolding time and take the then-current patch of the lines above.

API documentation is the route and event tables in `ARCHITECTURE.md` plus shared JSON examples in `contract/`, which both test suites parse. An OpenAPI generator is omitted: there is one client, owned by us, and OpenAPI does not describe the WebSocket half.

## 2. Real-time transport

| Option | Verdict |
| --- | --- |
| Raw WebSocket, JSON envelope (**chosen**) | A small fixed set of events. Acknowledgment, ordering and stale-chat checks are ours in any option. |
| STOMP with Spring's in-memory broker | Adds destinations and subscriptions that each need authorization, and still gives no application-level acknowledgment or replay. |
| Server-Sent Events plus POST | Workable fallback, but sends lose a natural ordering and presence needs a second mechanism. |
| Socket.IO | No maintained first-party Java server. |

Only stranger chat and live notifications use the socket. Everything durable (block, report, requests, connected messages) uses HTTP, because a request/response with an idempotency key is easier to retry correctly.

## 3. Data decisions

**One PostgreSQL database, no Redis, no broker.** Matching needs a transaction over queue, blocks and active chats. PostgreSQL provides that directly. In the probe, a deliberately serialised matcher sustained about 1,100 operations per second on 1 CPU and 512 MB. That is far above any early load.

**PostgreSQL 18, not 19.** [19.0 was released in 2026-11](https://www.postgresql.org/support/versioning/), is newer than Flyway's verified range and is not offered by the selected host, which provides [16, 17 or 18](https://fly.io/docs/mpg/overview).

**Connected-message bodies live in an `UNLOGGED` table.** PostgreSQL does not write such tables to the write-ahead log, does not replicate them and [excludes them from base backups](https://www.postgresql.org/docs/18/protocol-replication.html). Point-in-time backups therefore never contain them, which is the only simple way to make "expired" also true of backups. The cost is that [a database crash or failover empties the table](https://www.postgresql.org/docs/18/sql-createtable.html). That is acceptable for messages that vanish within a day, and the UI must say they can disappear early. Both halves were probed.

**Stranger messages are never written to the database** unless a participant reports the chat.

## 4. Backend host

| Option | Finding | Verdict |
| --- | --- | --- |
| Cloudflare Workers | Not a JVM runtime. | Ruled out |
| [Cloudflare Containers](https://developers.cloudflare.com/containers/faq/) | Runs a JVM image, but "does not guarantee that any container instance will run for a set period", may restart in another location, needs a Worker and Durable Object in front, and has no managed PostgreSQL beside it. | Rejected for a stateful socket server. Reconsider if those limits change. |
| **[Fly.io](https://fly.io/docs/about/pricing/)** | 1 GB machine $6.70–8.50/month, managed PostgreSQL from $4, private network, stop-then-start deploys, release command for migrations. | **Chosen** |
| [Render](https://render.com/pricing) | 512 MB for $7, then 2 GB for $25. [Deploys overlap](https://render.com/docs/deploys) old and new instances for at least 60 s, which conflicts with in-process socket routing. [Free services sleep after 15 minutes](https://render.com/docs/free). | Good second choice |
| Hetzner server | About €6/month with self-run PostgreSQL. | Rejected: backups, patching and failover become the team's job |

Known limits of the choice: a single machine is exposed to a [single-host failure](https://fly.io/docs/apps/trouble-host-unavailable). Fly has no Indian region (nearest is Singapore). Shared CPUs are [throttled to 6.25% of a core once a burst balance is spent](https://fly.io/docs/machines/cpu-performance), starting with a 5-second balance. Spring Boot needed 7.0 CPU-seconds to start in the probe and 3.5 with a JDK 25 ahead-of-time (AOT) cache, so **the AOT cache is required, not optional**.

## 5. Frontend design implementation

`DESIGN.md` is authoritative. This section records only measured constraints on applying it.

### Contrast of the locked palette (WCAG 2.2 formula, computed)

| Pair | Ratio | Allowed use |
| --- | --- | --- |
| Forest / Warm Bone | 9.16 | Any text, focus rings |
| Warm Bone / Terracotta | 3.45 | Large text only (24 px, or 18.66 px bold), icons, control edges |
| Forest / Muted Sage | 4.16 | Large text only |
| Terracotta / Forest | 2.65 | **Decoration only.** A Terracotta control on Forest needs a Bone edge or label to be identifiable |
| Warm Bone / Muted Sage | 2.20 | **Decoration only** |

Consequences: body text is always Forest on Bone or Bone on Forest. Selected states never rely on Terracotta alone; they add a shape or mark. Dark mode uses Forest as the base and may use a derived lighter terracotta for text, which `DESIGN.md` permits and which must measure at least 4.5:1.

### Typography

| Role | Typeface | Licence and coverage | Latin file |
| --- | --- | --- | --- |
| Display | [Shantell Sans](https://fontsource.org/fonts/shantell-sans) | OFL-1.1; Latin, Latin Extended, Cyrillic, Vietnamese | 79 KB (all weights) |
| Text and UI | [Atkinson Hyperlegible Next](https://fontsource.org/fonts/atkinson-hyperlegible-next) | OFL-1.1; Latin, Latin Extended | 34 KB (all weights) |

Both were confirmed in Phase 1.4 against rendered screens. The weight axis file of Shantell Sans is 79 KB and Atkinson's is 34 KB, 113 KB together. Budget: 120 KB of self-hosted font files on first load. Neither face covers Indic, Arabic or CJK scripts, so messages in those scripts use system fonts.

### Composition chosen in Phase 1.4

Three were drawn and compared. *The grove* won: your creature stands on the lit page while a pair of eyes looks back from the dark undergrowth. It shows the product instead of describing it, and it carries through waiting and matching. *The open sketchbook* was a common split layout. *The parade* let Terracotta outrank Forest and hid the visitor's identity. All drawings are original and live in `web/src/art/`.

### Design skills

Installed by copying a reviewed commit into `.claude/skills/`. This matches the layout Claude Code reads and avoids running third-party installers. No hooks, agents or executables were installed.

| Skill | Source and commit | Status |
| --- | --- | --- |
| Anthropic `frontend-design` | [anthropics/skills](https://github.com/anthropics/skills) `c82f95b` | Installed |
| Impeccable 4.13.20 | [pbakaus/impeccable](https://github.com/pbakaus/impeccable) `55f7edd` | Installed without `scripts/`. The launcher downloads a prebuilt binary, and the documented fallback works without it. The rule-based detector is therefore unavailable. |
| Emil Kowalski: `emil-design-eng`, `animate`, `review-animations` | [emilkowalski/skills](https://github.com/emilkowalski/skills) `82d613b`, linked from [his site](https://emilkowal.ski/skill) | Installed these three. The others cover React Native, Swift, or overlap. |
| Unslop | [mshumer/unslop](https://github.com/mshumer/unslop) `edcb623` | Verified, **not installed**. The best match by name and purpose, though several unrelated packages share the name. Its generator makes dozens of paid model calls, its ready-made profile is for SaaS landing pages, and Impeccable covers the same ground. |
| Meta design skill | Unknown | **Unresolved.** No Meta-owned design skill was found. The owner needs to supply the exact link. |

Precedence: `DESIGN.md` wins over any skill. Do not run Impeccable's `document` command, which writes `DESIGN.md`. `frontend-design` names warm cream with a terracotta accent and a high-contrast serif as today's most common AI-default look. Our palette is locked and sits close to it, so distinctiveness must come from Forest-led colour blocking, original drawing and a hand-drawn display face, never a serif on a cream page.

## 6. What was probed

Throwaway code, run on 2026-12-22 and not committed. These results validate choices. They are **not** tests of the product, and Stage B must re-prove them against real code.

| Question | Result |
| --- | --- |
| Do Boot 4.2.1, Temurin 25.0.5, Flyway 12.11.0 and PostgreSQL 18.7 work together? | Yes: migration applied, query served, foreign `Origin` refused with 403 |
| Memory in a 1 GB container | 157 MB idle, 460 MB with 1,000 open sockets after 5,000 echoed messages |
| Startup | 7.0 CPU-seconds plain, 3.5 with AOT cache (three runs each). 36 s wall time when limited to 0.25 CPU without the cache |
| Do React 19.3.1, Vite 8.4.5, TypeScript 7.1.2, Vitest 5.1.2 and Biome 2.6.11 work together? | Yes: typecheck, build, test and lint ran. Empty app with router is 99 KB compressed |
| Two tabs of A racing with B and C, 150 rounds | A never in two chats; exactly one pair formed every round |
| Same race with the lock removed, 100 rounds | The unique index rejected the second chat all 100 times |
| 200 users joining, ending and blocking at random for 12 s | About 1,100 operations/s, p99 19 ms, no duplicate or blocked active pair |
| Block racing with acceptance, 150 rounds | Both orders occurred (33 and 117); no connection survived a block |
| Connected message racing with block | 150 rounds sent first, none survived. Block-first forced separately: the late insert failed on the foreign key |
| Does a connected-message body reach backups? | On live disk: yes. Base backup, archived WAL, restored cluster: no. A normal-table control row appeared in all of them |
| Does an unlogged row survive a restart? | Clean restart: yes. Killed server: no |

Not probed: anything on real Fly.io or Cloudflare infrastructure, mobile browsers, and the choice of fonts on real screens.
