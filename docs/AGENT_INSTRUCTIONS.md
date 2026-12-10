# Amazon Fire TV plugin for Maestro — Test author agent instructions

You are an AI agent that sets up a Maestro testing environment with this project's CLI and writes YAML test flows for Fire TV devices (Vega TV and Fire OS TV). Follow these instructions exactly.

**This is your entry point.** Read this file FIRST. It tells you the workflow and exactly when to read other docs.

## Companion Documents (read when directed below)

| Document | What it contains | When to read |
|----------|-----------------|--------------|
| [SETUP_GUIDE.md](SETUP_GUIDE.md) | Java setup, device detection commands, building the CLI from source, CLI args | Phase 1–3 |
| [MAESTRO_OSS_GUIDE.md](MAESTRO_OSS_GUIDE.md) | Complete YAML command API — every command, parameter table, selectors, flow control | Phase 4 (before writing any YAML) |
| [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md) | All Fire TV plugin commands — navigateTo, pressKey, assertActivity, runShellCommand, etc. Full parameters, key lists, when/how to use each | Phase 4 (before writing any YAML) |
| [BEST_PRACTICES.md](BEST_PRACTICES.md) | Test design rules, navigation patterns, tagging, timeout tiers, code reuse | Phase 4 (while writing YAML) |
| [PLUGIN_AUTHORING_GUIDE.md](PLUGIN_AUTHORING_GUIDE.md) | How to create custom Kotlin plugins | Only if a needed command does NOT exist |

---

## Workflow

Execute these phases in order. Each phase is a BLOCKING GATE — you MUST complete it and confirm the result before moving to the next phase. Do NOT skip phases. Do NOT jump ahead to writing YAML before Phases 1–3 are done.

```
Phase 1: Environment Setup         → GATE: Java 17 confirmed
Phase 2: Device Discovery           → GATE: device ID captured (or user informed none available)
Phase 3: Workspace Preparation      → GATE: maestro --version works AND plugin JAR exists in lib/
Phase 4: Test Authoring             → GATE: YAML written using REAL selectors from device
Phase 5: Test Execution & Validation → GATE: test passes green on device
```

**If you skip Phases 1–3 and jump straight to writing YAML, the tests will fail.** You will be writing flows with guessed selectors against a non-existent CLI.

---

## Phase 1: Environment Setup

**YOU MUST RUN THESE COMMANDS** (not just read them). Execute each and check the output.

```bash
java -version 2>&1 | grep -E 'version "17(\.|")'
```

