# MVP --- Anonymous 1:1 Chat

## 1. Product overview

Build a lightweight, anonymous 1:1 text-chat product that pairs people
who are currently online with strangers. The initial distribution can be
within the founders' college network, but the product is open to anyone
and must not imply official college affiliation or require college
verification.

The product should make starting a conversation immediate and
low-friction. Its personality comes from a distinctive, playful identity
and visual experience---not from a large collection of features.

## 2. Product principles

-   Start a conversation quickly; avoid unnecessary onboarding.
-   Keep the experience simple, playful, welcoming and easy to
    understand.
-   Anonymous does not mean consequence-free: provide basic abuse
    prevention and reporting.
-   Preserve user privacy and be precise about what is and is not
    stored.
-   Build only what is needed for the agreed MVP. Do not expand scope
    speculatively.
-   Design and implementation must remain deployable and maintainable,
    not just work locally.

## 3. Intended user journey

1.  A visitor opens the landing page.
2.  The page communicates the product clearly and may show the number of
    people currently online, if that number can be calculated reliably.
3.  The visitor chooses or receives a temporary playful identity
    (generated name and avatar).
4.  The visitor starts chatting.
5.  The system matches them with an available stranger.
6.  They exchange text messages in a simple chat interface.
7.  Either participant can skip/end the conversation, report the other
    participant, or block them.
8.  The user can return to the home screen and change their identity.
9.  A small recent-strangers list lets the user see a limited number of
    previous conversation partners and optionally send a connection
    request.

## 4. MVP features

### 4.1 Landing page and entry

-   Clear product explanation and prominent start action.
-   Show an online count only if the number is meaningful and reasonably
    fresh; do not fabricate or inflate it.
-   No college email, student ID, OTP or institutional verification.
-   Do not describe the product as college-only or college-affiliated.
-   Keep entry friction low. The implementation may establish an
    anonymous session behind the scenes.

### 4.2 Playful identity

-   Provide randomly generated display names (examples: Zebra Fox,
    Cosmic Frog) and a set of avatars.
-   The identity is a playful pseudonym, not a verified representation
    of a person's gender or real identity.
-   Users can change their name/avatar from the home experience.
-   The current direction favours an identity that remains stable during
    a user's active use, rather than changing on every message. Claude
    should specify the exact session/persistence behaviour and document
    it before implementation.
-   Do not collect unnecessary profile information.

### 4.3 Matching

-   Match a user with one currently available stranger for a 1:1 text
    conversation.
-   Prevent a user from being matched with themselves or with someone
    they have blocked.
-   Avoid duplicate simultaneous matches and handle disconnects,
    abandoned queue entries and race conditions.
-   Provide clear waiting, matched, reconnecting and no-match states.
-   The matching policy should be simple for the MVP. Do not introduce
    complex ranking or recommendation logic.
-   Whether matching is immediate or uses a defined active time window
    remains an implementation/product decision to validate; do not
    silently assume a time-window launch model.

### 4.4 Stranger chat

-   Text-only messaging for the MVP.
-   Familiar, straightforward messaging interactions.
-   Support basic message display and sending, timestamps where useful,
    and clear connection status.
-   Users can skip/end the current conversation.
-   Users can report or block the current stranger.
-   Do not add media uploads, voice/video, group chats, message search,
    read receipts or elaborate chat features to the MVP unless
    explicitly approved later.

### 4.5 Recent strangers

-   Show a small rolling list of up to five recent conversation
    partners, not a permanent full chat history.
-   Display the pseudonym/identity the other person used during that
    conversation.
-   Order by recency. Older entries roll off as newer conversations are
    added.
-   The list is a lightweight way to recognise a previous stranger, not
    a social activity feed.
-   The precise retention and storage model must be defined in the
    technical design.

### 4.6 Connection requests

-   A user may send a connection request to someone in their
    recent-strangers list, including someone they may have skipped
    accidentally.
-   A connection request is separate from an active chat.
-   No persistent direct messaging is available unless both users
    accept.
-   On mutual acceptance, create a connection between the two anonymous
    identities.
-   The product may allow each person to choose a connection-specific
    display label/identity; define the smallest clear UX for this.
