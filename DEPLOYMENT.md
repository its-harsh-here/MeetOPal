# Deployment and Operations

## 1. Deployment direction

Cloudflare is the intended platform for the product's edge and related
services. The application backend is directed to Java + Spring Boot.

**Important:** Do not assume that the Spring Boot JVM application should
run on Cloudflare Workers. Research and select a suitable runtime/host
for the backend, then define precisely what Cloudflare provides in front
of or alongside it.

## 2. Claude's responsibility

Research current Cloudflare capabilities and suitable hosting options
for a Spring Boot service. Recommend a practical deployment architecture
for a small team, with a low-cost initial setup and a credible path to
scale.

Validate all platform capabilities against current official
documentation. Do not rely on outdated assumptions or marketing-level
compatibility claims.

## 3. Deployment areas to define

### Frontend

-   Build and hosting approach.
-   Static asset delivery and caching.
-   Domain, DNS and TLS configuration.
-   Environment-specific API and WebSocket endpoints.

### Backend

-   JVM hosting/runtime suitable for Spring Boot.
-   Container/build strategy if appropriate.
-   Health checks, startup/shutdown behaviour and resource limits.
-   WebSocket support, idle connections and proxy/load-balancer
    timeouts.
-   Horizontal scaling implications for matching and realtime state.
-   Safe deployment and rollback process.

### Database and ephemeral state

-   Managed database choice and region.
-   Connection pooling and connection limits.
-   Backups and restore testing.
-   Migration execution strategy.
-   Retention and deletion jobs.
-   Any cache/ephemeral coordination service only if the architecture
    justifies it.

### Cloudflare responsibilities

Evaluate appropriate use of: - DNS and domain management. - Proxying and
TLS. - DDoS protection and WAF/rate limiting where suitable. - Static
frontend hosting/delivery. - Caching only for cacheable content; never
accidentally cache private chat/API responses. - Other Cloudflare
products only where they fit the selected architecture.

### CI/CD and environments

-   Development, staging and production configuration.
-   Build and test pipeline.
-   Deployment automation.
-   Secrets and environment variables.
-   Database migration safeguards.
-   Rollback and incident recovery.

### Observability and maintenance

-   Application logs that avoid sensitive content.
-   Metrics for active sessions, queue depth, match success, connection
    failures and latency.
-   Error reporting and health monitoring.
-   Cost monitoring and resource alerts.
-   Backup verification and operational runbooks proportionate to
    project size.

## 4. Security and privacy requirements

-   Enforce HTTPS/WSS in production.
-   Keep secrets out of the repository and frontend bundles.
-   Restrict database access to the application and authorised
    operators.
-   Apply sensible request and connection limits.
-   Protect WebSocket handshakes and message actions with
    session/permission checks.
-   Do not log message contents or authentication/session secrets.
-   Prevent public caching of private or user-specific responses.
-   Define data retention, expiry and deletion behaviour, including
    backups and report evidence.
-   Document the actual encryption and retention guarantees. Do not
    claim E2EE unless implemented.

## 5. Scaling principles

-   Start with the simplest reliable deployment.
-   Design application instances to avoid relying on in-memory state for
    data that must survive restarts or be shared across instances.
-   If multiple backend instances are required, explicitly design shared
    matching/coordination state and realtime message routing.
-   Do not add distributed infrastructure pre-emptively.
-   Identify measurable triggers for scaling rather than designing for
    arbitrary traffic estimates.
-   Consider database connection limits, WebSocket connection capacity
    and queue coordination as likely bottlenecks.

## 6. Required deployment decision record

Claude should document: - Selected providers/services and what each one
does. - Deployment diagram and network boundaries. - Runtime/region
choices and rationale. - Production configuration and secrets
strategy. - CI/CD and migration procedure. - Backup, monitoring,
rollback and recovery approach. - Expected early-stage cost assumptions
and major cost drivers. - Scaling path and signals that would justify
each step. - Known platform limitations and unresolved risks.

The deployment design must be consistent with `TECH_STACK.md` and
`ARCHITECTURE.md`.
