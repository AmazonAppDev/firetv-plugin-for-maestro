# Amazon Fire TV plugin for Maestro — Command guide

The YAML command reference of this project: Maestro's commands as they behave on Fire TV devices (Vega TV and Fire OS
TV), and the bundled Fire TV commands. Which commands work on both families is set by the README's
[Supported commands](../README.md#supported-commands) and [Not portable](../README.md#not-portable--do-not-use-in-shared-flows) sections; the
notes on each command below follow them.

## Table of Contents

1. [Getting Started](#getting-started)
2. [Flow File Structure](#flow-file-structure)
3. [Universal Parameters](#universal-parameters)
4. [Commands Reference](#commands-reference)
5. [Plugin Commands (Fire TV)](#plugin-commands-fire-tv)
6. [Selectors](#selectors)
7. [Flow Control & Logic](#flow-control--logic)
8. [Troubleshooting](#troubleshooting)

---

## Getting Started

### What is Maestro?

Maestro is a UI testing framework that lets you write tests as simple YAML flows. You describe what to do ("tap on Login", "input text", "assert visible") and Maestro handles finding elements, waiting for the UI to settle, and retrying on transient failures.

### How It Works

```
YAML Flow → Parser → Orchestra → Driver → Device
```

1. You write a `.yaml` flow file describing the test steps
2. Maestro parses it into commands
3. Orchestra executes each command through the platform driver
4. The driver interacts with the actual device (Fire TV via ADB+gRPC, Vega via VDA+JsonRPC)

### Prerequisites

- **Fire TV:** Device connected via ADB, `adb devices` shows it
- **Vega:** [Vega Developer Tools](https://developer.amazon.com/docs/vega/2.0/install-vega-sdk.html) installed (they provide `vda`), device accessible via `vda devices`
- **Maestro CLI:** Built and installed via `./installLocally.sh`

### Running Your First Test

Always pass `--device <serial>`: it is mandatory on a Vega TV (see [README](../README.md#--device-is-mandatory-on-vega-tv)).

```bash
# Single flow
maestro --device <serial> test tests/smoke/my_test.yaml

# All flows in a directory
maestro --device <serial> test tests/smoke/

# With tags
maestro --device <serial> test --include-tags=android-smoke-test tests/
```

---

## Flow File Structure

Every flow file has two parts: an optional **config header** and the **command body**, separated by `---`.

```yaml
# ─── CONFIG HEADER (optional) ─────────────────────
appId: com.amazon.venezia
name: "Launcher smoke test"
tags:
  - android-smoke-test
  - bat
  - C1001
env:
  SEARCH_TERM: "Example App"
  TIMEOUT_MEDIUM: "15000"
onFlowStart:
  - launchApp
onFlowComplete:
  - stopApp

# ─── COMMAND BODY ─────────────────────────────────
---
- launchApp:
    appId: "com.amazon.venezia"

- tapOn: "Search"

- inputText: "${SEARCH_TERM}"

- assertVisible: "Example App"
```

### Config Fields

| Field | Type | Description |
|-------|------|-------------|
| `appId` | string | Default package name for `launchApp`/`stopApp` when not specified per-command. Required (or use `url` for web). |
| `url` | string | Web URL target (alternative to `appId` for web flows) |
| `name` | string | Human-readable flow name |
| `tags` | list | Labels for test filtering (`--include-tags`, `--exclude-tags`) |
| `env` | map | Key-value variables accessible as `${VAR_NAME}` in commands |
| `onFlowStart` | commands | Commands to run before the main body |
| `onFlowComplete` | commands | Commands to run after the main body (even on failure) |
| `properties` | map | Custom key-value metadata |
| `androidWebViewHierarchy` | string | `devtools` makes Maestro read Android WebView pages through Chrome DevTools into the hierarchy (upstream behaviour). Optional for [`configureWebContent`](#configurewebcontent): with a profile installed the pages come from the profile, header or not; after `configureWebContent: default` the header decides whether upstream's WebView merge runs. |

---

## Universal Parameters

ALL commands accept these optional parameters:

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `label` | string | null | Human-readable description shown in test output and error messages |
| `optional` | bool | false | If true, command failure won't fail the test |

Example:
```yaml
- assertVisible:
    id: "home_screen"
    label: "Verify home screen loaded after launch"
    optional: false
```

---

## Commands Reference

### Navigation

#### launchApp

Launch an app. By default stops the running instance first.

> **Fire TV:** do not pass `clearState`, `permissions` or `arguments` in a flow meant for both families — Vega TV
> silently discards all three ([README](../README.md#works-on-fire-os-tv-silently-does-nothing-on-vega-tv)); `clearKeychain` is
> iOS-only. On Vega TV `appId` is the **package id** (`vpm list packages`). On Fire OS TV `launchApp` cannot target a
> system launcher (a protected package: the implicit force-stop is refused); reach the home screen with
> `pressKey: "HOME"`, or pass `stopApp: false`.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `appId` | string | from config | Package name to launch |
| `clearState` | bool | false | Clear app data before launch |
| `clearKeychain` | bool | false | Clear keychain before launch |
| `stopApp` | bool | true | Stop existing instance before launch |
| `permissions` | map | null | Permission grants (e.g., `all: deny`) |
| `arguments` | map | null | Launch arguments |

```yaml
# Simple launch (uses appId from config header)
- launchApp

# Launch specific app
- launchApp: com.amazon.venezia

# Launch with clean state (Fire OS TV only; ignored on Vega TV)
- launchApp:
    appId: "com.amazon.venezia"
    clearState: true

# Bring backgrounded app to foreground (no restart)
- launchApp:
    stopApp: false

# With permissions (Fire OS TV only; ignored on Vega TV)
- launchApp:
    permissions:
      all: deny
```

#### stopApp

Stop app without clearing data.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `appId` | string | from config | Package name to stop |

```yaml
- stopApp
- stopApp: com.amazon.venezia
```

#### killApp

Force stop and optionally clear data.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `appId` | string | from config | Package name to kill |

```yaml
- killApp
- killApp: com.amazon.venezia
```

#### clearState

> **Not portable.** Clears the app's data on Fire OS TV, but **silently does nothing** on Vega TV, so a flow does not
> start clean there. Establish the state outside the flow and verify it with an assertion.

Clear app data/cache/preferences.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `appId` | string | from config | Package name to clear |

```yaml
- clearState
- clearState: com.amazon.venezia
```

#### back

> Works on both Vega TV and Fire OS TV. On Vega TV it presses the remote's BACK key, like `pressKey: back`.

Press the system back button.

```yaml
- back
```

#### openLink

Open a URL or deep link. Works on both families; on Vega TV the link is sent with `vmsgr`, and `browser`,
`autoVerify` and `appId` are ignored.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `link` | string | required | URL or deep link to open |
| `autoVerify` | bool | false | Auto-verify the link |
| `browser` | bool | false | Open in browser |

```yaml
- openLink: "amzn://apps/android?asin=B00ZPY32TE"

- openLink:
    link: "https://example.com"
    browser: true
```

### Interaction

#### tapOn

> Works on both families. On a TV it is not a touch event: the CLI moves focus to the target (on Vega TV through the
> Automation Toolkit, on Fire OS TV with D-pad presses) and presses CENTER, so the target **must be focusable** (a
> `point` picks the smallest focusable element under it). On Fire OS TV a target whose row scrolls under the focus
> needs a label that is unique on screen; without one the command fails rather than select a neighbour. To move focus
> with the D-pad and verify arrival, prefer [`navigateTo`](#navigateto) with `andSelect: true`.

Tap on an element by text, id, or coordinates. See [Selectors](#selectors) for all targeting options.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Match by visible text (regex) |
| `id` | string | — | Match by resource-id (regex) |
| `point` | string | — | Tap coordinates ("x%,y%") |
| `retryTapIfNoChange` | bool | false | Retry if UI unchanged after tap |
| `repeat` | int | 1 | Number of taps |
| `delay` | int | 0 | Delay between repeated taps (ms) |
| `waitUntilVisible` | bool | false | Wait for element before tapping |

```yaml
# By text (shorthand)
- tapOn: "Login"

# By id
- tapOn:
    id: "login_button"

# By coordinate (percentage)
- tapOn:
    point: "50%,50%"

# With retry if nothing changes
- tapOn:
    text: "Submit"
    retryTapIfNoChange: true

# Repeated taps
- tapOn:
    id: "plus_button"
    repeat: 5
    delay: 200
```

#### longPressOn

Long press for context menus. Accepts all the same selectors and parameters as `tapOn`. Works on both families; on
a TV it focuses the target and holds CENTER, so the target must be focusable.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Match by visible text (regex) |
| `id` | string | — | Match by resource-id (regex) |
| `point` | string | — | Tap coordinates ("x%,y%") |
| `retryTapIfNoChange` | bool | false | Retry if UI unchanged |

```yaml
- longPressOn: "Settings"
- longPressOn:
    id: "item_row"
```

#### doubleTapOn

> Works on both families, with the same constraint on a TV as `tapOn`: the target must be focusable.

Double-tap gesture. Same selectors as `tapOn`.

```yaml
- doubleTapOn: "Zoom Area"
```

#### inputText

> **Not portable** ([README](../README.md#unreliable-or-unsupported-on-both)): text entry reaches the device differently on each
> family (on Vega TV through `inputd-cli send_text`), and some TV UIs expose no editable node at all. Both families
> accept ASCII text only. See [BEST_PRACTICES.md → Text Input](BEST_PRACTICES.md#text-input).

Type text into the focused input field.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | required | Text to input |

```yaml
- inputText: "Hello World"
- inputText: "${USERNAME}"
```

#### inputRandom* (Random Input Commands)

Generate and input random data. Useful for testing form fields. **Not portable**: these type with `inputText`.

| Command | Description | Parameter |
|---------|-------------|-----------|
| `inputRandomText` | Random alphabetic text | `length` (int) |
| `inputRandomNumber` | Random numeric string | `length` (int) |
| `inputRandomEmail` | Random email address | — |
| `inputRandomPersonName` | Random person name | — |
| `inputRandomCityName` | Random city name | — |
| `inputRandomCountryName` | Random country name | — |
| `inputRandomColorName` | Random color name | — |

```yaml
- inputRandomText: 10
- inputRandomNumber: 5
- inputRandomEmail
- inputRandomPersonName
```

#### eraseText

> **Not portable** ([README](../README.md#unreliable-or-unsupported-on-both)): text entry differs per family.

Delete characters from focused input.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `charactersToErase` | int | required | Number of characters to delete |

```yaml
# Erase 5 characters
- eraseText: 5

# Erase all (large number)
- eraseText: 50
```

#### pressKey

Press hardware or remote keys. This is the primary interaction method for Fire TV D-pad navigation.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `key` | string | required | Key name (see table below) |

**Complete key list:**

| Category | Keys |
|----------|------|
| General | `enter`, `backspace`, `back`, `home`, `lock`, `escape`, `power`, `tab` |
| Volume | `volume up`, `volume down` |
| TV Remote D-pad | `Remote Dpad Up`, `Remote Dpad Down`, `Remote Dpad Left`, `Remote Dpad Right`, `Remote Dpad Center` |
| TV Remote Media | `Remote Media Play Pause`, `Remote Media Stop`, `Remote Media Next`, `Remote Media Previous`, `Remote Media Rewind`, `Remote Media Fast Forward` |
| TV Remote System | `Remote System Navigation Up`, `Remote System Navigation Down` |
| TV Remote Buttons | `Remote Button A`, `Remote Button B`, `Remote Menu` |
| TV Input | `TV Input`, `TV Input HDMI 1`, `TV Input HDMI 2`, `TV Input HDMI 3` |

**Portability.** Only 17 of these keys work on both families — `enter`, `backspace`, `back`, `home`, `power`, the five
D-pad keys, the six media keys and `Remote Menu` (the [17 portable keys](../README.md#navigation-and-input)). The others work on
Fire OS TV only: on Vega TV they throw `Key X is not mapped for Vega`.

```yaml
- pressKey: home
- pressKey: back
- pressKey: enter
- pressKey: "Remote Dpad Up"
- pressKey: "Remote Dpad Down"
- pressKey: "Remote Dpad Left"
- pressKey: "Remote Dpad Right"
- pressKey: "Remote Dpad Center"
- pressKey: "Remote Media Play Pause"
- pressKey: "Remote Menu"
```

#### swipe

> **Fire OS TV only.** Throws on Vega TV (*"swipe not applicable on D-pad TV"*). Move focus with
> [`navigateTo`](#navigateto) instead.

Swipe in a direction or between points.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `direction` | enum | — | `LEFT`, `RIGHT`, `UP`, `DOWN` |
| `start` | string | — | Start coordinates ("x%,y%") |
| `end` | string | — | End coordinates ("x%,y%") |
| `duration` | long | 400 | Swipe duration in ms |
| `from` | selector | — | Element to swipe on (with direction) |
| `waitToSettleTimeoutMs` | int | null | Custom settle timeout |

```yaml
# Direction-based
- swipe:
    direction: LEFT
    duration: 400

# Between coordinates (percentage)
- swipe:
    start: "90%, 50%"
    end: "10%, 50%"
    duration: 400

# Swipe on a specific element
- swipe:
    direction: LEFT
    from:
      id: "carousel"
```

#### scroll

> **Fire OS TV only.** Throws on Vega TV — use [`navigateTo`](#navigateto), or `repeat` + `pressKey`.

Simple vertical scroll down.

```yaml
- scroll
```

#### scrollUntilVisible

> **Fire OS TV only.** Throws on Vega TV (it scrolls with `swipe`) — use [`navigateTo`](#navigateto), with `direction`
> while the target is not rendered yet.

Scroll until a target element appears.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `element` | selector | required | Element to scroll to |
| `direction` | enum | DOWN | `UP`, `DOWN`, `LEFT`, `RIGHT` |
| `timeout` | string | "30000" | Timeout in ms |
| `speed` | string | "40" | Scroll duration per step (ms) |
| `visibilityPercentage` | int | 0 | Min % of element visible to count |
| `centerElement` | bool | false | Center element on screen after finding |
| `waitToSettleTimeoutMs` | int | null | Custom settle timeout |

```yaml
- scrollUntilVisible:
    element:
      text: "Terms and Conditions"
    direction: DOWN
    timeout: 30000
```

#### hideKeyboard

> **Not portable** ([README](../README.md#unreliable-or-unsupported-on-both)). It presses BACK: on Fire OS TV always, on Vega TV
> only while a keyboard is shown.

Dismiss the on-screen keyboard.

```yaml
- hideKeyboard
```

#### copyTextFrom

Copy text content from an element. The copied text is stored in the `maestro.copiedText` variable and in Maestro's in-memory clipboard (not the device clipboard), which `pasteText` reads. Works on both families.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Match element by visible text (regex) |
| `id` | string | — | Match element by resource-id (regex) |
| `focused` | bool | — | Match currently focused element |

All [Selectors](#selectors) are supported.

```yaml
# Copy from element by id
- copyTextFrom:
    id: "price_label"

# Copy from focused input
- copyTextFrom:
    focused: true

# Use the copied text in an assertion
- copyTextFrom:
    id: "version_text"
- assertTrue:
    condition: ${maestro.copiedText.includes("2.4")}
    label: "Verify app version contains 2.4"
```

#### setClipboard

Set clipboard content directly. This is Maestro's in-memory clipboard, not the device clipboard. Works on both families.

```yaml
- setClipboard: "test content"
```

#### pasteText

Paste clipboard content into focused input. **Not portable**: it types the in-memory clipboard with `inputText`.

```yaml
- pasteText
```

### Assertions

#### assertVisible

Assert an element is on screen. Retries automatically until timeout.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Match by visible text (regex) |
| `id` | string | — | Match by resource-id (regex) |
| `enabled` | bool | — | Assert element is enabled/disabled |
| `selected` | bool | — | Assert element is selected |
| `checked` | bool | — | Assert element is checked |
| `focused` | bool | — | Assert element is focused |
| `label` | string | null | Description for failure messages |
| `optional` | bool | false | Don't fail test if not visible |

All [Selectors](#selectors) are supported (relational, traits, etc.).

```yaml
# By text (shorthand)
- assertVisible: "Welcome"

# By id with state
- assertVisible:
    id: "login_button"
    enabled: true

# With label for better error messages
- assertVisible:
    text: "Dashboard"
    label: "Verify dashboard loaded"

# With relational selector
- assertVisible:
    id: "price_label"
    below: "Product Title"
```

#### assertNotVisible

Assert an element is NOT on screen.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Match by visible text (regex) |
| `id` | string | — | Match by resource-id (regex) |
| `label` | string | null | Description for failure messages |
| `optional` | bool | false | Don't fail test if element is visible |

All [Selectors](#selectors) are supported.

```yaml
- assertNotVisible: "Loading..."
- assertNotVisible:
    id: "error_dialog"
    label: "Verify error dialog is dismissed"
```

#### assertTrue

Assert a JavaScript expression evaluates to true.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `condition` | string | required | JS expression |
| `label` | string | null | Description for failure messages |

```yaml
- assertTrue: ${output.price > 0}

- assertTrue:
    condition: ${output.count > 0}
    label: "Verify content count is positive"
```

#### assertScreenshot

Compare current screen against a reference screenshot.

> Unreliable on TV screens: it needs a genuinely static screen, and animated home screens produce false mismatches.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `path` | string | required | Reference image path (relative to flow file) |
| `thresholdPercentage` | double | 0.0 | Allowed difference percentage |
| `cropOn` | selector | null | Crop to a specific element before comparing |

```yaml
- assertScreenshot:
    path: "reference_screenshots/home_screen.png"
    thresholdPercentage: 0.1

- assertScreenshot:
    path: "reference/player_controls.png"
    cropOn:
      id: "player_overlay"
```

### Waits

#### extendedWaitUntil

Wait until an element becomes visible or disappears. This is the primary wait mechanism for Fire TV tests.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `visible` | selector | — | Wait for this element to appear |
| `notVisible` | selector | — | Wait for this element to disappear |
| `timeout` | string | "5000" | Timeout in ms |

```yaml
# Wait until home screen is visible
- extendedWaitUntil:
    visible:
      id: "com.amazon.tv.launcher:id/nav_container"
    timeout: 15000

# Wait until loading spinner disappears
- extendedWaitUntil:
    notVisible:
      id: "loading_spinner"
    timeout: 10000

# With label
- extendedWaitUntil:
    visible:
      id: "player_controls"
    timeout: ${TIMEOUT_LONG}
    label: "Wait for player to load"
```

#### waitForAnimationToEnd

Wait for UI animations to complete before proceeding.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `timeout` | long | null | Max wait time in ms |

```yaml
- waitForAnimationToEnd

- waitForAnimationToEnd:
    timeout: 3000
```

### AI Commands

Maestro's AI commands (`assertWithAI`, `assertNoDefectsWithAI`, `extractTextWithAI`) send screenshots to a hosted
AI service. Third-party cloud AI is disabled in this distribution, so these commands are not available.

### Recording & Screenshots

#### takeScreenshot

Capture a screenshot.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `path` | string | required | Output filename (no extension needed) |
| `cropOn` | selector | null | Crop screenshot to specific element |

```yaml
- takeScreenshot: "home_screen"

- takeScreenshot:
    path: "focused_element"
    cropOn:
      id: "content_card"
```

#### startRecording / stopRecording

Record video of test execution.

> **Fire OS TV only.** `startRecording` throws on Vega TV: the Automation Toolkit API has no screen recording.

```yaml
- startRecording: "test_video"
# ... commands ...
- stopRecording
```

### Environment & Device

#### setLocation

> **Fire OS TV only.** Throws on Vega TV (no GPS).

Mock GPS coordinates.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `latitude` | string | required | Latitude |
| `longitude` | string | required | Longitude |

```yaml
- setLocation:
    latitude: "47.6062"
    longitude: "-122.3321"
```

#### travel

> **Fire OS TV only.** Throws on Vega TV (no GPS).

Simulate movement along a path of GPS coordinates.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `points` | list | required | List of "lat,lng" strings |
| `speed` | double | null | Movement speed multiplier |

```yaml
- travel:
    points:
      - "47.6062,-122.3321"
      - "47.6080,-122.3350"
      - "47.6100,-122.3380"
    speed: 2.0
```

#### setOrientation

> Accepted on both families but has no effect: TVs are fixed-orientation.

Set device screen orientation.

```yaml
- setOrientation: LANDSCAPE
- setOrientation: PORTRAIT
```

#### addMedia

> Fails on both Fire TV families: there is no media gallery.

Add images/videos to device gallery.

```yaml
- addMedia:
    - path/to/image.png
```

#### setAirplaneMode / toggleAirplaneMode

> **Do not use on Fire TV.** Throws on Vega TV and **silently does nothing** on Fire OS TV; never assert offline
> behaviour through these.

```yaml
- setAirplaneMode:
    value: "Enable"

- toggleAirplaneMode
```

### Control Flow

#### repeat

Repeat commands N times or while a condition is met.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `times` | string | — | Number of repetitions |
| `while` | condition | — | Repeat while condition is true |
| `commands` | list | required | Commands to repeat |

```yaml
# Fixed count
- repeat:
    times: 3
    commands:
      - pressKey: "Remote Dpad Down"

# While condition (repeat until element disappears)
- repeat:
    while:
      visible: "Loading..."
    commands:
      - waitForAnimationToEnd:
          timeout: 1000
```

#### retry

Retry commands on failure.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `maxRetries` | string | "3" | Maximum retry attempts |
| `commands` | list | — | Inline commands to retry |
| `file` | string | — | Subflow file to retry |
| `env` | map | {} | Environment variables for subflow |

```yaml
# Inline commands
- retry:
    maxRetries: 3
    commands:
      - tapOn: "Retry Connection"
      - assertVisible: "Connected"

# Retry a subflow file
- retry:
    maxRetries: 2
    file: "subflows/login_attempt.yaml"
    env:
      USERNAME: "${TEST_USER}"
```

#### runFlow

Execute a subflow file or inline commands conditionally.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `file` | string | — | Subflow file path |
| `when` | condition | — | Only run if condition is met |
| `commands` | list | — | Inline commands (alternative to file) |
| `env` | map | {} | Environment variables passed to subflow |

```yaml
# Simple subflow
- runFlow: "subflows/login.yaml"

# With environment variables
- runFlow:
    file: "subflows/search.yaml"
    env:
      QUERY: "Example App"

# Conditional execution (visible)
- runFlow:
    when:
      visible: "Welcome Screen"
    commands:
      - tapOn: "Skip"

# Conditional execution (platform)
- runFlow:
    when:
      platform: Android    # a Fire OS TV reports Android; use Vega for a Vega TV
    commands:
      - pressKey: back

# Conditional execution (not visible)
- runFlow:
    when:
      notVisible:
        id: "home_screen"
    commands:
      - pressKey: home
      - extendedWaitUntil:
          visible:
            id: "home_screen"
          timeout: 10000
```

**Condition types for `when`:**

| Condition | Description |
|-----------|-------------|
| `visible` | Element selector — true if element is on screen |
| `notVisible` | Element selector — true if element is NOT on screen |
| `platform` | `Android`, `iOS`, `Web`, `Vega` — true if running on that platform (a Fire OS TV reports `Android`) |
| `true` | JavaScript expression — true if evaluates to truthy |

#### evalScript

Inline JavaScript evaluation.

```yaml
- evalScript: console.log('Current step reached')
- evalScript: |
    output.result = "computed_value"
```

---

## Plugin Commands (Fire TV)

Plugin commands are custom YAML commands provided by a Fire TV plugin package. They are discovered at runtime via ServiceLoader when the plugin JAR is in the `lib/` folder.

### navigateTo

Move focus to an element with the D-pad and verify it arrived. **This is the primary navigation
method for Fire TV and Vega**, and it supersedes `navigateOnList` and `findAndExecuteRemoteMoves`.

Only `direction`, `maxTries` and `andSelect` are navigateTo's own keys — **every other key is an
element selector**, so any clause `tapOn`/`assertVisible` accept (`text`, `id`, `below`, `above`,
`leftOf`, `rightOf`, `childOf`, `containsChild`, `containsDescendants`, `siblingOf`, `index`, size, `enabled`,
`checked`) works here too. At least one of `text`/`id` is required.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `text` | string | — | Text or accessibility label. Full-match regex, matched as written (not translated; see below) |
| `id` | string | — | Resource ID. Full-match regex; never localized |
| `focused` / `selected` | bool | — | Required arrival state. Omit to accept either (recommended) |
| `direction` | string | — | Which way to press. Required when the target is absent from the hierarchy |
| `maxTries` | int | 30 | Press budget, per axis |
| `andSelect` | bool | false | Press Center once arrived |

```yaml
# Target visible on screen — no direction needed
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true

# Target not rendered yet, or it disappears mid-traversal
- navigateTo:
    text: "Your apps and channels"
    direction: "Remote Dpad Down"

# Land on a specific row of a menu that marks its cursor with `selected`
- navigateTo:
    text: "Picture Settings"
    selected: true
```

**Leave the arrival state out** unless you need the strict form: with no `focused`/`selected`,
arrival accepts either and resolves it across the element itself, its parent, or its child — which is
what makes one flow work on both Fire TV and Vega (Vega has no `selected` state). Supplying a state
checks only the matched element.

`navigateTo` verifies arrival itself and throws if the target is never reached, so there is no need to
assert that focus landed — assert the *outcome* of the action instead.

Selector text is matched as written: automatic translation of `text:` into the device locale needs an on-device
localization extractor that is not part of this distribution. On a non-English device, select by `id` or pass the
localized text.

### navigateOnList

> **Legacy — superseded by [`navigateTo`](#navigateto).** Kept so existing tests keep running. New
> tests should use `navigateTo`; see the migration table in
> [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md).

Navigate in one direction (D-pad) until an element is found.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `id` | string | — | Resource ID of target element (regex) |
| `text` | string | — | Text of target element (regex) |
| `code` | string | required | Direction key to press repeatedly |
| `maxTries` | int | 10 | Maximum navigation attempts |
| `andSelect` | bool | false | Press Center after finding element |
| `targetState` | string | "selected" | Element state to match: `selected`, `focused`. Pass `focused`: Vega TV has no `selected` state, so the default never matches there |

```yaml
- navigateOnList:
    id: "nav_bar_settings"
    code: "Remote Dpad Down"
    maxTries: 15
    andSelect: true
    targetState: "focused"
```

### findAndExecuteRemoteMoves

> **Legacy — superseded by [`navigateTo`](#navigateto).** `navigateTo` covers the bi-directional case
> natively: it steers by geometry and switches axis on its own, so no `source`/`destination` pair is
> needed. `findAndExecuteRemoteMoves` always reports success, even if focus never arrived; if you use it,
> assert the destination yourself.

Bi-directional navigation using the UI hierarchy to compute the shortest path between two elements.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `destination` | string | required | Resource ID of target element |
| `source` | string | null | Resource ID of starting element (optional) |

```yaml
# Navigate from current position to target
- findAndExecuteRemoteMoves:
    destination: "com.example:id/target_element"

# Navigate from a known source to destination
- findAndExecuteRemoteMoves:
    source: "com.example:id/current_element"
    destination: "com.example:id/target_element"
```

### assertActivity

Assert that the current foreground activity (Fire OS TV) or a visible component (Vega TV) matches an expected value.
The identifier differs per family, so parameterise it rather than hard-coding it ([README](../README.md#assertions)).

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `expected` | string | required | Fire OS TV: the fully-qualified activity class (`com.amazon.tv.launcher.ui.DebugActivity`, not the `package/.Class` form that `dumpsys` prints). Vega TV: the component id, as listed by `vlcm list` |
| `timeout` | long | 5000 | Timeout in ms |
| `regex` | bool | false | Treat `expected` as a regular expression |
| `output` | string | null | Variable name to store the result (`true` or `false`) |

```yaml
# Shorthand
- assertActivity: "com.amazon.tv.launcher.ui.DebugActivity"

# With timeout
- assertActivity:
    expected: "com.amazon.tv.launcher.ui.DebugActivity"
    timeout: 10000
```

### assertLogs

Assert that device logs match a pattern. Searches logs captured since the last `clearLogs` cursor (or the full buffer if no cursor was set).
On Vega user builds, where the shell has no `journalctl`, it searches the recording `clearLogs` starts instead: call
`clearLogs` before the steps you assert on (see [assertLogs on Vega](PLUGINS_REFERENCE.md#on-vega)).

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `pattern` | string | required | Text to search for (or a regular expression with `useRegex: true`) |
| `timeout` | long | 10000 | Time budget in ms to keep polling for matches |
| `useRegex` | bool | false | Treat `pattern` as a regular expression |
| `expectedMatches` | int | 1 | Minimum number of matching log lines required |
| `searchAll` | bool | false | Search the full log buffer, ignoring the `clearLogs` cursor |
| `streamOptions` | string | "" | Extra logcat options (Android only; ignored on Vega) |

```yaml
- assertLogs:
    pattern: "Video playback started"
    timeout: 10000

# Regex with multiple expected matches
- assertLogs:
    pattern: "Playback state: (READY|BUFFERING)"
    useRegex: true
    expectedMatches: 2
```

### clearLogs

Mark the point from which `assertLogs` searches; device logs are not deleted. On a Vega device without `journalctl`
(user builds) it also starts recording the device log with `loggingctl log -f -S now`, in place of the previous
recording, for at most an hour; the session deletes the recording when it ends, and a reboot ends it (run `clearLogs`
again).

```yaml
- clearLogs
```

### runShellCommand

Execute a shell command on the device (`adb shell` on Fire OS, `vda shell` on Vega). It runs as the unprivileged shell
user: commands that need root fail on retail devices.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `command` | string | required | Shell command to execute |
| `outputKey` | string | null | Variable name to store output |

```yaml
# Simple command
- runShellCommand:
    command: "getprop ro.product.model"

# Capture output into a variable
- runShellCommand:
    command: "getprop ro.build.version.sdk"
    outputKey: "SDK_VERSION"

- assertTrue:
    condition: ${SDK_VERSION.trim() >= "28"}
    label: "Verify API level is 28+"
```

### rebootDevice

Reboot the connected device and wait for it to come back online with the driver reconnected. Fire OS runs `reboot` in
the shell; Vega uses `vda reboot`. Neither needs root.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `timeout` | long | 180000 | Total time budget in ms for reboot + reconnect |

```yaml
- rebootDevice

# With a custom time budget
- rebootDevice:
    timeout: 240000
```

### factoryResetDevice

Factory reset the device and verify it lands on the out-of-box setup screen.

> **Not supported on production (retail, non-rooted) devices.** Factory reset requires privileged device access. On retail Fire TV devices the command fails within a few seconds, after the `adb root` attempt (adb cannot run as root); use it only on development-configured devices. On a Vega device it refuses unless the device reports Developer Mode off: a factory reset disables Developer Mode and deregisters the device, so the CLI could not reconnect. Where it does reset a Vega device, it uses `vfr reset --type shallow`, as the Vega docs do.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `timeout` | long | 600000 | Total time budget in ms for reset + recovery + verification |

```yaml
- factoryResetDevice
```

### assertAppInstalled

Assert that a package is installed on the device.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `appId` | string | required | Package ID to check |
| `timeout` | long | 5000 | Timeout in ms |
| `output` | string | null | Variable name to store the result |

```yaml
- assertAppInstalled:
    appId: "com.example.app"
```

### recoverDevice

Recover the driver session after a reboot that the flow did not trigger itself (an update, a reboot from the UI): waits
for the device to come back and reconnects. Use `rebootDevice` when the flow reboots the device.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `expectsDeviceMissing` | bool | required | `true`: the triggering action rebooted the device, so wait for it to drop off first; `false`: the device stayed reachable, reconnect directly |
| `timeout` | long | 180000 | Time budget in ms for the recovery |

```yaml
- recoverDevice:
    expectsDeviceMissing: true
```

See [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md#recoverdevice) for the full behaviour.

### pullFile

Pull a file from the device to the local filesystem. The device path must be readable without root (e.g. `/sdcard/...` on Fire OS, `/tmp/...` on Vega).

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `source` | string | required | Path on the device |
| `destination` | string | required | Local path to write to |

```yaml
- pullFile:
    source: "/sdcard/screenshot.png"
    destination: "./artifacts/screenshot.png"
```

### pushFile

Push one or more local files to the device. The device path must be writable without root (e.g. `/sdcard/...` on Fire OS, `/tmp/...` on Vega).

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `source` | string or list | required | Local file path, or a list of paths |
| `destination` | string | required | Path on the device |

```yaml
- pushFile:
    source: "./test_data/config.json"
    destination: "/sdcard/config.json"

# Multiple files to one destination directory
- pushFile:
    source:
      - "./test_data/a.json"
      - "./test_data/b.json"
    destination: "/sdcard/testdata"
```

### configureWebContent

Installs a web content profile on the Fire TV driver, so the pages of the browser running on the device (an Android
WebView, Silk or another embedded browser) are read through Chrome DevTools and placed in the view hierarchy; `default` removes it.

```yaml
- configureWebContent: profiles/webview.yaml        # path relative to the working directory, like pushFile's source
- configureWebContent: default                      # removes the installed profile
```

The profile is a YAML file kept with the tests. Its keys (`script`, `sockets.extra`, `pages.include`,
`pages.acceptBlankDescription`, `placement.anchor`, `placement.fallback`, `merge.*`, per-version `fireOs` entries, each
with optional per-device `device` entries) are documented once, in [PLUGINS_REFERENCE.md](PLUGINS_REFERENCE.md#configurewebcontent).

How long a profile stays installed: until `configureWebContent: default` or the end of the flow file. `runFlow`
subflows and `onFlowComplete` share it; every flow file starts without one, on the primary device and on any device
reached with `switchTo`. (Maestro's MCP server is disabled in this distribution.)

The `androidWebViewHierarchy: devtools` header is not required (see [Config Fields](#config-fields)).

---

## Selectors

Selectors determine which element a command targets. They can be combined for precision.

### Complete Selector Reference

| Selector | Type | Description |
|----------|------|-------------|
| `text` | string | Match by visible text (regex supported) |
| `id` | string | Match by resource-id (regex supported) |
| `className` | string | Match by element role/class (regex supported) — see [Class Name Selector](#class-name-selector) |
| `index` | string | Pick Nth match (0-based) |
| `point` | string | Tap coordinates ("x%,y%") |
| `width` | int | Filter by element width |
| `height` | int | Filter by element height |
| `tolerance` | int | Coordinate tolerance |
| `css` | string | CSS selector (web only) |

### Relational Selectors

Position elements relative to other elements on screen.

| Selector | Description |
|----------|-------------|
| `below` | Element below an anchor |
| `above` | Element above an anchor |
| `leftOf` | Element to the left of an anchor |
| `rightOf` | Element to the right of an anchor |
| `childOf` | Element that is child of a parent |
| `containsChild` | Parent with a specific direct child |
| `containsDescendants` | Parent containing specific nested elements (list) |
| `siblingOf` | Element `relativeIndex` positions from an anchor among its parent's children |

```yaml
# Tap the input field below "Email" label
- tapOn:
    below: "Email"

# Tap element above "Checkout"
- tapOn:
    above: "Checkout"

# Tap element to the right of a label
- tapOn:
    rightOf:
      id: "label_field"

# Tap element that is a child of a container
- tapOn:
    text: "Delete"
    childOf:
      id: "basket_container"

# Assert a parent contains specific descendants
- assertVisible:
    id: "list_item"
    containsDescendants:
      - text: "Wireless Headphones"
      - text: "$99.99"

# Tap the element right after "Home" in the same parent
- tapOn:
    siblingOf:
      text: "Home"
      relativeIndex: 1

# Assert "Movies" is the element right after "Home"
- assertVisible:
    text: "Movies"
    siblingOf:
      text: "Home"
      relativeIndex: 1
```

`siblingOf` takes an anchor selector plus a required `relativeIndex` (positive = after the anchor,
negative = before it). Siblings are counted in the parent's child order, not by on-screen position.
If several elements match the anchor, the first one is used; add `index` inside `siblingOf` to pick another.

### State Selectors

Filter by element state.

| Selector | Type | Description |
|----------|------|-------------|
| `enabled` | bool | Button active/grayed out |
| `checked` | bool | Checkbox/switch state |
| `focused` | bool | Input has keyboard focus |
| `selected` | bool | Tab/segment selected |

```yaml
- tapOn:
    id: "submit_btn"
    enabled: true

- assertVisible:
    id: "remember_me"
    checked: true

- assertVisible:
    id: "search_input"
    focused: true
```

### Interaction Modifiers

| Selector | Type | Description |
|----------|------|-------------|
| `retryTapIfNoChange` | bool | Retry tap if UI unchanged |
| `waitUntilVisible` | bool | Wait for element before acting |
| `repeat` | int | Number of taps |
| `delay` | int | Delay between repeated taps (ms) |
| `waitToSettleTimeoutMs` | int | Custom UI settle timeout (ms) |

### Element Traits

Match by visual characteristics when text/id unavailable.

| Trait | Description |
|-------|-------------|
| `text` | Any element with text |
| `long-text` | Elements with 200+ characters |
| `square` | Square elements (icons, profile pictures) |

```yaml
- tapOn:
    traits: square
    rightOf: "Home"
```

### Class Name Selector

Filter elements by their widget class (Android) or accessibility role (Vega). Useful when multiple elements share the same text and you need to target a specific kind of control.

On **Vega**, elements carry a role (`button`, `menuitem`, `edit`, `text`, `image`, `keyboardkey`, `header`). On **Android/FireOS**, the class is the fully qualified widget name (e.g. `android.widget.Button`).

`className` matches against both the full class name and the short suffix after the last dot, case-insensitively. So `className: button` matches Vega's `button` role AND Android's `android.widget.Button` (via suffix `Button`).

```yaml
# Vega: "Search" exists as both a button (the icon) and an edit field.
# className picks only the button:
- tapOn:
    text: "Search"
    className: button

# Vega: narrow to keyboardkey role — the tappable key, not the text label inside it
- assertVisible:
    text: "a"
    className: keyboardkey

# Android: match by short class suffix (case-insensitive)
- assertVisible:
    id: "search_field"
    className: EditText

# Regex — match any Vega menu-like role
- assertVisible:
    text: "Settings"
    className: "menu.*"
```

**Platform support:**

| Platform | Source of `className` value |
|----------|----------------------------|
| Vega | `role` attribute from VDA XML (e.g. `button`, `menuitem`, `text`) |
| Android / FireOS | Android widget class name (e.g. `android.widget.TextView`) |
| iOS | Not supported — the iOS driver does not write class/role to attributes |
| Web | Not supported — the web driver does not write class/role to attributes |

### Combining Selectors

Selectors can be combined for precise targeting:

```yaml
- tapOn:
    text: "Add to Cart"
    below: "Wireless Headphones"
    enabled: true
    index: 0
```

---

## Flow Control & Logic

### Environment Variables

Define in config header, use with `${VAR_NAME}`:

```yaml
env:
  USERNAME: "testuser"
  PASSWORD: "${MAESTRO_PASSWORD}"  # from system env
  TIMEOUT_MEDIUM: "15000"
---
- inputText: "${USERNAME}"
```

Pass from CLI:
```bash
maestro test -e USERNAME=testuser -e PASSWORD=secret flow.yaml
```

### Conditional Execution

Run commands only when conditions are met:

```yaml
- runFlow:
    when:
      visible: "Welcome Screen"
    commands:
      - tapOn: "Skip"

- runFlow:
    when:
      platform: Android
    commands:
      - pressKey: back

- runFlow:
    when:
      true: "${output.count > 5}"
    commands:
      - takeScreenshot: "many_items"
```

### Nested Flows

Break tests into reusable modules:

```yaml
# main_test.yaml
- runFlow: "subflows/login.yaml"
- runFlow: "subflows/navigate_to_settings.yaml"
- assertVisible: "Settings"
```

### Hooks (Setup/Teardown)

```yaml
onFlowStart:
  - pressKey: "HOME"    # clearState here would silently do nothing on a Vega TV
  - launchApp

onFlowComplete:
  - stopApp
```

---

## Troubleshooting

### Validate YAML Without Running

Check syntax and structure without needing a connected device:

```bash
maestro check-syntax flow.yaml
```

This catches missing required fields, invalid command names, and malformed selectors before you attempt execution.

### Debugging Commands

```yaml
# Take debug screenshot
- takeScreenshot: "debug_state"

# Log a value
- evalScript: console.log('Variable value: ' + output.myVar)
```

### Inspecting the View Hierarchy

```bash
# Print full hierarchy (requires connected device)
maestro --device <serial> hierarchy
```

`maestro studio` is not included in this distribution (Maestro removed its legacy browser-based Studio in 2.6.0).
Use `maestro hierarchy` to inspect Fire TV screens.

---

## Quick Reference

### Minimal Flow Template

```yaml
appId: com.amazon.venezia
tags:
  - android-smoke-test
---
- launchApp
- assertVisible:
    id: "home_container"
    label: "Verify home screen loaded"
- takeScreenshot: "home_screen"
- stopApp
```

### Fire TV Navigation Template

```yaml
appId: com.amazon.venezia
tags:
  - android-smoke-test
env:
  TIMEOUT_MEDIUM: "15000"
onFlowComplete:
  - pressKey: home
---
- launchApp

- extendedWaitUntil:
    visible:
      id: "home_container"
    timeout: ${TIMEOUT_MEDIUM}

# Navigate with D-pad plugin
- navigateTo:
    id: "nav_bar_settings"
    andSelect: true

# Verify result
- assertVisible:
    id: "settings_container"
    label: "Verify Settings page loaded"
- takeScreenshot: "settings_page"
```
