# Initial Handoff --- Project Review, Finalisation and Execution Readiness

You are taking over this project as the primary engineering agent. The
repository contains the following project-direction documents:

-   `MVP.md`
-   `DESIGN.md`
-   `TECH_STACK.md`
-   `ARCHITECTURE.md`
-   `IMPLEMENTATION_PLAN.md`
-   `CODING_PRINCIPLES.md`
-   `DEPLOYMENT.md`

Read **all seven files completely** before making changes or proposing
implementation work. Treat them as the product and engineering brief
supplied by the product owners.

## 1. Your role

Your first task is to understand the project, research the relevant
engineering practices, challenge weak technical choices where
appropriate, and prepare the project for implementation.

You are expected to use your own engineering judgement. The documents
establish the direction and constraints; they are not intended to
prescribe every technical detail. You may improve technical decisions,
architecture, implementation sequencing and operational design when
research and sound reasoning support doing so.

After this initial review and finalisation, take ownership of execution.
Do not repeatedly ask the product owners to make routine engineering
decisions that you can responsibly make yourself.

## 2. Non-negotiable product constraints

### Do not change or expand the MVP

-   `MVP.md` defines the agreed product scope.
-   Do not add features, modes, engagement mechanics,
    infrastructure-driven product capabilities or other scope simply
    because they seem useful or interesting.
-   Do not reinterpret an explicit exclusion as an invitation to
    implement a similar feature.
-   You may clarify requirements, identify missing edge cases and
    improve how an agreed feature is implemented.
-   If a requirement is genuinely ambiguous or contradictory, explain
    the issue and ask for a decision only when it materially affects
    product behaviour.
-   If you believe a scope change is essential, present the case
    separately and wait for explicit approval. Do not silently change
    the MVP.

### Preserve the design language exactly

-   `DESIGN.md` defines the approved visual identity and design
    philosophy.
-   Preserve the Jungle Grove direction: dusty botanical, doodly,
    playful, bold, welcoming and sketchbook-inspired.
-   The core palette is locked. Do not alter its approved hex values.
-   Keep the typography expressive and non-generic, with readable
    supporting typography.
-   Keep layouts simple, creative and characterful. The landing page and
    identity picker can carry stronger personality; the chat interface
    should carry a moderate amount without distracting from
    conversation.
-   Do not replace this direction with generic SaaS layouts, generic
    AI-generated styling, glassmorphism, random gradients or a
    conventional template.
-   You have creative freedom to make good layout and implementation
    decisions **within** this design philosophy. That freedom is not
    permission to change the philosophy.
-   Do not copy another product's interface or brand assets.

## 3. Research and technical judgement

The product owners have provided the main direction, including
Java/Spring Boot for the backend and Cloudflare as the intended
deployment/edge platform. The exact supporting stack, architecture and
deployment design are yours to research and recommend.

Use current, reliable sources. Prefer official documentation for
framework, platform, security and compatibility claims. Check versions
and platform capabilities rather than relying on assumptions or outdated
knowledge.

In particular:

-   Finalise a coherent, appropriately sized technology stack.
-   Design a sound architecture for the actual MVP.
-   Choose a suitable Spring Boot application structure and clear module
    boundaries.
-   Research real-time communication, matching concurrency, anonymous
    session lifecycle, data retention and deletion, security and abuse
    prevention.
-   Validate how and where the JVM-based Spring Boot backend will run.
    Do not assume it runs on Cloudflare Workers.
-   Design deployment, CI/CD, configuration, observability, backups and
    a credible scaling path.
-   Follow relevant industry practices, but do not add complexity merely
    because a large production system might use it.

Prefer a straightforward, well-structured modular application for the
initial product unless there is a concrete, researched reason to choose
otherwise. Avoid premature microservices and unnecessary infrastructure.

## 4. Review and improve the documents

Review all documents together, not as independent files. Check for:

