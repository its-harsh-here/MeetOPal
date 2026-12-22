# System Architecture

## 1. Status and ownership

**This document is to be researched, designed and finalised by Claude
before implementation begins.**

The product owner has intentionally delegated detailed architecture
design to Claude. The architecture should be straightforward and
appropriate for a small team building a real-time anonymous 1:1 chat
application.

## 2. Fixed direction and constraints

-   Backend direction: Java + Spring Boot.
-   Cloudflare is the intended deployment/edge platform; validate the
    actual hosting location for the JVM backend.
-   Product scope and behaviours are defined in `MVP.md`.
-   Visual and interaction philosophy is defined in `DESIGN.md`.
-   Technology selection process is defined in `TECH_STACK.md`.
-   Coding constraints are defined in `CODING_PRINCIPLES.md`.
-   Deployment requirements are defined in `DEPLOYMENT.md`.

Do not change product scope or design philosophy while designing the
architecture.

## 3. Required architecture work

Research and produce an architecture appropriate to the MVP, covering:

1.  System context and major components.
2.  Frontend/backend boundaries and communication.
3.  Spring Boot application structure and package/module boundaries.
4.  HTTP API and real-time communication boundaries.
5.  Anonymous session and identity lifecycle.
6.  Matching queue, concurrency control and disconnect handling.
7.  Stranger-chat lifecycle and message delivery.
8.  Recent-stranger records and connection-request lifecycle.
9.  Connected-user messaging and expiry.
10. Blocking, reporting and abuse-prevention boundaries.
11. Persistence model and data lifecycle.
12. Security boundaries, secrets and trust assumptions.
13. Observability, failure handling and operational concerns.
14. Deployment topology and CI/CD integration.

Use diagrams where they clarify system boundaries or important flows.
Keep diagrams and prose consistent.

## 4. Architecture principles

-   Prefer a well-structured modular monolith for the initial product
    unless research demonstrates a compelling reason otherwise.
-   Avoid microservices and distributed infrastructure without a real
    requirement.
-   Keep responsibilities and boundaries explicit.
-   Keep matching and chat lifecycle rules on the server; do not trust
    the client to enforce security-sensitive rules.
-   Handle concurrent matching and duplicate events safely.
-   Design reconnect and disconnect behaviour intentionally.
-   Keep ephemeral chat data separate from data that must persist, such
    as blocks or accepted connections.
-   Minimise stored personal data and message content.
-   Make expiry and deletion behaviour enforceable and observable.
-   Avoid speculative abstractions and infrastructure.

## 5. Required output

The final architecture document should contain: - A concise architecture
overview. - A component responsibility table. - A system/context diagram
and key sequence or flow diagrams where useful. - Package/module
structure for the Spring Boot application. - Key data ownership and
lifecycle decisions. - API/realtime boundary summary. - Security and
privacy boundaries. - Failure modes and mitigations. - Important
trade-offs and alternatives considered. - A list of decisions requiring
product-owner approval.

Claude must validate the architecture against every MVP feature and the
deployment target before marking it final. Do not start implementation
while material architectural contradictions remain unresolved.
