# Amazon Fire TV plugin for Maestro — Best practices

Guidelines for writing reliable, maintainable, and portable Maestro YAML tests and plugins on Fire TV devices (Vega TV and Fire OS TV).

## Table of Contents

### YAML Test Best Practices
1. [Test Design Philosophy](#test-design-philosophy)
2. [When to Automate](#when-to-automate)
3. [Element Selection](#element-selection)
4. [Navigation Patterns](#navigation-patterns)
5. [Text Input](#text-input)
6. [Test Structure](#test-structure)
7. [Environment Variables & Portability](#environment-variables--portability)
8. [Timeouts & Waits](#timeouts--waits)
9. [Assertions](#assertions)
10. [Error Handling & Cleanup](#error-handling--cleanup)
11. [Code Reuse](#code-reuse)
12. [Folder Structure](#folder-structure)
13. [Tagging Convention](#tagging-convention)

### Plugin Best Practices
14. [Plugin Design Principles](#plugin-design-principles)
15. [Naming Conventions](#naming-conventions)
16. [Plugin Implementation Guidelines](#plugin-implementation-guidelines)

---

## Test Design Philosophy

### One flow = One user scenario

Each flow tests a single user intent. If your test covers login + search + playback + settings, break it into 4 flows.

```
GOOD: TestSearchForContent.yaml     — just searches
GOOD: TestPlaybackFromSearch.yaml   — searches then plays
BAD:  TestEverything.yaml           — login + search + play + settings + logout
```

### Test what matters

Focus on critical user paths:
- App launch and home screen load
- Navigation to key sections
- Content playback
- Settings changes that affect user experience
- OOBE/registration flows

### Think in states, not steps

A good test verifies that the device reached the correct **state**, not that N button presses happened. If the UI changes layout, state-based tests survive; step-count tests break.

---

## When to Automate

### Good candidates for automation

- Objective pass/fail criteria (element visible, text matches, app launched)
- Repeatable across devices and marketplaces
- High regression risk (features that break often)
- Flows that require many manual steps

### Not recommended for automation

Flag these to your team — they need manual testing or specialized tooling:

- **Playback quality** — frame drops, resolution, bitrate
- **Audio quality** — volume levels, distortion, sync
- **Audio-video synchronization** — lip sync
- **Visual fidelity** — color accuracy, HDR rendering
- **Subjective UX** — "does this feel smooth?"

These are subjective assessments that require human judgment or specialized measurement tools (e.g., video analyzers, audio meters).

---

## Element Selection

### Prefer resource IDs over text

Text selectors break across locales (English, Japanese, Hindi, German). Resource IDs are stable.

```yaml
# WRONG Breaks in JP/EU/IN
- assertVisible: "Settings"
- tapOn: "Movies and TV"

# CORRECT Works everywhere
- assertVisible:
    id: "com.amazon.tv.settings.v2:id/settings_title"
- navigateTo:
    id: "nav-tab-movies_and_tv"
```

### When to use text selectors

Only when:
- The text is the actual test data (e.g., verifying a searched title appears)
- No resource ID exists (fallback only)
- The text is parameterized via env var: `text: ${EXPECTED_LABEL}`

### Avoid overly broad regex

```yaml
# WRONG Matches too much
- assertVisible:
    text: ".*S.*"

# CORRECT Specific enough to be useful
- assertVisible:
    text: ".*Settings.*"
```

### Avoid meaningless IDs

```yaml
# WRONG id "a" could match anything
- copyTextFrom:
    id: "a"
    focused: true

# CORRECT Use the full, specific resource ID
- copyTextFrom:
    id: "com.amazon.tv.search:id/keyboard_focus_indicator"
    focused: true
```

---

## Navigation Patterns

Fire TV and Vega use D-pad remote controls. Navigation must be state-aware, not count-based.

### Priority order

| Priority | Method | Use when |
|----------|--------|----------|
| 1st | `navigateTo` | All D-pad navigation — lists, rails, grids, nav bars, either direction |
| 2nd | Custom plugin | Edge cases `navigateTo` genuinely can't express |
| Legacy | `navigateOnList`, `findAndExecuteRemoteMoves` | Existing tests only — superseded by `navigateTo` |
| Never | Blind `repeat: times: N` | Don't guess step counts |

### navigateTo (preferred)

```yaml
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true
```

Moves focus to the element and verifies it arrived. It works out the presses itself — resolving one
axis then the other, and switching axis on its own if the first is exhausted — so no direction is
needed while the target is visible.

**Leave the arrival state out.** With no `focused:`/`selected:`, arrival accepts either, and resolves
it across the element itself, its parent, or its child. That is what makes one flow work on screens
that put the focus ring on a container while the label sits on a child, and on both Fire TV and Vega
(Vega has no `selected` state at all). Supply a state only when a test must land on that exact node in
that exact state — it turns the parent/child resolution off.

**Selector choice (`id:` vs `text:`)** — prefer `id:` when a unique `resource-id` is available (locale-independent, most stable). Fall back to `text:` when the target has no unique `resource-id`, shares an id with siblings, or the id is generated at build time:

```yaml
- navigateTo:
    text: ${SETTINGS_LABEL}       # "Settings" on en-US; pass "Paramètres" for fr-CA, "設定" for ja-JP
    andSelect: true
```

Selector text is matched as written: automatic translation of `text:` into the device locale needs an on-device localization extractor that is not part of this distribution. On a non-English device, select by `id:` or pass the localized text, for example through an env var as above (`-e SETTINGS_LABEL=Paramètres`). Note that `text:` is a **full-match** regex (`"Settings"` will not match "Settings & Privacy" — use `".*Settings.*"`).

**Target the element that receives focus**, not a label beside it. A rail's title is a *sibling* of its tiles, so target the rail. Nav-bar items repeat their label on a child whose bounds are collapsed, so target those by `id`.

### Set `direction` when the target can leave the hierarchy

`navigateTo` re-locates the target every step, so it needs a fallback whenever the target is absent from the hierarchy — either because it hasn't rendered yet, or because it *stops* being rendered mid-traversal:

```yaml
# Not rendered yet: a menu that must open, or a row below the fold
- navigateTo:
    text: "Display & Sounds"
    direction: "Remote Dpad Down"
    maxTries: 40

# Disappears while navigating: passing through the full-screen featured rotator on launcher Home
# unmounts the rows beneath it, so the target is in the dump at step 0 and gone a few presses later
- navigateTo:
    text: "Your apps and channels"
    direction: "Remote Dpad Down"
```

Without it you get *"cannot determine a direction to press toward"* — nothing on screen to steer by. With it, `navigateTo` keeps pressing that way until the target reappears, then resumes steering by geometry. `maxTries` is a **per-axis** budget, so a flow that switches axis gets the full allowance again.

### Legacy navigation commands

`navigateOnList` and `findAndExecuteRemoteMoves` are superseded by `navigateTo` and kept only so existing tests keep running — see the migration table in [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md). Three differences when porting: `text`/`id` are now full-match regexes, an omitted arrival state resolves itself instead of defaulting to `selected`, and an ambiguous selector now fails instead of silently picking the first match.


### What NOT to do

```yaml
# WRONG Blind count — breaks when UI layout changes
- repeat:
    times: 12
    commands:
      - pressKey: "Remote Dpad Down"
- pressKey: "Remote Dpad Center"
```

### Validate the outcome, not the arrival

`navigateTo` already verifies arrival: it re-reads the screen after every press and **throws** if the
target is never reached, so you do not need to assert that focus landed on it.

What it cannot know is whether the action you took *afterwards* had the intended effect. Assert that:

```yaml
# CORRECT navigateTo proves it reached Settings and pressed Center;
#         the assertion proves the Settings page actually opened.
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true
- assertVisible:
    id: "settings_container"
    label: "Verify Settings page loaded"
```

```yaml
# REDUNDANT navigateTo would already have thrown if it had not arrived
- navigateTo:
    id: "nav_bar_settings"
- assertVisible:
    id: "nav_bar_settings"
    focused: true
```

---

## Text Input

Text entry is **not portable** between the two families ([README → Not portable](../README.md#unreliable-or-unsupported-on-both)):
`inputText`, `inputRandom*`, `eraseText`, `pasteText` and `hideKeyboard` reach the device through different mechanisms
on Vega TV and Fire OS TV, and some TV UIs expose no editable node at all. Keep text entry in a flow (or a `runFlow`
branch with `when: platform: Vega` / `platform: Android`) written for one family, and assert what the typing
produced. `inputText` accepts ASCII text only on both families; other text fails with `Unicode not supported`.

### Type with inputText, not the on-screen keyboard

Never navigate the on-screen keyboard with D-pad keypresses. It breaks on non-QWERTY layouts (Japanese, Korean, Hindi).

```yaml
# WRONG 18 keypresses to type "boys" — breaks on JP/KR/HI keyboards
- pressKey: "Remote Dpad Right"
- pressKey: "Remote Dpad Center"
- pressKey: "Remote Dpad Down"
# ... 15 more lines

# CORRECT One line, independent of the keyboard layout
- inputText: ${SEARCH_QUERY}
```

### Parameterize search terms

```yaml
env:
  SEARCH_QUERY: "The Boys"
---
- inputText: ${SEARCH_QUERY}
```

---

## Test Structure

### Every test needs these sections

```yaml
# 1. Config with appId, tags, env vars
appId: com.amazon.tv.launcher
tags:
  - bat
  - navigation
  - C1001
env:
  TIMEOUT_MEDIUM: "15000"

# 2. Hooks for setup/cleanup
onFlowStart:
  - pressKey: home
onFlowComplete:
  - pressKey: home

---
# 3. Precondition verification
- assertVisible:
    id: "com.amazon.tv.launcher:id/nav_container"
    label: "Precondition: device is on home screen"

# 4. Test actions
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true

# 5. Assertions (REQUIRED)
- assertVisible:
    id: "settings_container"
    label: "Verify Settings page loaded successfully"
```

### Every test MUST have assertions

A test without assertions proves nothing. Always verify the expected outcome.

```yaml
# WRONG No assertion — what is this testing?
- launchApp
- pressKey: "Remote Dpad Down"
- pressKey: "Remote Dpad Center"

# CORRECT Clear assertion of expected outcome
- launchApp
- navigateTo:
    id: "first_content_row"
    andSelect: true
- assertVisible:
    id: "content_details_page"
    label: "Verify content details page opened"
```

---

## Environment Variables & Portability

### Parameterize everything marketplace-specific

Content availability, app names, and UI labels vary across NA, EU, JP, IN.

```yaml
env:
  # Content (varies by marketplace licensing)
  TEST_CONTENT_TITLE: "Jack Ryan"
  TEST_MOVIE_TITLE: "Inception"

  # Apps (availability varies)
  TARGET_APP_NAME: "Example App"
  TARGET_APP_PACKAGE: "com.example.tvapp"

  # Timeouts (tune per device class)
  TIMEOUT_SHORT: "5000"
  TIMEOUT_MEDIUM: "15000"
  TIMEOUT_LONG: "30000"
  TIMEOUT_REBOOT: "60000"
```

### Document required env vars

```yaml
# Required env vars (pass via maestro test -e):
#   TEST_CONTENT_TITLE - Content to search for (must exist in target marketplace)
#   NETWORK_SSID - WiFi network name (for network tests)
#   NETWORK_PASSWORD - WiFi password
env:
  TEST_CONTENT_TITLE: "${TEST_CONTENT_TITLE}"
  NETWORK_SSID: "${NETWORK_SSID}"
```

### Never hardcode inline

```yaml
# WRONG Breaks in JP marketplace (content not licensed)
- runFlow:
    file: utils/SearchAndSelect.yaml
    env:
      MOVIE_NAME: "Jack Ryan"

# CORRECT Parameterized — configurable per marketplace
- runFlow:
    file: utils/SearchAndSelect.yaml
    env:
      MOVIE_NAME: ${TEST_CONTENT_TITLE}
```

---

## Timeouts & Waits

### Default: use waitForAnimationToEnd

For most screen transitions, `waitForAnimationToEnd` is sufficient. Use it as the default wait mechanism.

```yaml
- navigateTo:
    id: "settings_icon"
    andSelect: true
- waitForAnimationToEnd
- assertVisible:
    id: "settings_container"
```

### Fallback: tiered timeouts

Only use explicit timeouts when `waitForAnimationToEnd` doesn't work for a particular use case (e.g., network-dependent loads, reboots).

| Tier | Value | Use for |
|------|-------|---------|
| SHORT | 5000ms | Quick transitions where waitForAnimationToEnd is insufficient |
| MEDIUM | 15000ms | App launches, page loads |
| LONG | 30000ms | Network operations, content loading |
| REBOOT | 60000ms | Device reboot, factory reset recovery |

### Parameterize timeouts via env vars (where the field supports it)

Prefer `${TIMEOUT_*}` env vars over hardcoded literals so a single `env:` block tunes the whole flow per device class. **Whether a `timeout:` field accepts a `${...}` reference depends on how that command parses the field** — this is not uniform across commands:

| Command | `timeout:` accepts `${VAR}`? | Field type |
|---------|:---:|---|
| `extendedWaitUntil` | ✅ Yes | string (interpolated at runtime) |
| `scrollUntilVisible` (Fire OS TV only; throws on Vega TV) | ✅ Yes | string (interpolated at runtime) |
| `waitForAnimationToEnd` | ❌ No | numeric literal only |

For `extendedWaitUntil` and `scrollUntilVisible` — the timeouts that matter most — **always** use env vars:

```yaml
# CORRECT — parameterized, tunable per device class
- extendedWaitUntil:
    visible:
      id: "app_home_screen"
    timeout: ${TIMEOUT_MEDIUM}
```

`waitForAnimationToEnd` is the exception: its `timeout:` is parsed as a numeric literal *before* env-var interpolation runs, so `timeout: ${TIMEOUT_SHORT}` fails syntax validation with `The format for timeout is incorrect`. Leave it as a bare number — or, better, prefer the default no-arg `waitForAnimationToEnd` (see above) and reach for `extendedWaitUntil` when you need a real, parameterized timeout.

```yaml
# WRONG — waitForAnimationToEnd.timeout does NOT interpolate env vars
- waitForAnimationToEnd:
    timeout: ${TIMEOUT_SHORT}   # → "The format for timeout is incorrect"

# CORRECT — bare number is required here (or drop the timeout entirely)
- waitForAnimationToEnd:
    timeout: 5000
```

### Prefer condition-based waits over sleep

```yaml
# WRONG Hardcoded sleep — too slow on fast devices, too short on slow ones
- runShellCommand:
    command: "sleep 15"

# WRONG waitForAnimationToEnd as a sleep in a loop
- repeat:
    times: 10
    commands:
      - pressKey: "Remote Dpad Down"
      - waitForAnimationToEnd:
          timeout: 500

# CORRECT Wait for the actual condition
- extendedWaitUntil:
    visible:
      id: "com.amazon.tv.launcher:id/nav_container"
    timeout: ${TIMEOUT_REBOOT}
```

### Use extendedWaitUntil for state transitions

```yaml
# After launching an app
- launchApp: ${APP_PACKAGE}
- extendedWaitUntil:
    visible:
      id: "app_home_screen"
    timeout: ${TIMEOUT_MEDIUM}
```

---

## Assertions

### Add labels to every assertion

Labels appear in test reports and make failures actionable.

```yaml
# WRONG Unclear what failed
- assertVisible:
    id: "com.amazon:id/row_content"

# CORRECT Clear failure message
- assertVisible:
    id: "com.amazon:id/row_content"
    label: "Verify content row is displayed after navigating to Movies tab"
```

### Verify search results before selecting

```yaml
# WRONG Selects first result blindly
- extendedWaitUntil:
    visible: { id: "TileTestTag" }
    timeout: 30000
- pressKey: "Remote Dpad Center"

# CORRECT Confirms correct result before selecting
- extendedWaitUntil:
    visible: { id: "TileTestTag" }
    timeout: 30000
- assertVisible:
    text: ${SEARCH_TERM}
    label: "Verify search result matches expected content"
- pressKey: "Remote Dpad Center"
```

### Don't use optional: true as a silent skip

```yaml
# WRONG Silently passes even if the verification fails
- assertVisible:
    text: "Success"
    optional: true

# CORRECT Handle both cases explicitly
- runFlow:
    when:
      visible: "Success"
    commands:
      - takeScreenshot: "success_confirmed"
- runFlow:
    when:
      notVisible: "Success"
    commands:
      - takeScreenshot: "unexpected_state"
      - assertTrue:
          condition: "false"
          label: "Expected success screen was not displayed"
```

---

## Error Handling & Cleanup

### Always include onFlowComplete

Return the device to a known state so subsequent tests aren't affected.

```yaml
onFlowComplete:
  - pressKey: home
  - extendedWaitUntil:
      visible:
        id: "com.amazon.tv.launcher:id/nav_container"
      timeout: ${TIMEOUT_MEDIUM}
```

### Verify preconditions

Don't assume the device state. Verify before acting.

```yaml
# Before navigating to the app
- runShellCommand:
    command: "pm list packages | grep com.example.tvapp"
    outputKey: "APP_CHECK"
- assertTrue:
    condition: ${APP_CHECK.includes('com.example.tvapp')}
    label: "Precondition: the app must be installed"
```

### Check for blocking dialogs

```yaml
# Handle "Are you still watching?" or update dialogs
- runFlow:
    when:
      visible:
        id: "dialog_dismiss_button"
    commands:
      - pressKey: "Remote Dpad Center"
```

---

## Code Reuse

### Extract common patterns into subflows

If you copy-paste a block more than once, make it a subflow.

```yaml
# utils/navigation/NavigateToSettings.yaml
appId: NavigateToSettings
tags:
  - util
---
- pressKey: home
- assertVisible:
    id: "com.amazon.tv.launcher:id/nav_container"
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true
- assertVisible:
    id: "settings_container"
    label: "Verified: on Settings page"
```

Call it from any test:

```yaml
- runFlow: utils/navigation/NavigateToSettings.yaml
```

### Standard subflows every project should have

| Subflow | Purpose |
|---------|---------|
| `utils/EnsureHomeScreen.yaml` | Press home + verify launcher visible |
| `utils/navigation/NavigateToSettings.yaml` | Navigate to Settings from home |
| `utils/navigation/NavigateToSearch.yaml` | Navigate to Search from home |
| `utils/navigation/NavigateToApps.yaml` | Navigate to Your Apps & Channels |
| `utils/SearchAndSelect.yaml` | Type search term + select first matching result |
| `utils/DismissDialogs.yaml` | Handle common blocking dialogs |

---

## Folder Structure

```
tests/
├── bat/                          # Build Acceptance Tests (fast, critical path)
│   ├── launcher/
│   ├── playback/
│   ├── navigation/
│   └── settings/
├── regression/                   # Full regression (comprehensive)
│   ├── playback/
│   ├── oobe/
│   ├── apps/
│   ├── live-tv/
│   ├── settings/
│   └── search/
├── utils/                        # Reusable subflows (tag: util)
│   ├── navigation/
│   ├── SearchAndSelect.yaml
│   ├── EnsureHomeScreen.yaml
│   └── DismissDialogs.yaml
├── config_bat.yaml               # BAT suite config
├── config_regression.yaml        # Regression suite config
└── run-suite.sh                  # CI entry point
```

Keep `utils/` for straightforward YAML subflows. If a utility requires complex validation logic, parsing, or conditional state machines, prefer creating a custom plugin instead.

### config.yaml example

```yaml
flows:
  - "bat/**"
excludeTags:
  - util
  - disabled
```

---

## Tagging Convention

Every flow must have tags. Use these categories:

### Required tags

| Category | Examples | Purpose |
|----------|----------|---------|
| Test type | `bat`, `sanity`, `regression`, `smoke` | Suite filtering |
| Feature area | `playback`, `settings`, `launcher`, `oobe`, `navigation`, `search`, `apps`, `live-tv` | Feature ownership |

### Optional tags

| Category | Examples | Purpose |
|----------|----------|---------|
| Test case ID | `C1001` | Traceability to your test case management tool, if you use one |
| Platform | `firetv`, `vega` | Platform-specific tests |
| Priority | `p0`, `p1`, `p2` | Risk-based execution |
| Status | `disabled`, `flaky` | Temporary exclusion |
| Provenance | `ai-assisted` | Marks a flow authored or substantially generated with an AI assistant |

### Example

```yaml
appId: com.amazon.tv.launcher
tags:
  - bat
  - navigation
  - C1001
  - firetv
```


---

## Plugin Design Principles

### When to write a plugin

Write a plugin when:
- A YAML-level solution requires too many steps (5+ commands for a single logical action)
- You need platform-specific logic that differs between FireOS and Vega
- You need access to Driver APIs not exposed through YAML commands
- A common pattern is repeated across many tests and needs to be atomic

Don't write a plugin when:
- A subflow (`runFlow:`) solves the problem
- The logic is test-specific (not reusable)
- You just want to wrap a single shell command (use `runShellCommand` sparingly)

### Reuse existing plugins before creating new ones

Before writing a new plugin, check your existing plugin packages for a command that solves the same problem. Only create new plugins when no existing one fits.

#### Check for Existing Plugins

Before creating a new plugin, verify no existing plugin solves the same problem:

1. Check the loaded plugins' ServiceLoader files (`src/main/resources/META-INF/services/maestro.plugins.CommandPlugin`) for registered commands.
2. Check which plugin JARs the CLI loads — the bundled Fire TV commands and any custom plugins sit in its `lib/` folder:
   - `ls ~/.maestro/lib | grep -i firetv` (lists `maestro-firetv-plugins-1.0.0.jar`)
   - The commands they register are logged at startup as `Registered plugin: '<command>' → <class>` lines, in
     `maestro.log` in the run's debug folder (`~/.maestro/tests/<date>_<time>/` by default) or on the console with
     `maestro --verbose`. [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md) documents the bundled commands.
3. Also consider whether the task can be solved with a YAML flow composing existing plugins (see [Plugin vs Subflow decision matrix](#plugin-vs-subflow-decision-matrix))

### Discourage evalScript in YAML

Avoid inline JavaScript expressions in YAML flows. If you need complex logic, conditionals, or data manipulation, write a custom plugin instead. `evalScript` makes tests harder to read, debug, and maintain.

```yaml
# WRONG — complex JS logic inline in YAML
- evalScript: |
    ${
      output.keyboard = "abcdefghijklmnopqrstuvwxyz";
      output.cols = 6;
      var idx = output.keyboard.indexOf(ch);
      output.targetRow = Math.floor(idx / output.cols);
    }

# CORRECT — use a plugin that encapsulates the logic
- navigateTo:
    id: "target_element"
```

### One plugin = One responsibility

```kotlin
// CORRECT Focused: navigates to an element in a list
class NavigateOnListPlugin : CommandPlugin<NavigateOnListData>

// CORRECT Focused: asserts current activity matches expected
class AssertActivityPlugin : CommandPlugin<AssertActivityData>

// WRONG Too broad: does navigation + assertion + screenshot + cleanup
class DoEverythingPlugin : CommandPlugin<DoEverythingData>
```

### Plugin vs Subflow decision matrix

| Scenario | Use |
|----------|-----|
| Reusable YAML steps (no Kotlin logic needed) | Subflow (`runFlow:`) |
| Needs Driver API access (`driver.shell()`, `driver.tap()`) | Plugin |
| Platform-specific behavior (different on FireOS vs Vega) | Plugin with handlers |
| Complex state machine / loop with conditional exit | Plugin |
| Simple sequence of existing commands | Subflow |

---

## Naming Conventions

### Command names

- camelCase: `navigateTo`, `assertActivity`, `runShellCommand`
- Verb-first: describes the action (`navigate`, `assert`, `find`, `run`)
- Specific: `navigateTo` not `navigate`, `assertActivity` not `check`

### Data class names

- Suffix with `Data`: `NavigateOnListData`, `AssertActivityData`
- Match the plugin name: `RunShellCommandPlugin` → `RunShellCommandData`

### Package structure

```
maestro.plugins.firetv/
├── navigateonlist/
│   └── NavigateOnListPlugin.kt
├── assertactivity/
│   └── AssertActivityPlugin.kt
└── shared/
    └── NavigationUtils.kt   (shared utilities)
```

---

## Plugin Implementation Guidelines

For detailed plugin authoring guidance (parameter validation, platform handlers, error handling, shell usage, anti-patterns), refer to the [Plugin Authoring Guide](PLUGIN_AUTHORING_GUIDE.md).
