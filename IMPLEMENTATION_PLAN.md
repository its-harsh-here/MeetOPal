# Implementation Plan

## 1. Purpose

Create a clear, phased implementation sequence for the MVP. The plan
should be practical for a small team and should avoid excessive
project-management overhead.

Claude should finalise the detailed tasks after researching and
completing `TECH_STACK.md` and `ARCHITECTURE.md`.

## 2. Planning principles

-   Implement the smallest complete product in dependency order.
-   Use phases with small sub-phases (for example, Phase 1.1, 1.2).
-   Each sub-phase should have a clear outcome and acceptance criteria.
-   Keep tasks independently understandable and reasonably reviewable.
-   Do not create tasks for speculative features outside `MVP.md`.
-   Include meaningful testing at the points where behaviour or
    integration risk justifies it.
-   Do not spam tests for trivial getters, trivial wiring or
    implementation details with no meaningful risk.
-   Include local development, CI, deployment and operational
    readiness---not just feature coding.
-   Identify dependencies and risks before implementation.
-   Keep this plan updated when an approved decision changes.

## 3. Suggested phase structure

Claude should adjust sequencing to the final architecture, while
preserving MVP scope.

### Phase 0 --- Research and project foundation

-   Review and reconcile all project documents.
-   Research and lock the exact stack and architecture.
-   Establish repository structure, build tooling, environment
    configuration and code quality checks.
-   Establish CI and a minimal deployable skeleton.
-   Confirm local development instructions.

### Phase 1 --- Core application foundation

-   Implement database connectivity and migrations.
-   Implement anonymous session/identity foundations.
-   Establish API conventions, validation and error handling.
-   Implement health checks and essential operational logging.
-   Add meaningful tests for critical foundations.

### Phase 2 --- Matching and stranger chat

-   Implement queue lifecycle and matching rules.
-   Implement real-time connection and message flow.
-   Handle disconnects, reconnects, duplicate events and skip/end
    behaviour.
-   Implement block enforcement and relevant rate limits.
-   Test critical matching concurrency and chat lifecycle scenarios.

### Phase 3 --- Recent strangers and connections

-   Implement the rolling recent-strangers list (maximum five).
-   Implement connection requests and mutual acceptance.
-   Implement connected-user messaging and the agreed expiry policy.
-   Test permissions, state transitions, expiry and deletion behaviour.

### Phase 4 --- Safety, polish and release readiness

-   Implement reporting and evidence-retention behaviour.
-   Complete abuse-prevention controls and privacy/data lifecycle
    checks.
-   Finish responsive UI, accessibility and design refinement.
-   Run integration, end-to-end and failure-path checks proportionate to
    risk.
-   Verify deployment, monitoring, backups and rollback procedure.
-   Conduct a release-readiness review.

These are planning placeholders, not permission to add more product
features. Claude should split phases into concise sub-phases with
acceptance criteria once the architecture is known.

## 4. Testing expectations

Prioritise tests for: - Matching correctness, including concurrent users
and duplicate matching attempts. - Block enforcement. - Session/identity
permissions. - Connection-request state transitions and mutual
acceptance. - Message delivery and access control. - Message expiry and
deletion. - Rate limits and abuse-sensitive endpoints. - WebSocket
disconnect/reconnect behaviour. - Critical database integration and
migrations.

Use unit tests for meaningful business rules, integration tests for
database/transport boundaries, and a small number of end-to-end tests
for essential user journeys. Avoid tests that merely mirror every line
of implementation.

## 5. Git workflow

Keep Git simple.

-   `main` is the stable integration branch.
-   Create one working branch for the current phase, for example
    `phase/1-foundation`.
-   Complete and review the phase on that branch.
-   Run the relevant checks and resolve issues.
-   Merge the completed phase branch into `main`.
-   Delete the completed phase branch after a successful merge.
-   Create a new phase branch for the next phase from the updated
    `main`.

Do not introduce a complex GitFlow model, long-lived development branch
or unnecessary release branches. Use clear, consistent commit messages.
Do not commit secrets, local environment files or generated build
artifacts.

Claude should specify whether merges are performed via pull request or
direct merge based on the team's repository setup, without complicating
the workflow.

## 6. Definition of done

A phase is complete when: - Its acceptance criteria are met. - Relevant
meaningful tests pass. - No known critical regression remains. -
Configuration and documentation are updated where necessary. - The code
follows `CODING_PRINCIPLES.md`. - The phase can be merged without
leaving the main branch knowingly broken.
