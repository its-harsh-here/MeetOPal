# Design Direction --- Jungle Grove

## 1. Status

The core colour palette and overall visual philosophy are locked.
Individual layouts and component treatments remain open to creative
exploration within these constraints.

## 2. Visual identity

**Direction:** Jungle Grove --- dusty botanical, doodly, playful, bold
and welcoming.

The product should feel like opening a beautifully illustrated
sketchbook or drawing book: curious, expressive and a little imperfect.
It should not look like a generic SaaS landing page or a generic
AI-generated interface.

Spotify is an inspiration for confidence, boldness, energy and
expressive composition. Borrow the spirit, not its interface or brand
assets.

## 3. Locked colour palette

  -----------------------------------------------------------------------
  Token             Colour            Hex               Role
  ----------------- ----------------- ----------------- -----------------
  Forest Green      Deep botanical    `#173B32`         Primary brand
                    green                               colour

  Warm Bone         Dusty warm cream  `#E9DDC9`         Main light-mode
                                                        base

  Dusty Terracotta  Muted earthy      `#B65A43`         Accent
                    red-orange                          

  Muted Sage        Dusty grey-green  `#929982`         Supporting tint
  -----------------------------------------------------------------------

The first three are the core brand colours. Muted Sage is a supporting
UI tint, not a fourth core brand colour.

### Colour rules

-   These hex values are locked. Do not change or replace them without
    explicit approval.
-   Build accessible interaction and text states from the palette; check
    contrast rather than assuming every pairing is suitable.
-   Use terracotta deliberately for emphasis, calls to action and
    selected states. Do not paint every control with the accent.
-   Use Forest Green and Warm Bone as the principal contrast.
-   Muted Sage supports secondary surfaces, chips and subtle details.
-   Create a coherent dark mode using the same colour identity. Dark
    mode may use carefully derived darker/lighter tints, but must not
    redefine the core palette.
-   Avoid gradients as a substitute for visual design.

## 4. Typography

-   Use expressive, non-generic display typography with a playful,
    hand-drawn or sketchbook-like character.
-   Pair it with a highly legible body/interface typeface.
-   Typography should feel intentional and characterful, not childish or
    difficult to read.
-   Avoid defaulting to Inter/Roboto everywhere.
-   Research font licensing, performance and language coverage before
    selecting fonts.
-   Use the expressive display face selectively; readability wins in
    chat and utility interfaces.

## 5. Illustration and graphic language

-   Doodly botanical elements, leaves, tiny creatures, hand-drawn marks,
    imperfect shapes and sketchbook-style details are encouraged.
-   Prefer a small coherent illustration system over random decorative
    assets.
-   Use texture and visual imperfection subtly to create the dusty,
    tactile atmosphere.
-   Avoid stock illustrations, generic AI-style blobs, gratuitous
    floating cards and decorative noise.
-   Do not imitate another product's artwork or use unlicensed assets.

## 6. Layout philosophy

-   Keep the experience simple, intuitive and easy to navigate.
-   Give Claude creative freedom over composition, spacing, layout and
    component treatment, using the approved skills and references.
-   Explore editorial typography, asymmetry, bold colour blocking,
    playful compositions and deliberate negative space.
-   Avoid predictable template layouts where possible, especially a
    generic centred hero with a stack of feature cards.
-   Creativity must serve the product and its usability. Do not make the
    interface complicated just to look different.
-   The chat flow must remain immediately understandable.

## 7. Doodly influence by screen

  -----------------------------------------------------------------------
  Screen                              Desired expression
  ----------------------------------- -----------------------------------
  Landing page                        Strong personality: expressive
                                      typography, illustrations and
                                      playful composition

  Identity picker                     Strong personality: quirky avatars,
                                      names and hand-drawn details

  Stranger chat                       Moderate personality: subtle
                                      doodles, characterful buttons and
                                      restrained playful details

  Connected chat                      Moderate-to-low personality; keep
                                      messages central

  Settings and utility UI             Minimal; prioritise clarity and
                                      function
  -----------------------------------------------------------------------

The chat interface should feel like the same product, but decoration
must never compete with the conversation.

## 8. UX principles

-   Minimise friction between opening the app and starting a
    conversation.
-   Make primary actions obvious.
-   Make waiting, matching, disconnecting, skipping and reporting states
    clear.
-   Keep controls familiar and predictable even when their visual
    treatment is playful.
-   Use motion purposefully and sparingly. Respect reduced-motion
    preferences.
-   Ensure responsive layouts, keyboard accessibility and visible focus
    states.
-   Do not sacrifice accessibility for the aesthetic.

## 9. Design skills and research instructions for Claude

Before substantial frontend implementation, inspect the current
installation instructions, compatibility and usage guidance for these
skills:

1.  **Anthropic `frontend-design`** --- primary frontend design and
    implementation guidance.
2.  **Impeccable** --- design critique, typography, layout and interface
    refinement.
3.  **Unslop** --- identify and remove generic AI-looking interface
    patterns.
4.  **Emil Kowalski's animation skills** --- interaction and motion
    quality; use where relevant, not everywhere.
5.  **Meta design skill** --- investigate the specific design
    skill/repository referenced by the product owner. Verify its actual
    origin, maintenance and instructions; do not assume it is an
    official Meta product without evidence.

Claude should: - Find the canonical repositories/documentation for each
skill. - Check whether the skill is appropriate for the current Claude
Code environment. - Install/configure only relevant skills using their
documented instructions. - Avoid duplicate or conflicting skills and
avoid blindly installing untrusted scripts. - Report what was installed,
what could not be installed and why. - Use the skills to improve
execution, not to override this approved design direction.

## 9a. Owner amendment, 2026-12-25: more play

The product owner asked for an interface that is "as interactive and
gamified as possible". This loosens the restraint in sections 7 and 8:
the waiting screen may be a small game, and the chat may carry a playful
stage above the messages. Everything else stands, including the palette,
the Jungle Grove direction, reduced motion and accessibility. Details
and limits are decisions O10 and O12 in `ARCHITECTURE.md`.

The words come first: whatever is on the table, the latest message and
the message field stay visible, down to a 360 by 640 phone.

## 10. Non-negotiables

-   Do not alter the locked core colours.
-   Do not change the doodly, dusty botanical Jungle Grove philosophy.
-   Do not turn the product into a generic SaaS template.
-   Do not copy Spotify's interface or brand assets.
-   Do not overdecorate the chat experience.
-   Do not add product features as part of visual exploration.
-   If a design decision materially changes the established philosophy,
    ask the product owner first.
