# Deployment and Operations

Status: design **approved by the owner on 2026-12-22**, including decisions O1–O9. Approval does not cover accounts, spending or deployment. **Nothing here has been provisioned or run on a real account.** Every procedure is marked *untested* until the plan step that proves it. Evidence labels are defined in `TECH_STACK.md`; named parameters in `ARCHITECTURE.md` section 3.

## 1. Topology

```mermaid
flowchart TB
  U[Visitors] -- HTTPS, WSS --> E
  M[Moderators] -- HTTPS --> E
  subgraph E[Cloudflare, Free plans]
    D[DNS, TLS, DDoS, one rate-limit rule]
    W["Static assets for /*"]
    N["/api/* and /ws: no Worker, go to tunnel"]
    A[Access on ops hostname]
  end
  E -- outbound-only tunnel --> C
  subgraph F[Fly.io private network, one region]
    C[cloudflared machine, 256 MB]
    S[app machine, 1 GB, port 8080, private]
    P[(Managed PostgreSQL 18)]
    H[Prometheus, scrapes port 8081]
    C --> S --> P
    H --> S
  end
  H -. queried by .-> G[Grafana Cloud alerts]
  I[GitHub Actions] -- deploy token --> F
  I -- deploy token --> E
```

| Provider | What it does here |
| --- | --- |
| Cloudflare | Public TLS, DNS, static web app, tunnel, coarse rate limit, moderator sign-in |
| Fly.io | Runs the JVM container, `cloudflared` and PostgreSQL; collects metrics |
| Grafana Cloud | Alert rules and notifications |
| GitHub | Source, CI, deployment |

