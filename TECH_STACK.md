# Technology Stack --- Direction and Research

## 1. Product-owner direction

-   Backend direction is **Java with Spring Boot**.
-   The product is a real-time, anonymous 1:1 text-chat application.
-   The product should be deployable, secure, maintainable and capable
    of scaling beyond an initial campus-driven audience.
-   Cloudflare is the intended edge/DNS/security platform and part of
    the deployment direction.
-   Do not assume that every component must run on Cloudflare. In
    particular, validate where a JVM-based Spring Boot service should
    run.

## 2. Claude's responsibility

Research and recommend the exact stack using current official
documentation and reputable engineering sources. Do not choose
technologies merely because they are popular or familiar.

For each significant choice: - Explain the role it serves. - Compare
reasonable alternatives where the choice materially affects the
system. - Consider operational complexity, cost, deployment
compatibility, security, developer experience and future maintenance. -
Prefer a small, cohesive stack over many dependencies. - Verify current
versions and compatibility at the time of implementation. - Record final
decisions and rationale here and in `ARCHITECTURE.md` / `DEPLOYMENT.md`
as appropriate.

## 3. Areas to finalise

### Backend

-   Java version and Spring Boot version.
-   HTTP API approach and API documentation strategy.
-   Real-time transport and connection lifecycle (evaluate WebSocket
    support and appropriate Spring facilities).
-   Validation, error handling and configuration approach.
-   Authentication/session approach suitable for anonymous users.
-   Logging, metrics and health checks.

### Persistence

-   Relational database choice and hosting.
-   Database migration tool.
-   Data access approach.
-   Data retention and expiry implementation.
-   Whether any short-lived coordination state requires a cache or other
    ephemeral store.

### Frontend

-   Framework, language and build tooling.
-   Styling/component approach consistent with `DESIGN.md`.
-   Real-time client integration and reconnect behaviour.
-   State management only if justified by actual complexity.
-   Accessibility and responsive testing approach.

### Infrastructure and delivery

-   Hosting for the Spring Boot application.
-   Cloudflare responsibilities (for example DNS, proxying, edge
    protection and static frontend delivery where appropriate).
-   CI/CD, containerisation and environment management.
-   Secrets management, backups and observability.
-   Cost expectations for an early-stage deployment.

## 4. Selection principles

-   Keep the initial architecture small.
-   Prefer established, well-supported technologies.
-   Avoid microservices unless a concrete requirement justifies them.
-   Avoid introducing a cache, message broker, service mesh or
    orchestration platform without a demonstrated need.
-   Avoid unnecessary abstraction layers and framework dependencies.
-   Do not use a technology just because it is available on Cloudflare;
    verify its suitability for Java/Spring Boot.
-   The selected stack must support reliable real-time communication and
    the privacy/data-lifecycle requirements in `MVP.md`.

## 5. Decision record

Claude should finish this file with a concise table of selected
technologies, versions, responsibilities, rationale and relevant
alternatives considered. Mark unresolved product-owner decisions
clearly; do not present assumptions as approved decisions.