-   Prevent repeated, spammy requests and provide accept/decline or
    equivalent controls.
-   Do not turn this into a full social network.

### 4.7 Connected-user messages

-   After mutual acceptance, allow lightweight 1:1 text messaging.
-   Messages should be short-lived rather than becoming a permanent chat
    archive.
-   A two-hour expiry was discussed as an example, but the final
    retention duration is intentionally undecided. Claude should
    recommend a practical value based on UX, privacy, operational needs
    and implementation complexity, and record the decision for approval.
-   Expiry must be enforced by the system, not merely hidden in the UI.
-   Do not imply end-to-end encryption unless the actual protocol and
    key management provide it.

### 4.8 Blocking and reporting

-   Users can block another user. A blocked pair must never be matched
    again.
-   Users can report a conversation partner.
-   Reports should capture only the minimum evidence needed to
    investigate abuse, with clear retention and access restrictions.
-   Start with a proportionate report-driven moderation process. Do not
    build an elaborate moderation console or LLM moderation pipeline
    into the MVP without evidence that it is needed.
-   Claude must design practical abuse controls for an anonymous
    public-facing service: rate limits, spam prevention, queue abuse
    prevention, and safe handling of reports.
-   Define what evidence is retained when a user reports a message,
    because messages are otherwise intended to be ephemeral.

## 5. Privacy and data lifecycle requirements

These are product requirements, not permission to make unverified
security claims.

-   Stranger-chat messages should not become a permanent chat history.
-   The intended experience is that messages are not retained after the
    conversation ends, except for narrowly defined, user-reported
    evidence or operational/security records where necessary.
-   Messages must be protected in transit using standard transport
    security.
-   Connected-user messages should expire after a defined short
    retention period.
-   Clearly distinguish deletion from the active interface, deletion
    from application storage, backups, logs and legally/operationally
    retained report evidence.
-   Do not log message bodies, tokens, secrets or unnecessary personal
    data.
-   Do not claim that conversations are "end-to-end encrypted" unless
    the implemented design genuinely provides E2EE.
-   Do not claim that nobody can ever access message content. Explain
    the actual system behaviour accurately.
-   Establish retention periods and deletion jobs/behaviour in the
    architecture and deployment documentation.

## 6. Explicitly out of scope for the MVP

Unless the product owner explicitly changes scope:

-   College email/student-ID verification or campus-only access.
-   Official college branding, affiliation or endorsement claims.
-   Audio/video calls, image/file sharing and group chats.
-   Large suites of games, icebreakers or engagement mechanics. (Amended
    by the owner on 2026-12-25: playful interaction is wanted. See
    decisions O10 and O12 in `ARCHITECTURE.md` for what that covers.)
-   Blind-date mode or gender-based matching.
-   Full social profiles, follower systems or public feeds.
-   Permanent chat history or a full-featured messenger.
-   Complex recommendation/ranking algorithms.
-   LLM-based moderation as a default MVP dependency.
-   Paid features, subscriptions or advertising.
-   Features added solely because they are technically interesting.

## 7. Quality requirements

-   Responsive, usable on common mobile and desktop screen sizes.
-   Fast entry into the matching flow.
-   Reliable real-time message delivery and clear reconnect behaviour.
-   Graceful handling of refreshes, disconnects, duplicate events and
    stale sessions.
-   Server-side enforcement of blocking, rate limits, connection
    permissions and message expiry.
-   Secure configuration and secrets handling.
-   Meaningful tests for critical business rules and integration
    boundaries.
-   A deployment approach that can be operated and maintained by a small
    team.

## 8. Decisions Claude must surface before implementation

Claude should research and recommend, rather than silently invent,
decisions for:

-   Anonymous session lifecycle and identity persistence.
-   Matching queue semantics and concurrency handling.
-   Recent-stranger retention and how a returning user is recognised.
-   Connection-request expiry and state transitions.
-   Connected-message expiry duration.
-   What is retained for abuse reports and for how long.
-   Online-count calculation and its limitations.
-   Rate limits and anti-abuse thresholds.
-   Operational logging and monitoring.

Record recommendations, trade-offs and any decisions requiring
product-owner approval in the appropriate technical documents. Do not
expand the MVP while resolving these questions.