**One hostname for page and API.** The page and `/api` share an origin, so there is no CORS configuration and the cookie stays host-only. A static-assets Worker is attached to `<host>/*`. Two more specific routes, `<host>/api/*` and `<host>/ws`, have no Worker, which [Cloudflare documents as negating the broader pattern](https://developers.cloudflare.com/workers/configuration/routing/routes/). Those requests go to the tunnel. [Static asset requests are free and unlimited](https://developers.cloudflare.com/workers/static-assets/billing-and-limitations/). The landing page therefore stays up while the backend restarts. *Untested; plan step 1.5 proves it.*

**Region.** One region, near the first audience. Singapore is the assumption for cost because it is the dearest realistic option and the nearest one to South Asia. Fly [has no Indian region](https://fly.io/docs/reference/regions). The app and database must share a region that [hosts Managed Postgres](https://fly.io/docs/reference/regions). The owner confirms the audience's location before provisioning.

## 2. Path limits that shape the design

| Fact | Evidence | What we do |
| --- | --- | --- |
| WebSockets work on all Cloudflare plans | [Published](https://developers.cloudflare.com/network/websockets/) | Use the proxy |
| Idle WebSockets are closed after an unstated time; about 100 s is commonly reported | Published behaviour, unverified figure | `socket.ping` every 20 s |
| Cloudflare may restart edge servers and drop sockets | [Published](https://developers.cloudflare.com/network/websockets/) | Reconnect is a normal path, not an error |
| WAF inspects only the upgrade request, not messages | [Published](https://developers.cloudflare.com/network/websockets/) | All message limits are in the app |
| Free plan rate limiting: per IP, 10-second window, path only | [Published](https://developers.cloudflare.com/waf/rate-limiting-rules/) | One coarse rule, 200 requests per 10 s on `/api/*` and `/ws`. Real limits are in the app |
| Cloudflare does not cache HTML or JSON by default | [Published](https://developers.cloudflare.com/cache/concepts/default-cache-behavior/) | We still send `no-store` on `/api` |
| Fly stop timeout is 5 s by default, up to 300 s, best effort | [Published](https://fly.io/docs/reference/configuration) | Set `SIGTERM` and 30 s |
| Shared CPU: 6.25% baseline, 5 s starting burst, 500 s maximum | [Published](https://fly.io/docs/machines/cpu-performance) | AOT cache keeps startup at 3.5 CPU-seconds (probed) |
| Developer database: 256 MB, 5 GB, 20 connections, no pooler, pauses only with no clients | [Published](https://fly.io/docs/about/pricing/) | Pool of 8, one lease connection, direct URL. The open pool keeps it awake |
| Session advisory locks do not work through transaction pooling | PostgreSQL semantics | The lease always uses the direct URL, on any plan |

## 3. Environments

| | Local | Staging | Production |
| --- | --- | --- | --- |
| Purpose | Development and automated tests | Prove the real network path, migrations, restores | Users |
| Web app | Vite on 5173, proxying `/api` and `/ws` | Cloudflare, behind Access | Cloudflare |
| App, management ports | 8080, 8081 | same | same |
| Database | PostgreSQL 18 container on 5432 | Separate Developer cluster | Separate cluster |
| Cookie | `sid`, because `__Host-` needs HTTPS in some browsers | `__Host-sid` | `__Host-sid` |
| Data | Synthetic | Synthetic only, never a copy of production | Real |
| Running | On demand | Machines stopped between uses | Always |

Configuration comes from environment variables with no defaults for secrets; the app refuses to start if one is missing.

| Secret | Held in | Used by |
| --- | --- | --- |
| `DATABASE_URL` (direct, JDBC form with user and password) | Fly secrets | App, migration |
| `TUNNEL_TOKEN` | Fly secrets | `cloudflared` |
| `OPS_HOSTNAME`, `OPS_ISSUER`, `OPS_AUDIENCE` (not secret) | Fly configuration | App; the moderator page is off without them |
| `FLY_API_TOKEN`, scoped to one app | GitHub environment secret | CI |
| `CLOUDFLARE_API_TOKEN`, scoped to one Worker | GitHub environment secret | CI |

No secret reaches the web bundle. Rotation: replace, redeploy, revoke the old one. Repeat when an operator leaves.

## 4. Edge configuration

- **Static files.** Hashed assets: `public, max-age=31536000, immutable`. `index.html`: `no-cache`. Security headers and the Content Security Policy come from the assets `_headers` file.
- **Private responses.** `Cache-Control: no-store` on `/api`, plus a cache rule that bypasses `/api/*` and `/ws`. A test asserts the header on every route.
- **TLS.** HTTPS only, HSTS after the domain is final, minimum TLS 1.2.
- **Origin protection.** The Fly app is given no public IP address. `cloudflared` connects outward and reaches the app at its private address. There is no origin to attack directly, and no other path for a forged `CF-Connecting-IP`.
- **Moderator hostname.** `ops.<domain>` sits behind Access ([free under 50 users](https://www.cloudflare.com/plans/zero-trust-services/)). The app also [validates the Access token](https://developers.cloudflare.com/cloudflare-one/access-controls/applications/http-apps/authorization-cookie/validating-json/) and refuses `/ops` on the public hostname.

## 5. Build and release

**Container.** Multi-stage build on Temurin 25. It extracts the jar, records an AOT cache in the final image with a no-database training profile, and runs as a non-root user with `-XX:MaxRAMPercentage=50 -XX:+UseSerialGC`. CI starts the image with `-XX:AOTMode=on`, which fails if the cache is unusable, because the JVM otherwise ignores it silently.

**CI on every pull request**, as parallel jobs: server build with PostgreSQL tests; web lint, types, unit tests and build; browser journeys; image build and start; secret and dependency scan.

**Release** (*untested; plan steps 1.5 and 4.3*):

1. Merge to `main`. CI builds one image, tagged with the commit.
2. Deploy to staging and run the browser journeys through the public hostname.
3. A person approves production in GitHub.
4. Fly runs the migration as a [release command](https://fly.io/docs/reference/configuration) in a temporary machine. If it fails, the release stops and the old version keeps running.
5. The single machine is replaced: stop, then start. It drains as described in `ARCHITECTURE.md` section 6.
6. The web app deploys after the backend is ready.
7. A smoke check pairs two synthetic visitors.

**Expected interruption** (estimate): 10–30 s without new chats. Conversations resume. Release at quiet times. A standby machine (section 8) shortens this.

**Migrations.** Forward only. Each must work with the previous app version, because the old version is still running when it applies. Removing a column takes two releases. The app itself never migrates; it refuses to become ready if the schema is behind.

**Rollback.** Redeploy the previous image tag. The schema stays. The web app rolls back separately through Cloudflare's version history. The page and server compare the `protocol` number in `session.ready`, and an outdated page asks to refresh.

## 6. Health, monitoring and alerts

- `8081/actuator/health/liveness`: the process works. Failure restarts it.
- `8081/actuator/health/readiness`: the lease is held, the database answers, the schema is current, the startup purge has finished.
- Logs are JSON to standard output, following the rules in `ARCHITECTURE.md` section 13.

Metrics: live sockets, queue length, wait-time histogram, matches, chats ended by reason, reconnect success, acknowledgment latency, 429s by action, open reports and oldest age, last purge time and rows, database pool, JVM memory, CPU burst balance.

| Alert | Condition | First response |
| --- | --- | --- |
| Site down | External check of the page and readiness fails for 2 min | Check Fly and Cloudflare status, restart, then roll back |
| Purge late | No successful run for 10 min | Access still ends on time. Restart, check database |
| Report waiting | Oldest open report over 24 h | A named moderator reviews |
| Reports surge | Over 5 per 100 chats in an hour | Review; consider tighter limits or pausing matching |
| Memory | Over 70% for 10 min | Scale step in section 8 |
| CPU balance | Under 60 s | Same |
| Database connections | Pool waits over 1 s | Look for slow queries |
| Spend | 80% of the monthly budget | Review usage |

Fly keeps metrics but [does not send alerts](https://fly.io/docs/monitoring/metrics). Grafana Cloud's [free tier](https://grafana.com/pricing/) (14-day retention, 10,000 series) reads Fly's Prometheus endpoint and sends them.

**Kill switch.** A server setting pauses new matches while chats, reports and connections continue. It exists for abuse incidents.

## 7. Data protection and recovery

**Backups.** Managed Postgres includes [automatic backups](https://fly.io/docs/mpg/overview) and [point-in-time restore into a new cluster](https://fly.io/changelog/managed-postgres-point-in-time-restore/). The retention window is **not documented**; a 2025 user report says 10 days. Confirm it in the dashboard at provisioning and update the retention matrix in `ARCHITECTURE.md` section 10. No separate dump is kept, because it would extend retention.

**Operators.** Fly's database roles are [Schema Admin, Writer and Reader for the whole cluster](https://fly.io/docs/mpg/cluster-configuration), so a restricted moderator role is not possible at database level. Therefore moderators use only the ops page, and at most two named operators hold database access. That access is not recorded by our audit log.

**Restore runbook** (*untested; plan step 4.3*):

1. Turn on the kill switch and stop the app.
2. Restore to the latest safe moment, into a new cluster.
3. Point a private one-off instance at it. Startup purge runs.
4. Check: no readable expired rows, `connection_message` is empty, row counts are plausible.
5. Switch `DATABASE_URL`, start, smoke check.
6. Record the lost interval. Blocks and suspensions made in it are gone, so say so publicly if any existed.
7. Delete the old cluster once it is no longer needed.

Targets: under 5 minutes of data loss, under 1 hour to recover. Both are unproven until the drill. Repeat the drill every three months.

**Deletion jobs.** All run inside the app every `purge.interval`. Owners and checks are in the retention matrix.

## 8. Cost and scaling

Launch month, prices checked 2026-12-22, before tax, assuming 1,000 daily visitors, 0.2 MB of backend traffic each, always on:

| Item | Singapore | Virginia |
| --- | --- | --- |
| App machine, shared CPU, 1 GB | $8.50 | $6.70 |
| `cloudflared` machine, 256 MB | about $2.80 (estimate) | $2.19 |
| Managed PostgreSQL, Developer | $4.00 | $4.00 |
| Outbound data, about 6 GB | $0.24 | $0.12 |
| Cloudflare, Grafana | $0 | $0 |
| **Production** | **about $16** | **about $13** |
| Staging, used a few days a month | about $5 | about $5 |
| Domain | about $1 (roughly $12 a year; depends on the name) | same |
| **Total** | **about $22** | **about $19** |

Sources: [Fly pricing](https://fly.io/docs/about/pricing/). Fly currently covers $5 a month on its Free plan, which this estimate ignores. GitHub Actions is assumed to stay within the included minutes.

| Trigger | Step | Added cost per month |
| --- | --- | --- |
| Before a promoted launch, or outages cost trust | Warm standby app machine, with private load balancing that follows readiness | about $9 |
| Over 15 database connections, 3 GB of data, or a need for vendor support | Database Basic plan: 1 GB, pooler, 24/7 response | about $34 more |
| Over 1,500 sockets or 70% memory | 2 GB machine | about $7–9 |
| CPU balance drains | Dedicated CPU, 2 GB | about $25–35 |
| One active instance is not enough | Message routing between instances; see below | Engineering time |

**What a second active instance changes.** Today the instance holding the lease owns all sockets, and the database owns the queue. With two active instances, two matched people may be connected to different machines. Matching still works, because it is already a database transaction. Message relay, chat buffers, report holds, presence and rate limits do not, because they are in one process. Those need a shared channel and store, and the lease must become a lease per chat. We do not build this until a trigger above is met. The standby is **not** this: it holds no sockets until the active one stops.

## 9. Known limits and open checks

| Item | How it is settled |
| --- | --- |
| Single machine: a host failure is an outage until it is recreated | Accept at launch; standby is the fix |
| Developer database plan excludes vendor incident response | Accept at launch; upgrade trigger above |
| Backup window length | Read from the dashboard, step 1.5 |
| Worker route negation with a tunnel hostname, WebSockets end to end, idle timeout | Staging test, step 1.5 |
| AOT cache on Fly hardware, real restart time | Staging test, step 1.5 |
| `UNLOGGED` tables on Fly Managed Postgres, including failover | Staging test, step 1.5; restore drill, step 4.3 |
| Singapore price of the small machine | Read at provisioning |
| Legal duties for the operator's country, including any log-keeping rule | Owner's legal advice, O9 |