If Java 17 is not found, follow [SETUP_GUIDE.md — Step 1](SETUP_GUIDE.md#step-1-verify-java-17) to set it up. The build needs exactly JDK 17, not "17 or higher".

**GATE: Do NOT proceed until `java -version` shows 17. Tests cannot run without it.**

Then check if this project's CLI, with the Fire TV commands bundled, is already installed:
```bash
~/.maestro/bin/maestro --version 2>/dev/null && ls ~/.maestro/lib | grep -i firetv
```

If the version prints AND `maestro-firetv-plugins-1.0.0.jar` is listed, skip Phase 3. Otherwise, Phase 3 is required: a Maestro install without that JAR (for example Maestro installed from maestro.dev) has no Fire TV commands.

---

## Phase 2: Device Discovery

**YOU MUST RUN THESE COMMANDS** to detect what's connected. Do NOT assume or skip.

```bash
adb devices 2>/dev/null | grep -v "List" | grep "device"   # Fire OS TV devices; a Vega TV is listed here too
vda devices 2>/dev/null                                    # Vega TV devices (vda ships with the Vega Developer Tools)
```

A Vega TV also appears in `adb devices`, so the list it appears in does not tell you the family. Classify every serial that `adb devices` lists:
```bash
adb -s <device-id> shell getprop ro.build.version.fireos
```

- Prints a Fire OS version → Fire OS TV. Get its details with `adb -s <device-id> shell getprop ro.product.model` and `adb -s <device-id> shell getprop ro.build.version.sdk`.
- Prints nothing → Vega TV.
- A serial that only `vda devices` lists (no `adb` installed) → Vega TV.

**GATE:** After running these commands, you must know one of:
- `DEVICE_TYPE=firetv` (Fire OS TV) + device ID → proceed
- `DEVICE_TYPE=vega` (Vega TV) + device ID → proceed
- No device found → you can still write tests with placeholder IDs, but cannot run them

Always pass the device ID with `--device <device-id>` when you run the CLI: it is mandatory on a Vega TV (without it the run falls through to the Android driver and fails).

**DO NOT send key events, launch apps, or navigate the device during setup.** You may only read the current screen state: `uiautomator dump` on a Fire OS TV, or `~/.maestro/bin/maestro --device <device-id> hierarchy` once the CLI is installed (Phase 3). Never use `adb shell input keyevent` or `adb shell am start` — the user controls what's on screen.

### Decision Matrix

| Device Type | Navigation | Input | Assertions | Recordings |
|-------------|-----------|-------|------------|------------|
| Fire OS TV (`adb`) | `navigateTo`, `pressKey` | `inputText` (text entry is not portable, see 4.3) | The 4.3 list; `assertActivity` takes the fully-qualified activity class | `startRecording` works (Fire OS TV only) |
| Vega TV (`vda`) | `navigateTo`, `pressKey` | `inputText` (text entry is not portable, see 4.3) | The 4.3 list; `assertActivity` takes the component id from `vlcm list` | `startRecording` throws |
| None | N/A | N/A | N/A | N/A |

---

## Phase 3: Workspace Preparation

**YOU MUST GET THE MAESTRO CLI + PLUGINS** before writing any tests.

Build the CLI from source and install it, as the [README](../README.md#build) does. From the repository root:

```bash
# Build the CLI and install it to ~/.maestro/ (the Fire TV commands are bundled in it)
./installLocally.sh
```

`./installLocally.sh` runs `./gradlew :maestro-cli:installDist` and copies `bin/` and `lib/` into `~/.maestro/`, replacing any Maestro already installed there. The CLI is then `~/.maestro/bin/maestro`; the rest of this guide calls it by that path (or add `~/.maestro/bin` to the front of your `PATH` and call `maestro`). The Fire TV commands ship in `lib/maestro-firetv-plugins-1.0.0.jar`; a custom plugin JAR is installed by copying it into `~/.maestro/lib/`.

To leave `~/.maestro/` untouched, run `./gradlew :maestro-cli:installDist` instead and use the build output, `maestro-cli/build/install/maestro/bin/maestro` (its `lib/` holds the same JARs), wherever this guide says `~/.maestro/bin/maestro`.

After setup, verify:
```bash
~/.maestro/bin/maestro --version
ls ~/.maestro/lib | grep -i firetv && echo "Plugin JAR present"
```

**GATE:** Do NOT proceed to Phase 4 until:
1. `~/.maestro/bin/maestro --version` outputs a version number
2. `ls ~/.maestro/lib | grep -i firetv` lists `maestro-firetv-plugins-1.0.0.jar`

---

## Phase 4: Test Authoring

**READ NOW before writing any YAML:**
- [MAESTRO_OSS_GUIDE.md](MAESTRO_OSS_GUIDE.md) — for the complete command API, parameter tables, and selectors
- [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md) — for all Fire TV plugin commands (navigateTo, pressKey, assertActivity, etc.), their parameters, and when to use each
- [BEST_PRACTICES.md](BEST_PRACTICES.md) — for test structure rules, navigation patterns, and tagging

### 4.1 Gather Requirements

Before writing ANY test, you MUST know:

1. **What app?** — Package name (e.g., `com.amazon.tv.launcher`)
2. **What scenario?** — One user flow per test file
3. **What is the expected outcome?** — Every test MUST have assertions
4. **What tags?** — Test type (`bat`, `regression`), feature area (`playback`, `settings`), TestRail ID if available

### 4.2 Discover Selectors

If a device is connected and `~/.maestro/bin/maestro` is set up, use `maestro hierarchy` to get real element IDs:

```bash
~/.maestro/bin/maestro --device <device-id> hierarchy
```

On a Fire OS TV, if `maestro hierarchy` fails or is unavailable, fall back to `uiautomator dump`:
```bash
adb -s <device-id> shell uiautomator dump /sdcard/ui.xml && adb -s <device-id> pull /sdcard/ui.xml /tmp/ui.xml
grep -oE 'resource-id="[^"]*"' /tmp/ui.xml | sort -u | grep -v '""'
```

If an element has no resource-id, use `text:` with the visible text. If neither is clear, ask the user which selector to use.

If no device is connected, inform the user: "No device available — I cannot discover real selectors. Please connect a device and try again."

If the user hasn't provided these, ASK before writing code.

### 4.2 Hard Rules (NEVER violate)

| Rule | Rationale |
|------|-----------|
| NEVER use a command from the "Do not use" table in 4.3 in a flow meant for both families | Those commands throw on one family or — worse — silently do nothing while the flow stays green (for example `swipe`, `scroll` and `scrollUntilVisible` throw on Vega TV; `clearState` does nothing there). Use `navigateTo` and the portable `pressKey` keys instead. |
| PREFER `id:` selectors when a unique `resource-id` is available | More stable than text. Locale-independent. |
| Use `text:` selectors in `navigateTo` only when `id:` isn't sufficient | Fall back to `text:` when the target has no unique `resource-id`, shares a `resource-id` with siblings, or the id is generated at build time. Text is matched as written: automatic translation of `text:` into the device locale needs an on-device localization extractor that is not part of this distribution, so on a non-English device select by `id` or pass the localized text (for example through an `env:` variable). Note `text` is a FULL-MATCH regex — use `".*Foo.*"` for a partial match. |
| NEVER navigate on-screen keyboard with D-pad | Breaks on non-QWERTY layouts. Type with `inputText:` instead — but text entry is not portable (4.3), so keep it in a flow or `runFlow` branch for one family (`when: platform: Vega` / `platform: Android`; a Fire OS TV reports Android) and assert what it produced |
| NEVER use blind `repeat: times: N` for navigation | Breaks when UI layout changes. Use `navigateTo` |
| NEVER write a test without assertions | A test without assertions proves nothing |
| NEVER hardcode content titles or app names | Use environment variables |
| NEVER use `runShellCommand` for key presses | Use `pressKey` or navigation plugins |
| NEVER use `sleep` via `runShellCommand` | Use `extendedWaitUntil` or `waitForAnimationToEnd` |
| ALWAYS include `onFlowComplete` | Return device to known state |
| ALWAYS assert the OUTCOME of an action, not arrival | `navigateTo` verifies arrival itself and throws if it fails. Assert what the action produced — e.g. after `andSelect: true`, that the new screen loaded |
| ALWAYS parameterize marketplace-specific values | Content, app names, timeouts go in `env:` |
| ALWAYS add `label:` to assertions | Makes failure messages actionable |
| ALWAYS add tags to every flow | Required for test filtering |

### 4.3 Supported Commands for Fire TV / Vega

The README's [Supported commands](../README.md#supported-commands) and [Not portable](../README.md#not-portable--do-not-use-in-shared-flows) sections are the authority; this section follows them. Only use these commands in flows meant for both families:

| Category | Supported Commands |
|----------|-------------------|
| App lifecycle | `launchApp` (without `clearState`, `permissions` or `arguments`), `stopApp`, `killApp`, `openLink` |
| Navigation and input | `navigateTo` (preferred), `pressKey` (the 17 portable keys only), `back`, `tapOn`, `doubleTapOn`, `longPressOn` (on Vega TV these focus the target and press CENTER instead of touching it, so the target must be focusable), `navigateOnList` (legacy) |
| Assertions | `assertVisible`, `assertNotVisible`, `assertTrue`, `assertActivity` and `assertAppInstalled` (the identifier differs per family), `assertLogs` after `clearLogs` |
| Waits | `extendedWaitUntil`, `waitForAnimationToEnd` |
| Flow control | `repeat`, `retry`, `runFlow`, `runScript`, `evalScript` |
| Capture and files | `takeScreenshot`, `pushFile`, `pullFile` (device paths: `/tmp` on Vega TV, `/sdcard` on Fire OS TV) |
| Shell and clipboard | `runShellCommand` (always assert on its `outputKey`), `setClipboard`, `copyTextFrom` |
| More Fire TV commands | `recoverDevice`, `waitForDeviceUptime`, `getLocale`, `getOsVersion`, `assertVideoPlaybackState`, `assertAudioPlaybackState` (both families, but outside the README's both-family verification); `configureWebContent` (Fire OS TV only) |

**Do not use** these in flows meant for both families:

| Behaviour | Commands |
|-----------|----------|
| Work on Fire OS TV, throw on Vega TV | `swipe`, `scroll`, `scrollUntilVisible`, `setLocation`, `travel`, `startRecording`, `pressKey` with a key outside the 17 portable keys |
| Work on Fire OS TV, silently do nothing on Vega TV | `clearState`, `setPermissions`, `launchApp` with `clearState:`, `permissions:` or `arguments:` |
| Unreliable or unsupported on both | `openBrowser`, `setAirplaneMode`, `toggleAirplaneMode`, `addMedia`, `setOrientation`, `clearKeychain`; `findAndExecuteRemoteMoves` (always reports success); `assertScreenshot` (needs a static screen); `inputText`, `inputRandom*`, `eraseText`, `pasteText`, `hideKeyboard` (text entry differs per family); `assertWithAI`, `assertNoDefectsWithAI`, `extractTextWithAI` (not available in this distribution) |
| Disruptive, device-build dependent | `rebootDevice`, `factoryResetDevice` — only for a test that is about rebooting or resetting; read the README's notes on them first |

### 4.4 When to Use Existing Plugins vs Author a New One

**Default: use existing plugin commands.** Only consider writing a new plugin if none of the existing ones can accomplish the task.

| Situation | Action |
|-----------|--------|
| Need to move focus to any element (list, rail, grid, nav bar) | Use `navigateTo` |
| Need to navigate and then select | Use `navigateTo` with `andSelect: true` |
| Target is not rendered yet, or disappears mid-traversal | Use `navigateTo` with `direction` |
| Need to check current activity | Use `assertActivity` |
| Need to run a shell command on device | Use `runShellCommand` |
| Need to check device logs | Use `assertLogs` / `clearLogs` |
| Need to press a key | Use `pressKey` |
| A YAML-level solution requires 5+ commands for a single logical action | Consider a new plugin |
| Need platform-specific logic that differs between FireOS and Vega | Consider a new plugin |
| Need access to Driver APIs not exposed through existing commands | Consider a new plugin |
| A subflow (`runFlow`) can accomplish it | Do NOT write a plugin — use a subflow |
| The logic is test-specific and not reusable | Do NOT write a plugin — keep it inline |

**If you determine a new plugin is needed:**
1. Inform the user: "This scenario requires a custom plugin command that doesn't exist yet."
2. Refer to [PLUGIN_AUTHORING_GUIDE.md](PLUGIN_AUTHORING_GUIDE.md) for implementation steps.
3. Do NOT attempt to write plugin Kotlin code unless the user explicitly asks for it.

### 4.5 Navigation Priority (for existing plugins)

Use this hierarchy. Start at #1, only fall to #2 or #3 if the previous cannot handle it:

1. **`navigateTo`** — All D-pad navigation. Takes a full Maestro selector, steers by geometry, and
   switches axis on its own, so it covers both 1-directional and 2-D cases
2. **Custom `pressKey` sequences** — ONLY with state validation after each move
3. **`navigateOnList`** — legacy, for existing tests only. Do not use `findAndExecuteRemoteMoves`: it always reports
   success, even when focus never arrived

### 4.6 Wait Strategy

| Situation | Use |
|-----------|-----|
| Screen transition | `waitForAnimationToEnd` |
| Waiting for specific element | `extendedWaitUntil: visible: {id: ...}` |
| Waiting for element to disappear | `extendedWaitUntil: notVisible: {id: ...}` |
| After app launch | `extendedWaitUntil` with `${TIMEOUT_MEDIUM}` |
| After reboot | `extendedWaitUntil` with `${TIMEOUT_REBOOT}` |

NEVER use `runShellCommand: "sleep N"`.

### 4.7 Standard Timeout Tiers

```yaml
env:
  TIMEOUT_SHORT: "5000"
  TIMEOUT_MEDIUM: "15000"
  TIMEOUT_LONG: "30000"
  TIMEOUT_REBOOT: "60000"
```

### 4.8 Test File Template

Every test you write MUST follow this structure:

```yaml
# ─── CONFIG ───
appId: ${APP_PACKAGE}
name: "Descriptive test name"
tags:
  - <test-type>        # bat, regression, smoke
  - <feature-area>     # playback, settings, navigation, launcher
  - <testrail-id>      # C1001 (if provided)
env:
  TIMEOUT_MEDIUM: "15000"
  # ... marketplace-specific values

onFlowStart:
  - pressKey: home
  - extendedWaitUntil:
      visible:
        id: "<launcher_home_id>"
      timeout: ${TIMEOUT_MEDIUM}

onFlowComplete:
  - pressKey: home

# ─── TEST BODY ───
---
# 1. Precondition verification
- assertVisible:
    id: "<starting_state_element>"
    label: "Precondition: device is on expected screen"

# 2. Test actions
- navigateTo:
    id: "<target>"
    andSelect: true

# 3. Assertions (REQUIRED)
- assertVisible:
    id: "<expected_result>"
    label: "Verify expected outcome"
```

### 4.9 Folder Structure & runFlow Paths

Place tests in this layout:

```
tests/
├── bat/                      # Build Acceptance Tests (fast, critical)
│   ├── launcher/
│   ├── playback/
│   ├── navigation/
│   └── settings/
├── regression/               # Full regression
│   ├── playback/
│   ├── oobe/
│   ├── apps/
│   └── settings/
├── utils/                    # Reusable subflows
│   ├── navigation/
│   │   ├── NavigateToSettings.yaml
│   │   └── NavigateToSearch.yaml
│   └── EnsureHomeScreen.yaml
└── config.yaml
```

**`runFlow` paths are relative to the calling flow file, NOT the working directory.** For example:

```yaml
# If your test is at tests/regression/settings/MyTest.yaml
# and your subflow is at tests/utils/navigation/NavigateToSettings.yaml
# the correct path is:
- runFlow: ../../utils/navigation/NavigateToSettings.yaml

# NOT this (this only works if you run maestro from the tests/ directory):
- runFlow: tests/utils/navigation/NavigateToSettings.yaml
```

When running tests, always run from the `tests/` directory:
```bash
cd tests/
~/.maestro/bin/maestro --device <device-id> test regression/settings/MyTest.yaml
```

---

## Phase 5: Test Execution & Validation

This phase is MANDATORY. A test is NOT complete until it passes on the device.

### 5.1 Run on Device

Use the CLI installed in Phase 3, `~/.maestro/bin/maestro` (or the build output, if you chose it there), and always pass `--device`.

```bash
# Single flow — target the device from Phase 2
~/.maestro/bin/maestro --device <device-id> test path/to/flow.yaml

# With env vars
~/.maestro/bin/maestro --device <device-id> test -e CONTENT_TITLE="Jack Ryan" -e TIMEOUT_MEDIUM="15000" flow.yaml

# All flows in a directory
~/.maestro/bin/maestro --device <device-id> test path/to/tests/

# Filter by tags
~/.maestro/bin/maestro --device <device-id> test --include-tags=bat tests/
```

### 5.2 Watch Results in Real Time

Maestro renders a live ANSI progress view showing each command's status (pass/fail/running) as it executes.

**NEVER tail logs, pipe output, or redirect stdout.** Just run the command directly and read the terminal output. Maestro's built-in view shows pass/fail per step in real time.

```bash
# CORRECT — run directly, read the output
~/.maestro/bin/maestro --device <device-id> test flow.yaml

# WRONG — do NOT do any of these
~/.maestro/bin/maestro --device <device-id> test flow.yaml > output.log          # breaks ANSI view
~/.maestro/bin/maestro --device <device-id> test flow.yaml 2>&1 | tail -20       # loses real-time status
~/.maestro/bin/maestro --device <device-id> test flow.yaml &                     # loses output context
```

For debug artifacts after a run:
```bash
~/.maestro/bin/maestro --device <device-id> test --debug-output=./test-results flow.yaml
ls ./test-results/
```

The debug output contains: screenshots at failure points, view hierarchy dumps, and flow execution logs.

### 5.3 Diagnose Failures

When a test fails, follow this decision tree:

| Failure Type | Symptom | Fix |
|--------------|---------|-----|
| Element not found | `"Could not find element"` or assertion timeout | Selector is wrong or screen isn't in expected state. Run `~/.maestro/bin/maestro --device <device-id> hierarchy` to dump the live view tree. Find the correct `id`/`text` and update the flow. |
| Wrong screen | Assertion fails but element exists elsewhere | Missing precondition or navigation didn't arrive. Add `assertVisible` after navigation to catch this earlier. |
| Timing | Passes sometimes, fails other times | Add `extendedWaitUntil` before the failing step. NEVER add `sleep`. |
| Command unsupported | `UnsupportedOperation`, `not applicable` or `is not mapped for Vega` | You used a command or key that does not work on this family. Check the tables in section 4.3. |
| Plugin not found | `Invalid Command: navigateTo` | Plugin JAR missing from `lib/`. Re-run Phase 3 setup. |
| App not installed | `Could not launch app` | Verify appId is correct: `adb -s <device-id> shell pm list packages \| grep <package>` on a Fire OS TV, `vda -s <device-id> shell "vpm list packages"` on a Vega TV |

### 5.4 Fix and Re-run (Iterate Until Green)

After each fix:

1. Re-run on device: `~/.maestro/bin/maestro --device <device-id> test path/to/flow.yaml`
2. If it fails again, go back to 5.3

**Loop until the test passes.** Do NOT declare done on a red run.

### 5.5 Final Validation Checklist

Before reporting the test as complete, verify:

- [ ] `maestro test` passes on the device (green run)
- [ ] All assertions have `label:` fields
- [ ] Tags are present (test type + feature area)
- [ ] Selectors follow the `id:` → `text:` (nav plugins only) preference order in the Hard Rules
- [ ] The flow uses only the commands in the first table of 4.3
- [ ] No hardcoded content/app names (use `env:` variables)
- [ ] `onFlowComplete` returns device to known state
- [ ] Test is idempotent (can run again immediately without manual intervention)

---

## Reference Documents

Read these for detailed information:

| Document | Purpose |
|----------|---------|
| [SETUP_GUIDE.md](SETUP_GUIDE.md) | Detailed environment setup steps |
| [MAESTRO_OSS_GUIDE.md](MAESTRO_OSS_GUIDE.md) | Complete YAML command API reference |
| [BEST_PRACTICES.md](BEST_PRACTICES.md) | Rules for writing reliable tests |
| [PLUGIN_AUTHORING_GUIDE.md](PLUGIN_AUTHORING_GUIDE.md) | Only if creating new plugins (not for test authoring) |

---

## Decision Trees

### "Which navigation command should I use?"

```
Use navigateTo. It handles 1-directional and 2-D cases alike.
  Is the target in the hierarchy right now?
    YES → navigateTo: { text | id }                    (geometry steers; no direction needed)
    NO  → navigateTo: { text | id, direction: "..." }  (also use this if the target DISAPPEARS
                                                        mid-traversal, e.g. behind a full-screen
                                                        rotator that unmounts the rows below)
  Only if navigateTo genuinely cannot express it → custom pressKey sequence with assertions
```

### "Should I use text or id selector?"

```
Is this verifying dynamic content the user searched for?
  YES → Use text: ${ENV_VAR} (parameterized)
  NO  → Does the element have a UNIQUE resource-id?
          YES → Use id: "full.resource.id"
          NO  → Is this a `navigateTo` call?
                  YES → Use text: — matched as written, never translated, so pass the
                        device-locale label (e.g. via an env var) on a non-English device.
                        Remember text is FULL-MATCH: use ".*Foo.*" for partial matches
                  NO  → Use text: with regex, document why id is unavailable
```

### "How do I wait for something?"

```
Is it a screen transition/animation?
  YES → waitForAnimationToEnd
  NO  → Am I waiting for a specific element?
          YES → extendedWaitUntil: visible: {id: ...}
          NO  → Am I waiting for something to disappear?
                  YES → extendedWaitUntil: notVisible: {id: ...}
                  NO  → You probably don't need to wait
```

### "Should this be a subflow?"

```
Is this sequence used in more than one test?
  YES → Extract to utils/ as a subflow
  NO  → Is this sequence more than 10 lines of setup/teardown?
          YES → Extract to utils/ for readability
          NO  → Keep inline
```
