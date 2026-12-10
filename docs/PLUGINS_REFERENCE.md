# Amazon Fire TV plugin for Maestro — Fire TV command reference

Plugin commands for Maestro UI testing on Fire TV (FireOS) and Vega devices. These commands extend the Maestro CLI with Fire TV-specific capabilities discovered at runtime via ServiceLoader. They are built by the `maestro-firetv-plugins` module of this repository and bundled with the CLI.

---

## Plugin List

| Command | Purpose | Platforms |
|---------|---------|-----------|
| [navigateTo](#navigateto) | D-pad navigation to any element, using a full Maestro selector | Fire TV, Vega |
| [navigateOnList](#navigateonlist) | D-pad navigation to find an element in a list *(superseded by `navigateTo`)* | Fire TV, Vega |
| [findAndExecuteRemoteMoves](#findandexecuteremotemoves) | Bi-directional navigation between two elements *(superseded by `navigateTo`)* | Fire TV, Vega |
| [pressKey](#presskey) | Press remote/hardware keys (with long-press support) | Fire TV, Vega |
| [assertActivity](#assertactivity) | Assert current foreground activity | Fire TV, Vega |
| [assertLogs](#assertlogs) | Assert device logs contain a pattern | Fire TV, Vega |
| [assertAppInstalled](#assertappinstalled) | Assert an app/package is installed | Fire TV, Vega |
| [clearLogs](#clearlogs) | Set timestamp cursor for log assertions | Fire TV, Vega |
| [runShellCommand](#runshellcommand) | Execute a shell command on device | Fire TV, Vega |
| [rebootDevice](#rebootdevice) | Reboot and wait for device to come back | Fire TV, Vega |
| [recoverDevice](#recoverdevice) | Recover the driver session after a reboot triggered elsewhere (UI/OTA) | Fire TV, Vega |
| [factoryResetDevice](#factoryresetdevice) | Factory reset and wait for recovery | Fire TV, Vega |
| [pullFile](#pullfile) | Pull file from device to local machine | Fire TV, Vega |
| [pushFile](#pushfile) | Push file(s) from local machine to device | Fire TV, Vega |
| [waitForDeviceUptime](#waitfordeviceuptime) | Wait until the device has been up for a minimum time | Fire TV, Vega |
| [getLocale](#getlocale) | Read the device system locale into a variable | Fire TV, Vega |
| [getOsVersion](#getosversion) | Read the device OS version into a variable | Fire TV, Vega |
| [assertVideoPlaybackState](#assertvideoplaybackstate) | Assert an app's video is playing, paused or stopped, and holds for a duration | Fire TV, Vega |
| [assertAudioPlaybackState](#assertaudioplaybackstate) | Assert an app's audio is playing, paused or stopped, and holds for a duration | Fire TV, Vega |
| [configureWebContent](#configurewebcontent) | Install a web content profile: the pages of the browser running on the device are read through DevTools into the view hierarchy | Fire TV |

---

## navigateTo

Move focus to an element with the D-pad, then verify it arrived. **This is the primary navigation
method for Fire TV/Vega** — it supersedes both `navigateOnList` and `findAndExecuteRemoteMoves`.

### When to use

- Any time an element must be focused before you act on it
- Finding an element in a list, rail, grid, or nav bar
- Navigation that needs to change direction (it switches axis by itself)
- Prefer this over blind `repeat: times: N` + `pressKey`

### Parameters

`navigateTo` has only **three own keys** — `direction`, `maxTries`, `andSelect`. **Everything else in
the command body is a Maestro element selector**, parsed by Maestro's own selector parser, so any
clause a built-in command like `tapOn` or `assertVisible` accepts works here identically.

#### navigateTo's own keys

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `direction` | string | no | — | Which way to press. **Required when the target is absent from the hierarchy** — either at the start, or at any point mid-traversal (see [Gotchas](#gotchas)). For a target that stays on screen it only chooses which axis to resolve first |
| `maxTries` | int | no | 30 | Press budget, **per axis** — a flow that switches axis gets the full budget again |
| `andSelect` | bool | no | false | Press `Remote Dpad Center` once arrived |

#### Selector clauses

At least one of `text` or `id` is **required** — the others refine a target but cannot identify one
on their own, and a selector made only of them is rejected at parse time.

| Clause | Type | Kind | Description |
|--------|------|------|-------------|
| `text` | string | identify | Visible text, or the accessibility label (`content-desc` → `accessibilityText`). **Full-match regex** |
| `id` | string | identify | `resource-id`. **Full-match regex**; matches with or without the package prefix; **never** localized |
| `focused` | bool | arrival state | Require the target itself to be focused |
| `selected` | bool | arrival state | Require the target itself to be selected (**not available on Vega**) |
| `below` / `above` / `leftOf` / `rightOf` | selector | refine — positional | Target must sit on that side of the given anchor. Compared by **bounds**, so `leftOf`/`rightOf` are x-only and `above`/`below` are y-only |
| `childOf` | selector | refine — structural | Target must be inside the given parent |
| `containsChild` | selector | refine — structural | Target must have a **direct child** matching |
| `containsDescendants` | selector | refine — structural | Target must contain **all** the given descendants, at any depth |
| `index` | int | refine | 0-based pick when several elements still match |
| `width` / `height` / `tolerance` | int | refine | Match by size — useful to separate an element from a same-labelled child |
| `enabled` / `checked` | bool | refine | Match these states |

Nested clauses take a **full selector**, so they can be combined and nested arbitrarily
(`below: { text: "OPTIONS", index: 0 }`).
`id` never is.

Two points that catch people out:

- **`focused`/`selected` are arrival state, not identification.** `navigateTo` strips them from the
  *top level* before locating the target — otherwise nothing would match until you were already
  there. Inside a **nested** clause they are *not* stripped and act as ordinary matching
  constraints, so `below: { text: "OPTIONS", focused: true }` requires that anchor to be focused.
- **Refining clauses are re-evaluated every step**, so an anchor must stay on screen for the whole
  traversal. Prefer a static element, and prefer `id` for it.

### Valid direction codes

`Remote Dpad Up`, `Remote Dpad Down`, `Remote Dpad Left`, `Remote Dpad Right`

### Behavior

1. Reads the view hierarchy **once per step** and locates the target with Maestro's own matching pipeline
2. Checks arrival: the target itself carries the state — and, when no explicit `focused`/`selected` is given, also an ancestor (excluding ones already shared with focus) or a descendant
3. If not arrived, presses toward the target by geometry — vertically until it shares the target's row, then horizontally
4. If the target isn't in the hierarchy, presses the author's `direction` until it appears, then steers by geometry
5. If one axis is exhausted without arriving, switches to the other axis once and continues with a fresh budget
6. Fails immediately if the selector matches 2+ distinct elements — an ambiguous target is an error, not a guess
7. If `andSelect: true`, presses Center on arrival
8. Throws with the possible causes listed if the target is never reached

### Examples

```yaml
# Target already on screen — no direction needed
- navigateTo:
    text: "Example App"

# Target off screen (below the fold, or a menu that must open first)
- navigateTo:
    text: "Display & Sounds"
    direction: "Remote Dpad Down"
    maxTries: 40

# Navigate and open
- navigateTo:
    text: "Accessibility"
    andSelect: true

# By id — required for elements whose label lives on a non-focusable child
- navigateTo:
    id: "nav_bar_settings"

# Anchored to a stable neighbour
- navigateTo:
    text: "Settings"
    below:
      id: "utility-ambient_destination"

# A menu where the list holds focus and `selected` marks the current row
- navigateTo:
    text: "Picture Settings"
    selected: true

# Target is on screen now, but disappears while navigating: passing through the full-screen
# featured rotator unmounts the rows below it. `direction` keeps navigation going while the
# target is absent from the hierarchy.
- navigateTo:
    text: "Your apps and channels"
    direction: "Remote Dpad Down"
```

### Arrival state

Omit `focused`/`selected` and arrival accepts **either**, which is what lets one flow run on both
Fire TV and Vega. Supply one and it is honoured **literally**: only the matched element itself
counts, with no ancestor or descendant inference. Use that when a screen marks its current row with
`selected` (context menus, option lists) and you want to land on that exact row.

Never require `selected` on Vega — Vega's hierarchy has no `selected` state, so it can never match.

### Gotchas

- **`text` is a full-match regex.** `"Settings"` will not match "Settings & Privacy" — use `".*Settings.*"`.
- **Target the element that receives focus.** A label sitting *beside* the focusable element never
  arrives — e.g. a rail's title is a sibling of its tiles, so target the rail. Nav-bar items repeat
  their label on a child whose bounds are collapsed, so target those by `id`.
- **`id` matches `resource-id` only.** A label in `content-desc` is reached with `text`.
- **`maxTries` is per axis** — a flow that changes axis gets the full budget again on the new one.
- **Relational anchors are re-evaluated every step**, so the reference element must stay on screen
  for the whole traversal. Prefer a static element, and prefer `id` for it.
- **Set `direction` when the target can leave the hierarchy mid-traversal.** The target is re-located
  on every step, and some screens unmount content as focus moves. On launcher Home, landing on the
  full-screen featured rotator collapses the rows beneath it, so a target like "Your apps and
  channels" is in the dump at step 0 and **gone** by the time focus reaches the rotator. With nothing
  to steer by, navigation stops with *"cannot determine a direction to press toward"*. Supplying
  `direction` gives it a fallback: it keeps pressing that way until the target reappears, then
  resumes steering by geometry.

### Locale and `text:`

Automatic translation of `text:` into the device locale needs an on-device localization extractor that is not part
of this distribution, so text is matched as written. On a non-English device, select by `id:` or pass the localized text. `id:` is never translated.

### Migrating from `navigateOnList` / `findAndExecuteRemoteMoves`

| Old | New |
|-----|-----|
| `navigateOnList: { text, id }` | `navigateTo: { text, id }` |
| `code: "Remote Dpad Down"` | `direction: "Remote Dpad Down"` — drop it when the target is on screen |
| `maxTries` (default 10) | `maxTries` (default 30) |
| `andSelect` | `andSelect` |
| `targetState: "selected"` / `"focused"` | **Prefer dropping it.** Omitted, arrival resolves itself — it accepts focused *or* selected, and checks the element itself, its parent, or its child. Use `selected: true` / `focused: true` only when a test must land on that exact node in that exact state |
| `findAndExecuteRemoteMoves: { destination }` | `navigateTo: { text }` |
| `findAndExecuteRemoteMoves: { source }` | drop it — navigation always starts from current focus |

Three behaviour changes to expect:

1. `text`/`id` are **full-match** regexes; the old commands matched substrings. Wrap partial values: `".*Settings.*"`.
2. The default arrival state is **looser, and smarter** — `navigateOnList` defaulted to `selected`; `navigateTo` with no state accepts focused *or* selected and resolves it across the element itself, its parent, or its child. That is what lets one flow work on screens that put the focus ring on a container and the label on a child, and on both Fire TV and Vega. Supplying a state turns that off: only the matched element itself is checked. So leave it out unless you specifically need the strict form.
3. **Ambiguous selectors now fail** instead of silently picking the first match, so tests that passed by luck will surface.

---

## navigateOnList

> **Superseded by [`navigateTo`](#navigateto).** Kept for existing tests; see the
> [migration table](#migrating-from-navigateonlist--findandexecuteremotemoves). New tests should use
> `navigateTo`, which takes a full Maestro selector, changes axis on its own, and reports ambiguous
> targets instead of guessing.

Navigate in one direction (D-pad) until an element is found.

### When to use

- Finding an element in a scrollable list or nav bar
- Any 1-directional navigation where you don't know the exact position
- Prefer this over blind `repeat: times: N` + `pressKey`

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `id` | string | one of id/text | — | Resource ID of target element (regex supported) |
| `text` | string | one of id/text | — | Visible text of target element (regex supported) |
| `code` | string | no | `"Remote Dpad Down"` (resolved at runtime) | Direction key to press repeatedly |
| `maxTries` | int | no | 10 | Maximum navigation attempts before failing |
| `andSelect` | bool | no | false | Press `Remote Dpad Center` after finding element |
| `targetState` | string | no | `"selected"` (resolved at runtime) | Element state to match: `selected` or `focused` |

### Valid direction codes

`Remote Dpad Up`, `Remote Dpad Down`, `Remote Dpad Left`, `Remote Dpad Right`

### Behavior

1. Reads the current view hierarchy
2. Checks if the target element exists AND has the `targetState`
3. If not found, presses the direction key and checks again
4. Repeats up to `maxTries` times
5. If the view hierarchy stops changing (list reached its end) without finding the element, automatically reverses direction and tries again (up to 2x maxTries)
6. If `andSelect: true`, presses Center after finding
7. Throws if element not found after all attempts

### Examples

```yaml
# Navigate down to find settings and select it
- navigateOnList:
    id: "com.amazon.tv.launcher:id/nav_bar_settings"
    code: "Remote Dpad Down"
    maxTries: 15
    andSelect: true
    targetState: "focused"

# Navigate left in nav bar
- navigateOnList:
    id: "nav-tab-menu-tab"
    code: "Remote Dpad Left"
    maxTries: 10
    andSelect: true

# Find by text (regex)
- navigateOnList:
    text: ".*Network.*"
    code: "Remote Dpad Down"
    maxTries: 10

# Simple shorthand (text only, defaults for everything else)
- navigateOnList: "Settings"
```

### Locale and `text:`

Automatic translation of `text:` into the device locale needs an on-device localization extractor that is not part
of this distribution, so text is matched as written. On a non-English device, select by `id:` or pass the localized text.

**Selector preference:** prefer `id:` when a `resource-id` uniquely identifies the target — it is
locale-independent and more stable.

### Common mistakes

- Using without asserting afterward — always `assertVisible` after navigation
- Setting `maxTries` too low for long lists — use 15-20 for settings menus
- Forgetting `andSelect: true` when you want to enter the item

---

## findAndExecuteRemoteMoves

> **Superseded by [`navigateTo`](#navigateto).** Kept for existing tests; see the
> [migration table](#migrating-from-navigateonlist--findandexecuteremotemoves). `navigateTo` handles
> the bi-directional case natively — it steers by geometry and switches axis on its own, so no
> `source`/`destination` pair is needed.

Bi-directional navigation using the UI hierarchy to compute the shortest path between two elements. Uses a single platform-agnostic handler (same logic on Fire TV and Vega).

### When to use

- When the target element requires moving in multiple directions (e.g., down then right)
- When `navigateOnList` can't reach the target because it only moves in one direction
- Navigating grid layouts

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `destination` | string | yes | — | Resource ID of target element |
| `source` | string | no | null | Resource ID of starting element (uses current focus if omitted) |

### Behavior

1. Reads the full view hierarchy and builds a grid model of the UI
2. Computes the shortest key-press path from source to destination
3. Executes each key press in sequence

### Examples

```yaml
# Navigate from current focus to target
- findAndExecuteRemoteMoves:
    destination: "com.amazon.tv.settings.v2:id/network_tile"

# Navigate from a known element to target
- findAndExecuteRemoteMoves:
    source: "com.amazon.tv.launcher:id/home_icon"
    destination: "com.amazon.tv.launcher:id/settings_icon"
```

### Locale and `source` / `destination`

Text is matched as written (see [navigateOnList](#navigateonlist)). Prefer resource-ids when they uniquely identify
the element.

### Common mistakes

- Using when `navigateOnList` would work (navigateOnList is more reliable for linear lists)
- Identifying the element by the wrong key — the grid keys each focusable element by its text, then its accessibility label, then its resource-id (the first one present), so pass the label when the element has one

---

## pressKey

Press remote or hardware keys. Supports long-press and settling control.

### When to use

- Pressing a single key (Home, Back, Enter, D-pad, media controls)
- Long-press interactions (e.g., hold Center for context menu)
- When `navigateOnList` is overkill for a single key press

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `key` | string | yes | — | Key name (see complete list below) |
| `longPress` | bool | no | false | Hold the key for a long-press gesture |
| `waitForAppToSettle` | bool | no | true | Wait for UI to settle after key press |

### Complete key list

| Category | Keys |
|----------|------|
| General | `Home`, `Back`, `Enter`, `Backspace`, `Escape`, `Power`, `Tab`, `Lock` |
| D-pad | `Remote Dpad Up`, `Remote Dpad Down`, `Remote Dpad Left`, `Remote Dpad Right`, `Remote Dpad Center` |
| Media | `Remote Play Pause`, `Remote Stop`, `Remote Next`, `Remote Previous`, `Remote Rewind`, `Remote Fast Forward` |
| Volume | `Volume Up`, `Volume Down` |
| System | `Remote System Navigation Up`, `Remote System Navigation Down` |
| Buttons | `Remote Button A`, `Remote Button B`, `Remote Menu` |
| TV Input | `TV Input`, `TV Input HDMI 1`, `TV Input HDMI 2`, `TV Input HDMI 3` |

### Examples

```yaml
# Simple key press
- pressKey: Home
- pressKey: "Remote Dpad Center"

# Long press for context menu
- pressKey:
    key: "Remote Dpad Center"
    longPress: true

# Press without waiting for UI settle (useful for rapid input)
- pressKey:
    key: "Remote Dpad Down"
    waitForAppToSettle: false
```

---

## assertActivity

Assert that the current foreground activity matches an expected value.

### When to use

- Verifying the correct screen/activity is displayed after navigation
- Confirming an app launched to the expected activity
- Regression testing that deep links open the right activity

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `expected` | string | yes | — | Full activity name (supports regex with `regex: true`) |
| `timeout` | long | no | 5000 | Timeout in ms to wait for activity to match |
| `output` | string | no | null | Variable name to store the result (`true` or `false`) |
| `regex` | bool | no | false | Treat `expected` as a regex pattern |

### Examples

```yaml
# Shorthand (string only)
- assertActivity: "com.amazon.tv.launcher.ui.HomeActivity_vNext"

# With timeout (Fire OS TV: the fully-qualified class, not the package/.Class form dumpsys prints)
- assertActivity:
    expected: "com.amazon.tv.settings.v2.ui.SettingsActivity"
    timeout: 10000

# Regex match
- assertActivity:
    expected: "com\\.amazon\\.tv\\.launcher\\..*"
    regex: true

# Capture activity name to variable
- assertActivity:
    expected: "com.amazon.tv.launcher.ui.HomeActivity_vNext"
    output: CURRENT_ACTIVITY
```

---

## assertLogs

Search device logs for a pattern. Scoped to logs since the last `clearLogs` call.

### When to use

- Verifying a specific log message was emitted (e.g., playback started, error occurred)
- Checking that a background event happened (not visible on screen)
- Validating app behavior that only logs, doesn't show UI

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `pattern` | string | yes | — | Text or regex pattern to search for |
| `timeout` | long | no | 10000 | Timeout in ms to keep retrying |
| `useRegex` | bool | no | false | Treat pattern as regex |
| `expectedMatches` | int | no | 1 | Minimum number of matches required |
| `searchAll` | bool | no | false | Search all logs (ignore clearLogs cursor) |
| `streamOptions` | string | no | "" | Logcat tag filter (e.g., `"MyTag:I *:S"`) |

### Examples

```yaml
# Simple pattern search
- assertLogs:
    pattern: "Video playback started"
    timeout: 20000

# Regex with tag filter
- assertLogs:
    pattern: "MediaCodecLogger.*bitrateInKbps"
    useRegex: true
    streamOptions: "MediaCodecLogger:I *:S"
    timeout: 15000

# Require multiple matches
- assertLogs:
    pattern: "frame rendered"
    expectedMatches: 5
    timeout: 30000

# Search full log history (ignore cursor)
- assertLogs:
    pattern: "FATAL EXCEPTION"
    searchAll: true
```

### Important

Always call `clearLogs` before the action you want to assert on. Otherwise `assertLogs` will search through old log history and may find stale matches.

```yaml
- clearLogs                    # set cursor
- launchApp: com.example.app   # action that emits logs
- assertLogs:                  # search only logs after clearLogs
    pattern: "App launched"
    timeout: 10000
```

### On Vega

Where the device has `journalctl`, `assertLogs` searches the journal from the `clearLogs` cursor. In the Developer
Mode Shell of Vega user builds `journalctl` is only a stub, and a one-shot `loggingctl log` read returns just the
newest ~13 KB of the log, whatever `--since` says. So `clearLogs` starts recording the log with
`loggingctl log -f -S now` ([Vega loggingctl docs](https://developer.amazon.com/docs/vega/2.0/loggingctl.html)) in
the background on the device, and `assertLogs` searches that recording, reading only what was added since its
previous poll. No root is needed.

- Call `clearLogs` before the steps you assert on: the recording starts then, so it has no earlier lines, and
  `searchAll` can't reach them either. Without `clearLogs`, the first `assertLogs` starts the recording, so it and
  every assertion after it see only the lines logged from then on.
- Run `clearLogs` again after `rebootDevice` or any other restart: a reboot ends the recording.
- Install the app before `clearLogs`: `loggingctl` shows the logs of apps installed before it started, and only
  sideloaded components, daemon-facility logs and some system components (loggingctl docs: Start or restart
  LoggingCtl after installing new apps, Log access restrictions).
- Lines are in `loggingctl`'s default format, not journalctl's:
  `Nov 06 00:51:42.682578 <host> daemon.info <name>[<pid>]: <tid> <message>`. Match the message rather than the whole
  line.
- A line usually reaches the recording within a second; keep a `timeout` of at least the default 10 s. Lines an app
  logs beyond its log budget (300 lines per second by default) never reach the log; the app logs a warning when that
  starts and when it ends (loggingctl docs: Log budget and suppression).
- The recording belongs to the CLI session that started it. It stops after an hour or at 16 MB, the next `clearLogs`
  replaces it, and the session deletes it when it ends. On the device it is in `/tmp/maestro-log-capture/`, a
  directory only the shell user can open; a reboot removes it. Run one CLI session per TV: another session's
  `clearLogs` or `assertLogs` replaces this session's recording.
- When the search fails, the message says what was searched: the recording since `clearLogs`, a recording that had
  stopped (and why), or one that `assertLogs` had to start itself.
- `streamOptions` is Android-only and ignored.

---

## assertAppInstalled

Assert that a given app/package is installed on the device, retrying until it is found or the timeout elapses. Replaces the ad-hoc `runShellCommand: "pm list packages | grep <pkg>" + assertTrue` idiom with a single declarative, cross-platform command.

**Fire TV and Vega.** On Android/FireOS this queries `pm list packages`; on Vega (which has no `pm`) it queries `vpm list packages`. Package IDs are matched exactly, so `com.foo` does not falsely match `com.foobar`.

On Android/FireOS, a preinstalled system-partition stub (e.g. the Silk browser, until it is downloaded from the Appstore) is reported as **not installed**, because launching a stub only shows an "install from the Appstore" dialog. Stubs are detected the same way the Appstore does: they declare a `MAIN` activity in the `com.amazon.device.category.system_partition_stub` category.

### When to use

- As a precondition guard: verify an app under test is installed before launching or interacting with it
- Confirming an app was successfully installed (or removed, via `output`) as part of a flow
- Cross-platform install checks that behave identically on Fire TV and Vega

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `appId` | string | yes | — | Package/app ID to check (alias: `packageName`) |
| `timeout` | long | no | 5000 | Timeout in ms to keep retrying |
| `output` | string | no | null | Variable name to store the boolean result (`"true"`/`"false"`) |

### Examples

```yaml
# Shorthand (string only) — hard-fails if not installed
- assertAppInstalled: "com.example.tvapp"

# Explicit appId with timeout
- assertAppInstalled:
    appId: "com.amazon.tv.launcher"
    timeout: 5000

# Capture result instead of failing (pair with optional + assertTrue)
- assertAppInstalled:
    appId: "com.example.maybe"
    output: APP_PRESENT
    optional: true
- assertTrue:
    condition: ${APP_PRESENT == 'true'}
```

### On failure

By default the assertion fails the flow with `App <appId> is not installed`. To branch instead of failing, set `output` (and typically `optional: true`) and inspect the stored boolean with `assertTrue`.

---

## clearLogs

Records a timestamp cursor. Subsequent `assertLogs` calls search only logs after this point. On a Vega device without
`journalctl` (user builds) it also starts recording the device log, in place of the previous recording, for at most
an hour and no longer than the session; see [assertLogs on Vega](#on-vega).

### When to use

- Before any action whose logs you want to assert on
- To scope log assertions to a specific time window
- Does NOT delete device logs — they're preserved for debugging

### Parameters

None.

### Examples

```yaml
- clearLogs
```

---

## runShellCommand

Execute a shell command on the device.

### When to use

- Reading device properties (`getprop`)
- Checking installed packages (`pm list packages`)
- Device state queries that no plugin covers
- **NOT for navigation** — use `pressKey` or `navigateOnList` instead
- **NOT for sleep** — use `extendedWaitUntil` instead

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `command` | string | yes | — | Shell command to execute |
| `outputKey` | string | no | null | Variable name to store command output |
| `timeout` | long | no | null | Timeout in ms for command execution |
| `expectResponse` | bool | no | true | Whether to wait for command output (set false for fire-and-forget) |

### Examples

```yaml
# Simple command
- runShellCommand:
    command: "getprop ro.product.model"

# Capture output to variable
- runShellCommand:
    command: "getprop ro.build.version.sdk"
    outputKey: "SDK_VERSION"
- assertTrue:
    condition: ${SDK_VERSION.trim() >= "28"}
    label: "Verify API level 28+"

# Check if app is installed (Android-only idiom — prefer assertAppInstalled, which is cross-platform)
- runShellCommand:
    command: "pm list packages | grep com.example.tvapp"
    outputKey: "APP_CHECK"
- assertTrue:
    condition: ${APP_CHECK.includes("com.example.tvapp")}
    label: "Precondition: the app is installed"
# Preferred: works on Fire TV and Vega, exact-match, one line
- assertAppInstalled: "com.example.tvapp"

# With timeout
- runShellCommand:
    command: "logcat -d | grep 'FATAL'"
    timeout: 5000
    outputKey: "CRASHES"

```

### Supports `${}` variable interpolation

```yaml
- runShellCommand:
    command: "am start -n ${ACTIVITY_NAME}"
    outputKey: "LAUNCH_RESULT"
```

---


## rebootDevice

Reboot the device and wait for it to come back online.

### When to use

- Testing post-reboot behavior (e.g., settings persistence)
- OOBE/setup flows that require a reboot
- Recovery testing

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `timeout` | long | no | 180000 (3 min) | Total timeout for reboot + recovery in ms |

### Behavior

1. Reboots the device: Fire TV runs `reboot` in the shell; Vega uses `vda reboot` (the shell of Vega user builds has no
   reboot command, and `vda reboot` needs no root)
2. Waits for device to go offline
3. Waits for device to come back online
4. Waits for boot to complete
5. Reconnects the Maestro driver session
6. **Fire TV:** keeps the device awake (`svc power stayon true`) and restores adb root on devices that grant it (a reboot
   drops adbd back to non-root); on a device without root access this step gives up after a few seconds and the flow
   continues

### Examples

```yaml
# Default timeout (3 minutes)
- rebootDevice

# Custom timeout for slow devices
- rebootDevice:
    timeout: 300000
```

### Important

After `rebootDevice`, use `extendedWaitUntil` to wait for the launcher before continuing:

```yaml
- rebootDevice
- extendedWaitUntil:
    visible:
      id: "com.amazon.tv.launcher:id/nav_container"
    timeout: ${TIMEOUT_REBOOT}
    label: "Wait for launcher after reboot"
```

---

## recoverDevice

Re-establish the Maestro driver session after the device was rebooted by something **other than Maestro** — a UI action (Settings > Restart), an OTA update, or any flow that reboots the device out from under the test. The reboot severs the driver's on-device instrumentation session; this command recovers it in place so the test can keep asserting.

### When to use

- Validating a UI-driven reboot (e.g. Settings > Device & Software > Restart) — you need to confirm the *UI* rebooted the device, so you cannot use `rebootDevice` (which reboots via CLI itself and would bypass the UI under test)
- Recovering the session after an OTA update or any externally-triggered reboot
- Any time the device reboots and you need the driver back **without** triggering another reboot

### How it differs from rebootDevice

`rebootDevice` triggers the reboot itself, then reconnects. `recoverDevice` does **not** trigger a reboot — it only performs the recovery half. Use it as the step immediately after the action that reboots the device.

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `expectsDeviceMissing` | boolean | **yes** | — | `true` when the triggering action rebooted the device (recovery waits for it to drop off the transport, then come back); `false` when the device is expected to stay reachable (skip the disconnect wait and reconnect directly) |
| `timeout` | long | no | 180000 (3 min) | Total timeout for recovery in ms |

### Behavior

`recoverDevice` recovers the driver session; whether it first waits for the device to disappear is controlled by `expectsDeviceMissing`:

- **Fire TV:** when `expectsDeviceMissing=true`, waits for the device to go offline first (the reboot must take). Then — either way — waits for the device to come back online and for the OS to finish booting (`sys.boot_completed`), reconnects the Maestro driver session, and re-asserts `svc power stayon true`. The boot wait is required because ADB comes back *before* boot completes, and reconnecting (reinstalling APKs / restarting instrumentation) against a still-booting device hangs. It does **not** re-root — the reboot was triggered externally, so root state is left untouched.
- **Vega:** when `expectsDeviceMissing=true`, waits for the device to drop off the VDA transport first. Then — either way — waits for it to reappear and for critical services (`inputd`) to be ready, then reconnects. Vega has no re-root step. (`VegaDriver` does not self-wait for the device, so these checks stay.)

Set `expectsDeviceMissing=false` when the session is wedged but the device stayed reachable, so recovery reconnects directly without waiting for a disconnect that won't happen.

> **Note:** On Fire TV, `recoverDevice` keeps the device awake (`svc power stayon true`) after reconnecting so an external reboot can't leave it free to suspend mid-test. Unlike `rebootDevice`, it does **not** re-root — the reboot was triggered externally, so root state is left untouched.

### Examples

```yaml
# Confirm the UI Restart button reboots the device, then recover and assert Home
- navigateOnList:
    text: ".*Restart.*"
    code: "Remote Dpad Down"
    andSelect: true
- pressKey: "Remote Dpad Center"   # confirm the Restart dialog
- recoverDevice:                   # recover the session severed by the UI reboot
    expectsDeviceMissing: true     # the UI action reboots the device, so wait for it to drop
- extendedWaitUntil:
    visible:
      id: "com.amazon.tv.launcher:id/nav_container"
    timeout: 60000
    label: "Wait for launcher after UI reboot"

# Session wedged but device stayed up; reconnect directly with a custom timeout
- recoverDevice:
    expectsDeviceMissing: false
    timeout: 300000
```

### Important

Place `recoverDevice` as the step right after the action that reboots the device. After it returns, use `extendedWaitUntil` to wait for the launcher (or your target screen) before continuing, same as with `rebootDevice`.

---


## factoryResetDevice

Factory reset the device and wait for it to come back.

### When to use

- OOBE/setup testing that requires a clean device
- Testing first-time user experience
- Destructive — use with caution

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `timeout` | long | no | 600000 (10 min) | Total timeout for reset + recovery in ms |

### Behavior

1. Roots the device (Fire TV) to issue the reset — **Fire TV devices without root access cannot be reset by this command**;
   on those (retail builds) the command fails within a few seconds, after the `adb root` attempt, instead of waiting
   for the timeout
2. Triggers the factory reset (Fire TV: `FACTORY_RESET` broadcast; Vega: `vfr reset --type shallow`, the command of
   [Resolve Fire TV Stick Issues](https://developer.amazon.com/docs/vega/2.0/fire-tv-stick.html)). **On a Vega device
   the command refuses unless the device reports Developer Mode off**
   (`vdcm get com.amazon.devconf/system/security/developer_mode` prints `disable`; an answer it can't read refuses
   too, rooted images included): the Vega docs
   ([Enable Developer Mode](https://developer.amazon.com/docs/vega/2.0/developer-mode.html)) say a factory reset
   disables Developer Mode and deregisters the device, and the CLI reaches a retail Vega device only through Developer
   Mode, so it could not reconnect. Reset such a device from Settings > My Fire TV > Reset to Factory Defaults
   instead, then turn Developer Mode on again
3. Waits for the device to go offline, come back online, and finish booting (shared recovery)
4. Reconnects the Maestro driver session
5. Verifies the device landed on OOBE (`user_setup_complete` cleared)
6. **Re-roots the device (Fire TV)** — a factory reset drops root, so it is restored; then keeps the device awake

> `factoryResetDevice` re-roots automatically because the reset wipes root; `rebootDevice` also
> re-roots where the device allows it (a CLI reboot drops root). `recoverDevice` does **not** re-root — the reboot
> was triggered externally, so it leaves root state untouched. Vega has no root step.
>
> Note the difference in the offline wait: `rebootDevice` and `factoryResetDevice` triggered the reboot
> themselves, so they always wait for the device to go **offline** first (Fire TV `waitForDisconnect` /
> Vega `waitForDisconnect`) and fail if it never does (the reboot didn't take). `recoverDevice` makes
> that offline wait caller-controlled via `expectsDeviceMissing`: `true` waits for the drop (the reboot
> was expected), `false` skips it and goes straight to waiting for the device to be back and ready.

A device connected over the network (`vda connect` / `adb connect` with `host:port`) may not come back: a reset can
clear its network settings and network debugging. Connect it over USB to reset it.

### Examples

```yaml
# Default timeout (10 minutes)
- factoryResetDevice

# Extended timeout (15 minutes)
- factoryResetDevice:
    timeout: 900000
```

---

## pullFile

Pull a file from the device to the local machine.

### When to use

- Collecting crash logs, screenshots, or test artifacts from device
- Extracting config files for verification
- Saving test evidence

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `source` | string | yes | — | Device file path to pull |
| `destination` | string | yes | — | Local file path to save to |

### Examples

```yaml
- pullFile:
    source: "/sdcard/logs/crash.log"
    destination: "./artifacts/crash.log"

- pullFile:
    source: "/data/local/tmp/screenshot.png"
    destination: "./test-results/screenshot.png"
```

---

## pushFile

Push one or more local files to the device.

### When to use

- Loading test data or config files onto device before a test
- Deploying test fixtures
- Setting up device state

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `source` | string or list | yes | — | Local file path(s) to push |
| `destination` | string | yes | — | Device path to push to |

### Examples

```yaml
# Single file
- pushFile:
    source: "./test_data/config.json"
    destination: "/sdcard/Download/config.json"

# Multiple files
- pushFile:
    source:
      - "./test_data/file1.txt"
      - "./test_data/file2.txt"
    destination: "/sdcard/Download/"
```

---


## waitForDeviceUptime

Block until the device has been up for at least `uptimeThreshold` seconds: a settle gate so a flow does not interact
with a device that is still booting (the device can accept a driver session before its apps are ready).

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `uptimeThreshold` | long | **yes** | — | Minimum device uptime in seconds (positive) |

### Behavior

Polls `/proc/uptime` until the threshold is reached. There is no timeout: uptime only grows while the device is
reachable, so the wait is bounded by the threshold. The command fails when the uptime cannot be read several times in
a row (device unreachable).

### Examples

```yaml
- rebootDevice
- waitForDeviceUptime:
    uptimeThreshold: 90
```

---

## getLocale

Read the device's current system locale into a variable.

### When to use

- Locale-aware flows and device-aware constants that need to branch on the device locale
- Recording the locale under test for reporting

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `envVar` | string | no | `DEVICE_LOCALE` | Variable name to store the locale (e.g. `en-US`, `es-MX`) |

### Behavior

Reads the locale via the plugin SDK (`pluginsdk.localization.getDeviceLocale()`):
- **Fire TV:** `getprop persist.sys.locale`, falling back to `ro.product.locale`
- **Vega:** `vdcm get com.amazon.devconf/system/configuration/locale`

Fails if no locale value is found.

### Examples

```yaml
# Default variable name
- getLocale
- assertTrue:
    condition: ${DEVICE_LOCALE.startsWith('es-')}
    label: "Device is set to a Spanish locale"

# Custom variable name
- getLocale:
    envVar: LOCALE_UNDER_TEST
```

---

## getOsVersion

Read the device's OS version into a variable.

### When to use

- Device-aware constants or steps that differ between OS versions (e.g. FOS 7 vs FOS 8)

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `envVar` | string | no | `DEVICE_OS` | Variable name to store the OS version |

### Behavior

Reads `driver.osVersion`:
- **Fire TV:** `ro.build.version.fireos`, falling back to `ro.system.build.version.release`
- **Vega:** the driver's detected Vega OS version

Stores an empty string if the driver reports no version.

### Examples

```yaml
# Default variable name
- getOsVersion

# Custom variable name
- getOsVersion:
    envVar: OS_UNDER_TEST
```

---

## assertVideoPlaybackState

Assert that an app's video is playing, paused or stopped, and that the state holds for a duration.

**Fire TV and Vega.** Reads the video state from the platform's media services, with no app-specific hooks.

### When to use

- Checking that playback started (e.g. after a deeplink) and keeps playing
- Checking that video paused (e.g. after `Remote Play Pause`) or stopped (e.g. after `stopApp`)

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `appId` | string | yes | — | Package (Fire TV) or component id (Vega) of the app under test. Supports `${...}` |
| `state` | string | yes | — | `playing`, `paused` or `stopped`. Supports `${...}` |
| `duration` | int | no | 60 for `playing`, 6 otherwise | Seconds the state must hold |
| `pollInterval` | int | no | 1 | Seconds between device reads |
| `waitForStateTimeout` | int | no | 60 | Seconds to wait for `state` before the hold starts |
| `maxBufferingTime` | int | no | 8, or `duration` − 1 if lower | `playing` only. Longest continuous not-playing stretch allowed during the hold (rebuffering, an ad-to-content switch), in seconds. If set, must be less than `duration`; `0` = none |

### Behavior

1. Waits up to `waitForStateTimeout` for `state`.
2. Holds for `duration`, reading the state about every `pollInterval` (a Fire TV read itself takes a few seconds).
3. Fails if the state didn't hold. For `playing`: no read during the hold was playing, or a not-playing stretch lasted longer than `maxBufferingTime`. For `paused` / `stopped`: any read showed a different state.

### Examples

```yaml
# Playing, and keeps playing for 60 s
- assertVideoPlaybackState:
    appId: com.example.music
    state: playing

# Paused, and stays paused for 6 s
- assertVideoPlaybackState:
    appId: com.example.music
    state: paused

# Stopped, with a scripted app id
- assertVideoPlaybackState:
    appId: ${output.apps.primeVideo.appId}
    state: stopped

# Shorter playing hold with a tighter buffering budget
- assertVideoPlaybackState:
    appId: com.example.music
    state: playing
    duration: 20
    maxBufferingTime: 4
```

---

## assertAudioPlaybackState

Assert that an app's audio is playing, paused or stopped, and that the state holds for a duration.

**Fire TV and Vega.** Reads the audio state from the platform's media services, with no app-specific hooks.

### When to use

- Checking that an app's audio started (e.g. after a deeplink) and keeps playing
- Checking that audio paused (e.g. after `Remote Play Pause`) or stopped (e.g. after `stopApp`)
- Video and audio states are separate signals: use it together with `assertVideoPlaybackState` to check both

### Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `appId` | string | yes | — | Package (Fire TV) or component id (Vega) of the app under test. Supports `${...}` |
| `state` | string | yes | — | `playing`, `paused` or `stopped`. Supports `${...}` |
| `duration` | int | no | 60 for `playing`, 6 otherwise | Seconds the state must hold |
| `pollInterval` | int | no | 1 | Seconds between device reads |
| `waitForStateTimeout` | int | no | 60 | Seconds to wait for `state` before the hold starts |
| `maxBufferingTime` | int | no | 8, or `duration` − 1 if lower | `playing` only. Longest continuous not-playing stretch allowed during the hold (rebuffering, an ad-to-content switch), in seconds. If set, must be less than `duration`; `0` = none |

### Behavior

1. Waits up to `waitForStateTimeout` for `state`.
2. Holds for `duration`, reading the state about every `pollInterval` (a Fire TV read itself takes a few seconds).
3. Fails if the state didn't hold. For `playing`: no read during the hold was playing, or a not-playing stretch lasted longer than `maxBufferingTime`. For `paused` / `stopped`: any read showed a different state.

### Examples

```yaml
# Playing, and keeps playing for 60 s
- assertAudioPlaybackState:
    appId: com.example.music
    state: playing

# Paused, and stays paused for 6 s
- assertAudioPlaybackState:
    appId: com.example.music
    state: paused

# Stopped, with a scripted app id
- assertAudioPlaybackState:
    appId: ${output.apps.primeVideo.appId}
    state: stopped

# Shorter playing hold with a tighter buffering budget
- assertAudioPlaybackState:
    appId: com.example.music
    state: playing
    duration: 20
    maxBufferingTime: 4
```

---

## configureWebContent

Install a web content profile on the Fire TV driver, so the pages of the browser running on the device (an Android
WebView, Silk or another embedded browser) are read through Chrome DevTools and placed in the view hierarchy; `default` removes it.

**Fire TV only.** Vega has no handler for the command; an Android device that is not a Fire TV refuses the profile
(`Web content profiles are not supported on ...`).

### When to use

- An app renders inside a browser runtime and its elements are missing from the hierarchy (interactive TV
  portals, Silk pages): install a profile, then use ordinary selectors on the page elements
- The browser's DevTools socket is not one of upstream's `webview_devtools_remote_*` sockets (some embedded browsers, Silk), or the
  pages need an extractor script that reports element state

### Parameters

The command takes one string: `default`, or the path of a profile file, relative to the working directory (like
`pushFile`'s `source`). The path may hold `${...}`; a literal path is validated when the flow is parsed, a `${...}`
path when the command runs.

### Behavior

- A profile lasts until `configureWebContent: default` or the end of the flow file. `runFlow` subflows and
  `onFlowComplete` share it; every flow file starts without one, on the primary device and on any device reached with
  `switchTo`.
- The flow header `androidWebViewHierarchy: devtools` is optional. Header only: Maestro's standard DevTools behaviour
  (upstream's WebView merge). Command only: the pages come from the profile while it is installed, and the hierarchy
  is the native tree before and after. Both: the profile wins while it is installed; after `default` the header's
  behaviour is back.
- While a profile is installed every hierarchy read lists the DevTools sockets of the browsers on the device, lists
  each browser's pages, evaluates the extractor script in every selected page and places the resulting trees: merged
  onto `android.webkit.WebView` nodes by bounds, injected under the first `placement.anchor` id that the tree
  contains when it has no `WebView` node, or placed as `placement.fallback` says when it has neither.
- A page that does not answer within the websocket timeout (5 s) is skipped with a warning; when no page answers the
  hierarchy is the native tree. A page that cannot be read and a browser whose page list does not parse are skipped
  with a warning, so the other pages are still placed; any other failure of the engine during a read (the browsers
  cannot be listed) is logged as a warning and the hierarchy is the native tree.
- An unknown key, a wrong type, a bad value or a missing file fails with the key and the file name.

### Profile keys

A profile is a YAML file kept with the tests. All keys are optional; `fireOs` holds one entry per Fire OS major
version ("8", "14"), laid over the common keys for the connected device; a version without an entry runs on the
common keys. Inside a version entry, `device` holds entries keyed by regular expressions matched against the device's
`ro.product.name`; the entry that matches is laid over the version's keys, a device that matches none runs on them,
and a name that matches two keys fails the command.

```yaml
script: profiles/extractor.js          # extractor script evaluated in every page; without one Maestro's bundled extractor runs, which reports no element state
sockets:
  extra: [my_browser_devtools_socket]  # DevTools sockets scanned besides webview_devtools_remote_*
pages:
  include: ["^My Application"]         # regular expressions on the page title; empty = every page
  acceptBlankDescription: true         # read pages whose /json description is blank (some embedded browsers)
placement:
  anchor: [com.example.app:id/web_container]   # native nodes to inject the pages under when the tree has no WebView node; the first id present wins
  fallback: attachAtRoot               # nativeOnly | attachAtRoot: what to do without a WebView node or an anchor
merge:                                 # rules for pages merged onto WebView nodes
  nativeStateWins: true                # keep the native focused/selected/enabled/clickable/checked over the page's
  syncTypedState: true                 # copy the page's state into the typed fields the selectors read
  webViewFocus: page                   # native | page: clear the WebView node's focus when the page reports a focused element
  foldOffScreenById: true              # also fold a page element onto a zero-size native node with the same id (some embedded browsers report off-screen rows at [0,0][0,0])
fireOs:                                # one entry per major version; any key above, script included, may be set per version
  "8":
    sockets:
      extra: [my_browser_devtools_socket]
  "14":
    device:                            # per device within the version; keys are regular expressions matched against getprop ro.product.name
      "mydevice.*":
        placement:
          anchor: [com.example.app:id/web_container]
```

### Examples

```yaml
appId: com.example.app
---
- configureWebContent: profiles/webview.yaml                     # path relative to the working directory
- assertVisible: ".*Please select the desired test.*"            # text that exists only in the page
- configureWebContent: default                                   # removes the installed profile
```

---

## When to Use Each Plugin

| Scenario | Plugin |
|----------|--------|
| Move focus to any element (list, rail, grid, nav bar) | `navigateTo` |
| Navigate and then select in one step | `navigateTo` with `andSelect: true` |
| Reach an element that is not rendered yet | `navigateTo` with `direction` |
| Land on a specific row of a context menu / option list | `navigateTo` with `selected: true` |
| Press a single remote key | `pressKey` |
| Verify which screen/activity is showing | `assertActivity` |
| Verify a background event via logs | `clearLogs` → action → `assertLogs` |
| Run a device query (getprop, pm list) | `runShellCommand` |
| Test post-reboot behavior | `rebootDevice` |
| Wait for a freshly booted device to settle | `waitForDeviceUptime` |
| Recover after a UI/OTA-triggered reboot (not triggered by Maestro) | `recoverDevice` |
| Test OOBE from clean state | `factoryResetDevice` |
| Collect test artifacts from device | `pullFile` |
| Load test data onto device | `pushFile` |
| Select elements of a page rendered in a browser (WebView, Silk, ...) | `configureWebContent` |

---

## Plugin Loading

These plugins are loaded automatically: the CLI built from this repository bundles `maestro-firetv-plugins-1.0.0.jar` in its `lib/` directory. No configuration needed — ServiceLoader discovers them at startup.

Verify the plugin JAR is present:
```bash
ls ~/.maestro/lib/maestro-firetv-plugins*.jar
```

If a plugin command fails with "Unknown command" at runtime, the JAR is missing from `lib/`.