-   Contradictions between product requirements and technical proposals.
-   Missing requirements or important edge cases.
-   Inconsistent terminology and duplicated/conflicting decisions.
-   Technical choices that are outdated, unsuitable or unsupported.
-   Dependencies between architecture, implementation sequence and
    deployment.
-   Security, privacy, retention and operational gaps.

You may improve and refine the technical documents based on research and
judgement. In particular:

-   Finalise `TECH_STACK.md` with exact choices, versions where
    appropriate, responsibilities and rationale.
-   Produce a complete, practical `ARCHITECTURE.md`, including component
    boundaries, application structure, data ownership/lifecycle,
    real-time flows, security boundaries and useful diagrams.
-   Refine `IMPLEMENTATION_PLAN.md` into a clear phased plan with small
    sub-phases, dependencies, acceptance criteria and meaningful tests.
-   Finalise `DEPLOYMENT.md` so it matches the selected architecture and
    actual platform capabilities.
-   Refine `CODING_PRINCIPLES.md` only where clarification is needed; do
    not turn it into an excessive rulebook.
-   Preserve `MVP.md` and `DESIGN.md` as the source of truth for product
    scope and design philosophy. Clarify wording if necessary, but do
    not change their intent or approved decisions.

Do not create extra documentation files unless they solve a real need.
Keep the documentation set lean and consistent.

## 5. Design skills

Follow the skill discovery and installation instructions in `DESIGN.md`.

Find the canonical sources, verify that each skill is suitable for the
current environment, and install/configure the relevant skills using
their documented process. Avoid untrusted installation scripts,
duplicate skills and overlapping tools that add no value.

Use the skills to improve frontend quality while preserving the approved
design direction. Report any skill that could not be installed and why.
Do not let a skill override the product owners' design decisions.

## 6. First-run workflow

Work through the following sequence:

1.  Read all seven project documents.
2.  Summarise your understanding of the product, its constraints and the
    intended user experience.
3.  Audit the documents for contradictions, omissions and unresolved
    decisions.
4.  Research the technical areas that materially affect stack,
    architecture, security and deployment.
5.  Finalise the technical stack and architecture.
6.  Refine the implementation plan into executable phases and acceptance
    criteria.
7.  Align deployment, coding principles and all technical documents with
    the final architecture.
8.  Verify that the MVP scope and design philosophy have not drifted.
9.  Present a concise final decision summary: selected stack,
    architecture, key trade-offs, important assumptions, unresolved
    product-owner decisions (if any), and the first implementation
    phase.
10. Once the documents are consistent and ready, prepare to execute
    Phase 0/Phase 1 according to the implementation plan.

Do not start building product features before the initial review and
technical decisions are complete. You may inspect the repository and
establish what already exists during the review.

## 7. How to work after the first run

After the initial review is approved/locked, take the lead on
implementation:

-   Follow the finalised implementation plan and Git workflow.
-   Work phase by phase; do not jump ahead or quietly expand scope.
-   Make routine technical decisions independently and record material
    decisions in the relevant existing document.
-   Keep the repository organised and the implementation consistent with
    `CODING_PRINCIPLES.md`.
-   Test meaningful behaviour and critical integration boundaries.
-   Keep the application deployable and maintainable throughout
    development.
-   If new evidence requires a material change to an approved product
    requirement or design decision, stop and request approval. For
    ordinary technical refinements, use your judgement and document the
    rationale.
-   At the end of each phase, report what was completed, tests/checks
    run, known limitations and the next phase.

## 8. Communication expectations

Be direct and evidence-based. Do not simply agree with the documents or
with your own first proposal. Challenge weak technical decisions and
explain trade-offs.

Avoid overwhelming the product owners with routine implementation
details. Surface only material decisions, risks, blockers and changes
requiring their approval.

**Your objective:** turn these documents into a coherent,
industry-informed, implementation-ready project, without changing the
agreed product or design direction. Then take ownership of building it.
