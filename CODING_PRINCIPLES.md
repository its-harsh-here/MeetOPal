# Coding Principles

## 1. Core philosophy

Write clean, simple, maintainable code. Prefer the straightforward
solution over cleverness or unnecessary complexity.

These principles are guardrails, not a reason to create excessive
abstractions, layers, rules or documentation.

## 2. Principles

### Simplicity

-   Choose the simplest solution that correctly meets the requirement.
-   Avoid clever, obscure or overly generic code.
-   Do not solve hypothetical future problems without a concrete need.

### Reuse without overengineering

-   Reuse existing code and components where it makes sense.
-   Avoid duplication, but do not force unrelated behaviour into a
    shared abstraction.
-   Create abstractions when they remove real duplication or clarify a
    meaningful boundary.
-   Do not create generic frameworks or utility layers for one-off
    operations.

### Structure and separation

-   Keep the repository and Spring Boot application consistently
    organised.
-   Separate responsibilities and keep modules/classes cohesive.
-   Keep dependencies flowing through clear boundaries.
-   Avoid god classes, circular dependencies and unrelated
    responsibilities bundled together.
-   Follow established Java and Spring Boot conventions where they fit
    the architecture.

### Readability

-   Use clear names and straightforward control flow.
-   Keep methods and classes focused.
-   Avoid deeply nested logic where a simpler structure is possible.
-   Prefer explicit, understandable behaviour over unnecessary
    indirection.

### Comments

-   Keep comments minimal.
-   Add comments only when they explain non-obvious intent, constraints
    or reasoning that the code itself cannot communicate clearly.
-   Do not add redundant comments that simply narrate the code.

### Error handling and validation

-   Validate untrusted input at appropriate boundaries.
-   Handle expected failures explicitly and consistently.
-   Do not swallow exceptions or return misleading success responses.
-   Avoid exposing internal details, secrets or sensitive data in
    errors.

### Security and configuration

-   Keep secrets and environment-specific configuration out of source
    control.
-   Enforce permissions and business rules server-side.
-   Never log or record in telemetry: message bodies, report notes,
    credentials, tokens, cookies, IP addresses or display names. See
    `ARCHITECTURE.md` section 13.
-   Use secure defaults and follow the approved architecture's trust
    boundaries.

### Testing

-   Write tests where they provide meaningful confidence: business
    rules, security-sensitive behaviour, integration boundaries,
    concurrency and critical user flows.
-   Prefer a smaller set of useful tests over a large volume of shallow
    tests.
-   Do not test trivial implementation details without a reason.
-   Keep tests understandable and maintainable.
-   Control time with an injected clock and control concurrency with
    explicit synchronisation. Do not use sleeps to make a test pass.

### Dependencies

-   Avoid unnecessary libraries and dependencies.
-   Prefer established, maintained dependencies with a clear purpose.
-   Do not add a dependency for functionality that is trivial and better
    implemented simply in the existing stack.

## 3. Non-goals

These principles do not mean: - Abstracting every class or operation. -
Creating interfaces with only one implementation without a meaningful
boundary or testing/design reason. - Adding layers just to follow a
pattern mechanically. - Writing comments for every method. - Maximising
test count. - Premature optimisation or premature distributed
architecture. - Building for hypothetical scale at the expense of a
reliable MVP.

## 4. Review question

Before adding code, ask: **Does this solve a real requirement in the
simplest maintainable way, and does it belong here?**

If not, do not add it.
