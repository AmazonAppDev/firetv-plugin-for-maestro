# Amazon Fire TV plugin for Maestro

UI test automation for **Fire TV** devices, driven by human-readable YAML flows.

Amazon Fire TV plugin for Maestro adds Fire TV support to [Maestro](https://maestro.dev), the
open-source UI testing framework created by mobile.dev ([GitHub](https://github.com/mobile-dev-inc/maestro)):
a driver for **Vega OS** Fire TV devices, a plugin SDK, and 20 Fire TV specific commands. The `maestro`
CLI and the YAML flow format work as in Maestro. It is maintained by Amazon independently of the
Maestro project; see [Relationship to Maestro](#relationship-to-maestro).

It builds from source with stock Gradle and drives a device over USB or network.

Two device families are supported:

| Family | OS | Driver | Transport |
|---|---|---|---|
| **Vega TV** | Vega OS 1.x, 2.x | `VegaDriver` (on-device Automation Toolkit) | `vda` |
| **Fire OS TV** | Fire OS 7 / Android 9+ | `FireOSDriver` → `AndroidDriver` | `adb` |

> **Read [Supported commands](#supported-commands) before writing flows.** This
> document lists only the commands verified to behave the same way on *both*
> families. Commands that work on one and not the other are listed separately under
> [Not portable](#not-portable--do-not-use-in-shared-flows) so you can avoid them.

> **What was validated:** [TEST_REPORT.md](TEST_REPORT.md) lists each command's results on a physical Vega TV,
> the Vega Virtual Device and Fire TV (Fire OS 8), the apps used, and the known issues with their workarounds.

---

## Table of contents

- [Requirements](#requirements)
- [Build](#build)
- [Connect a device](#connect-a-device)
- [Write and run your first flow](#write-and-run-your-first-flow)
- [Supported commands](#supported-commands)
- [More Fire TV commands](#more-fire-tv-commands)
- [Not portable](#not-portable--do-not-use-in-shared-flows)
- [Writing portable flows](#writing-portable-flows)
- [Troubleshooting](#troubleshooting)
- [Further documentation](#further-documentation)
- [Privacy and network use](#privacy-and-network-use)
- [Security](#security)
- [Relationship to Maestro](#relationship-to-maestro)
- [Dependencies](#dependencies)
- [License](#license)

---

## Requirements

| Requirement | Version | Verify with | Notes |
|---|---|---|---|
| **JDK** | **exactly 17** | `java -version` | Not "17 or higher". See below. |
| **Gradle** | 8.14 | *bundled* | The wrapper is committed; do not install Gradle. |
| **Android SDK** | API 34 | `echo $ANDROID_HOME` | **Only for the full `./gradlew build` and `./gradlew test`**, which also build the `maestro-android` module. Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`. `./gradlew :maestro-cli:installDist` does not need it. |
| **`vda`** | any recent | `vda version` | **Vega TV only.** Ships with the [Vega Developer Tools](https://developer.amazon.com/docs/vega/2.0/install-vega-sdk.html); must be on `PATH`. |
| **`adb`** | any recent | `adb version` | **Fire OS TV only.** Ships with Android platform-tools. |

### JDK 17 is a hard requirement

The build pins a Java 17 toolchain and does **not** configure a toolchain-download
resolver, so Gradle cannot fetch a JDK for you. On any other JDK the build fails at
configuration time:

```
Cannot find a Java installation on your machine matching:
{languageVersion=17, vendor=any vendor, ...}. Toolchain download repositories
have not been configured.
```

Additionally, two modules compile with `-Xjdk-release=17`, which requires a JDK that
ships `lib/ct.sym`. Most distributions (Temurin, Corretto, Oracle) include it; some
minimal/headless packages do not, giving:

```
e: This JDK does not have the 'ct.sym' file required for the '-Xjdk-release=17' option
```

If your default JDK is a different version, point the build at a JDK 17 explicitly
rather than changing your system default:

```bash
export JAVA_HOME=/path/to/jdk-17
export PATH="$JAVA_HOME/bin:$PATH"
java -version          # must report 17
```

---

## Build

### 1. Clone and build the CLI

```bash
git clone <this-repo-url>
cd <repository-directory>

./gradlew :maestro-cli:installDist
```

The runnable CLI is now at `maestro-cli/build/install/maestro/bin/maestro`. The
Fire TV command plugins are bundled into it automatically — there is no separate
plugin install step.

### 2. Install it on your `PATH`

> **This replaces an existing Maestro in `~/.maestro`.** `installLocally.sh` deletes
> `~/.maestro/bin` and `~/.maestro/lib`, then copies this build there. Maestro's own installer
> (`get.maestro.mobile.dev`) installs upstream Maestro in the same place by default, so an upstream Maestro
> installed that way is replaced and `maestro` runs this build afterwards. Installing upstream
> Maestro again replaces this build in turn.

```bash
./installLocally.sh
export PATH="$HOME/.maestro/bin:$PATH"

maestro --version      # should print 2.4.0
```

`installLocally.sh` runs the Gradle build and copies `bin/` and `lib/` into
`~/.maestro/`. Add the `export` line to your shell profile to make it permanent.

### 3. Verify the plugins are bundled

```bash
ls ~/.maestro/lib | grep -i firetv
# maestro-firetv-plugins-1.0.0.jar
```

### Other build targets

```bash
./gradlew :maestro-firetv-plugins:build   # just the Fire TV commands
./gradlew release                         # distributable tar + all modules
./maestro test my_flow.yaml               # build-and-run in one step (dev loop)
```

The `./maestro` wrapper rebuilds on every invocation — convenient while changing
framework code, ~10–15 s slower per run. Use the installed binary otherwise.

---

## Connect a device

### Vega TV

```bash
vda devices
# List of devices attached
# G0V0MA0123456789   device
```

**Developer Mode must be on**: see
[Step 2: configure Developer Mode](https://developer.amazon.com/docs/vega/2.0/run-apps.html#step-2-configure-developer-mode).
Maestro drives the device through the on-device **Automation Toolkit**, whose JSON-RPC port it
forwards over `vda`. You don't start the toolkit yourself: when it is not running, the CLI
enables it the way [Set Up Testing with Appium](https://developer.amazon.com/docs/vega/2.0/appium-setup.html)
does, with `vda shell "touch /tmp/automation-toolkit.enable"`, so no root is needed. Files in `/tmp`
don't survive a reboot, so the CLI does this again after `rebootDevice` and other reboots. The
toolkit stays enabled when a session ends (turning it off and on for every run would soon hit the
device's limit on service starts). The CLI never turns it off, so it keeps running until the TV
restarts (or until something removes its enable files): restart the TV to turn it off.
While it runs it serves its JSON-RPC API (UI tree, key and text input, screenshots) on port 8383
of the TV's loopback interface and doesn't ask callers to authenticate, so any program on the TV
can use it; the CLI's `vda forward` makes it reachable from your computer while a session runs.

If the CLI cannot enable the toolkit, the session stops after about 10 seconds with
`The Automation Toolkit is not running on <serial>, and the CLI could not enable it` and the
reason for each way it tried; usually Developer Mode is off. If the toolkit was enabled but
doesn't answer, the session stops after 90 seconds with
`The Automation Toolkit did not start within 90 s`: restart the TV, then run again.

### Fire OS TV

```bash
adb devices -l
# G0W0MA0123456789   device  product:<product> model:AFTSS

# over the network instead of USB
adb connect <device-ip>:5555
```

Enable **Developer options → ADB debugging** on the device and accept the
authorisation prompt on screen.

### `--device` is mandatory on Vega TV

Always pass `--device <serial>`:

```bash
maestro --device <serial> test my_flow.yaml
```

Without it, Vega detection is skipped entirely and the run falls through to the
Android driver, failing with a misleading error:

```
Failed to install apk /tmp/maestro-app....apk: Install failed: /bin/sh: cmd: command not found
```

Fire OS TV does not require the flag, but passing it is harmless and keeps runs
deterministic when several devices are attached. **A Vega device also appears in
`adb devices`**, so the serial alone does not tell you which family you have — check
`adb -s <serial> shell getprop ro.build.version.fireos`; it is empty on Vega.

---

## Write and run your first flow

Create `my_flow.yaml`:

```yaml
appId: com.example.myapp
---
- launchApp
- extendedWaitUntil:
    visible: "Sign in"
    timeout: 20000
- navigateOnList:
    text: "Sign in"
    code: "Remote Dpad Right"
    targetState: "focused"
    maxTries: 10
- pressKey: "REMOTE_CENTER"
- assertVisible: "Welcome"
- takeScreenshot: /tmp/after_signin
```

Run it:

```bash
maestro --device <serial> test my_flow.yaml          # one flow
maestro --device <serial> test tests/                # a directory of flows
maestro --device <serial> check-syntax my_flow.yaml  # parse only, no device
```

### Useful CLI options

```bash
# JUnit XML for CI
maestro --device <serial> test --format=junit --output=results.xml tests/

# HTML report
maestro --device <serial> test --format=html --output=results.html tests/

# pass variables into a flow (read as ${USERNAME})
maestro --device <serial> test -e USERNAME=testuser -e PASSWORD=secret tests/login.yaml

# filter by tags declared in the flow's `tags:` config
maestro --device <serial> test --include-tags=smoke tests/
maestro --device <serial> test --exclude-tags=slow tests/

# save screenshots and hierarchy dumps for a failing run
maestro --device <serial> test --debug-output ./debug tests/
```

### Inspecting the UI

```bash
maestro --device <serial> hierarchy       # print the view tree as JSON
```

Use the view tree to find the `text`, `accessibilityText`, and `resource-id` values
your selectors need. On Fire OS TV most on-screen labels live in
`accessibilityText` rather than `text`.

---

## Supported commands

**Every command in this section is verified to work on both Vega TV and Fire OS TV.**
Where the two families need different *arguments*, the difference is stated — the
command itself is usable on both.

### App lifecycle

| Command | Usage | Both-platform constraints |
|---|---|---|
| `launchApp` | `- launchApp` | Cannot target a **system launcher** on Fire OS TV (protected package — the implicit force-stop is refused). Use `pressKey: "HOME"` to reach the home screen. Do **not** pass `clearState`, `permissions`, or `arguments` — see [Not portable](#not-portable--do-not-use-in-shared-flows). |
| `stopApp` | `- stopApp` | Same system-launcher restriction on Fire OS TV. |
| `killApp` | `- killApp` | Same system-launcher restriction on Fire OS TV. |
| `openLink` | `- openLink: "https://example.com"` | Deep-link dispatch. Extra parameters (`browser`, `autoVerify`, `appId`) are ignored on Vega. |

### Navigation and input

| Command | Usage | Both-platform constraints |
|---|---|---|
| `pressKey` | `- pressKey: "REMOTE_RIGHT"` | **Only the 17 keys listed below.** |
| `back` | `- back` | |
| `navigateOnList` | see below | **Must** pass `targetState: "focused"` and an axis-matched `code`. |
| `tapOn` | `- tapOn: "Sign in"` | On a TV this is D-pad focus + CENTER, not a touch event (Fire OS uses touch only on a device with a touchscreen), so the target **must be focusable**. On Fire OS TV the target also needs a label that is unique on screen if its row scrolls under the focus; otherwise the command fails rather than select a neighbour, so use `navigateTo`. |
| `doubleTapOn` | `- doubleTapOn: "Item"` | Same focusable-only constraint. |
| `longPressOn` | `- longPressOn: "Item"` | Same focusable-only constraint. |

**The 17 portable keys.** These are the only key names accepted on both families:

```
ENTER          BACKSPACE      BACK           HOME           POWER
REMOTE_UP      REMOTE_DOWN    REMOTE_LEFT    REMOTE_RIGHT   REMOTE_CENTER
REMOTE_PLAY_PAUSE   REMOTE_STOP    REMOTE_NEXT    REMOTE_PREVIOUS
REMOTE_REWIND       REMOTE_FAST_FORWARD           REMOTE_MENU
```

`pressKey` also accepts a map form:

```yaml
- pressKey:
    key: "REMOTE_CENTER"
    longPress: false
    waitForAppToSettle: true
```

**`navigateOnList`** is the portable way to move focus through a list or menu. It
reads the view tree, presses the given direction until the target is focused, and
back-tracks automatically if it overshoots.

```yaml
- navigateOnList:
    text: "Settings"          # or: id: "com.example:id/settings"
    code: "Remote Dpad Right" # axis of the list; see note
    targetState: "focused"    # REQUIRED for portability
    maxTries: 10
    andSelect: false          # true = press CENTER on arrival
```

Two arguments are mandatory in practice:

- **`targetState: "focused"`** — the default is `selected`, and Vega's view tree never
  emits a `selected` attribute, so the default can never match and the command
  always throws.
- **`code`** — the direction must match the list's axis. The default is
  `Remote Dpad Down` (vertical); a horizontal menu needs `Remote Dpad Right`.

Note `code` uses the *spelled-out* key description (`"Remote Dpad Right"`), whereas
`pressKey` uses the enum name (`"REMOTE_RIGHT"`). They are not interchangeable.

### Assertions

| Command | Usage | Both-platform constraints |
|---|---|---|
| `assertVisible` | `- assertVisible: "Home"` | Also accepts `text:` (regex) and `id:`. |
| `assertNotVisible` | `- assertNotVisible: "Error"` | |
| `assertTrue` | `- assertTrue: ${count > 0}` | JavaScript condition. |
| `assertActivity` | `- assertActivity: {expected: "...", timeout: 20000}` | **Identifier differs per family** — see below. |
| `assertAppInstalled` | `- assertAppInstalled: {appId: "...", timeout: 20000}` | **Identifier differs per family** — see below. |
| `assertLogs` | `- assertLogs: {pattern: "...", timeout: 20000}` | Run `clearLogs` before the steps you assert on: on Vega user builds the search covers only the lines recorded since `clearLogs` ([details](docs/PLUGINS_REFERENCE.md#on-vega)). Use specific patterns, not broad regexes. |

`assertActivity` and `assertAppInstalled` need **different strings on each family**,
so parameterise them rather than hard-coding:

| | Vega TV | Fire OS TV |
|---|---|---|
| `assertActivity` expects | the running **component id**, as listed by `vlcm list` on the device | the **exact fully-qualified activity class**, as reported by `dumpsys`. Use `regex: true` if you do not know it — and note the activity class may live in a different package from the app id. |
| `assertAppInstalled` expects | the **package id**, as listed by `vpm list packages` | the package id, as listed by `pm list packages` |
| the flow's `appId` (`launchApp`, `stopApp`, `killApp`) | the **package id**: `launchApp` sends `vmsgr send orpheus://<appId>`, and `stopApp`/`killApp` run `vlcm terminate-app --pkg-id <appId>`, which does nothing for a component id | the package id |

On Vega the component id and the package id are often **not the same string** for the
same app (for example a component `…launcher.main` whose package is `…launcher`), so
you cannot reuse one value for both commands. Query the device to get each:

```bash
# Vega TV
vda -s <serial> shell "vlcm list"           # component ids  -> assertActivity
vda -s <serial> shell "vpm list packages"   # package ids    -> assertAppInstalled

# Fire OS TV
adb -s <serial> shell dumpsys activity activities | grep mResumedActivity
adb -s <serial> shell pm list packages
```

### Waiting and flow control

| Command | Usage |
|---|---|
| `extendedWaitUntil` | `- extendedWaitUntil: {visible: "Home", timeout: 20000}` |
| `waitForAnimationToEnd` | `- waitForAnimationToEnd: {timeout: 5000}` |
| `repeat` | `- repeat: {times: 3, commands: [...]}` |
| `retry` | `- retry: {maxRetries: 2, commands: [...]}` |
| `runFlow` | `- runFlow: other_flow.yaml` |
| `runScript` | `- runScript: {file: ./scripts/helper.js}` — path is relative to **the flow file**, and is **not** variable-interpolated |
| `evalScript` | `- evalScript: ${output.x = 1}` |

### Capture and files

| Command | Usage | Both-platform constraints |
|---|---|---|
| `takeScreenshot` | `- takeScreenshot: /abs/path/name` | Relative paths resolve against the **current working directory**, not the flow file. Prefer absolute paths. On Vega the image comes from the Automation Toolkit (PNG, no root needed). |
| `pushFile` | `- pushFile: {source: "...", destination: "..."}` | YAML key is `source` (singular) and accepts a string *or* a list. **Destination differs:** `/tmp` on Vega, `/sdcard` on Fire OS TV. |
| `pullFile` | `- pullFile: {source: "...", destination: "..."}` | Same path difference. |

### Shell, logs, and clipboard

| Command | Usage | Both-platform constraints |
|---|---|---|
| `runShellCommand` | see below | **Exit codes are not handled the same way** — always assert on the output. |
| `setClipboard` | `- setClipboard: "text"` | In-memory clipboard, not the device clipboard. |
| `copyTextFrom` | `- copyTextFrom: {id: "..."}` | In-memory clipboard. |

**`runShellCommand` — always assert on `outputKey`.** A non-zero exit aborts the
flow on Fire OS TV but is *silently ignored* on Vega, so never treat the step
completing as evidence the command succeeded:

```yaml
- runShellCommand:
    command: "getprop ro.build.version.release"
    outputKey: "osVersion"
- assertTrue: ${osVersion.includes("9")}
```

The captured value is read as **`${osVersion}`** — not `${output.osVersion}`.

---

## More Fire TV commands

These commands come with the Fire TV command pack as well. They are documented in
[docs/PLUGINS_REFERENCE.md](docs/PLUGINS_REFERENCE.md) and are **not** part of the
both-family verification above.

| Command | Purpose | Families |
|---|---|---|
| `navigateTo` | Move focus with the D-pad to any element matched by a full selector, and verify arrival. Recommended over `navigateOnList` and `findAndExecuteRemoteMoves`, which it supersedes. Ambiguous selectors fail: select by `id` when a label also appears as a caption. | Vega, Fire OS |
| `recoverDevice` | Reconnect the driver session (`expectsDeviceMissing: false`), or wait for a reboot the flow did not trigger itself and reconnect (`true`). Replaces `driverReconnect`. | Vega, Fire OS |
| `waitForDeviceUptime` | Wait until the device has been up for `uptimeThreshold` seconds (settle gate after a boot). | Vega, Fire OS |
| `getLocale` / `getOsVersion` | Read the device locale / OS version into `DEVICE_LOCALE` / `DEVICE_OS` (or `envVar`). | Vega, Fire OS |
| `assertVideoPlaybackState` / `assertAudioPlaybackState` | Assert that an app's video or audio is `playing`, `paused` or `stopped`, and holds for a duration. | Vega, Fire OS |
| `configureWebContent` | Read the pages of a browser running on the device (WebView, Silk) into the view hierarchy through DevTools. | Fire OS |

Selector text is matched as written: automatic translation of `text:` into the device locale
needs an on-device localization extractor that is not part of this distribution. On a
non-English device, select by `id` or use the localized text.

---

## Not portable — do not use in shared flows

These commands behave differently between the two families. Using them in a flow
meant for both will either fail on one, or — worse — silently pass while doing
nothing.

### Works on Fire OS TV, throws on Vega TV

| Command | On Vega |
|---|---|
| `swipe` | throws — *"not applicable on D-pad TV"* |
| `scroll` | throws — use `repeat` + `pressKey` instead |
| `scrollUntilVisible` | throws (implemented via `swipe`) — use `navigateOnList` |
| `setLocation`, `travel` | throws — no GPS |
| `startRecording` | throws — not in the Automation Toolkit API |
| `pressKey` with `VOLUME_UP`, `VOLUME_DOWN`, `LOCK`, `ESCAPE`, `TAB`, `REMOTE_BUTTON_A`, `REMOTE_BUTTON_B`, `TV_INPUT`, `TV_INPUT_HDMI_1`, `TV_INPUT_HDMI_2`, `TV_INPUT_HDMI_3`, `REMOTE_SYSTEM_NAVIGATION_UP`, `REMOTE_SYSTEM_NAVIGATION_DOWN` | throws — these 13 keys are unmapped |

### Works on Fire OS TV, silently does nothing on Vega TV

**This is the dangerous category** — the flow stays green while the precondition it
was supposed to establish never happened.

| Command | Consequence on Vega |
|---|---|
| `clearState` | app state is **not** cleared; flows do not start clean |
| `setPermissions` | permissions are **not** granted |
| `launchApp` with `clearState:`, `permissions:`, or `arguments:` | all three are silently discarded |

Establish these preconditions outside the flow and verify them with an explicit
assertion instead.

### Unreliable or unsupported on both

| Command | Status |
|---|---|
| `openBrowser` | **Fails on every platform** — not implemented; the flow will not parse. |
| `setAirplaneMode`, `toggleAirplaneMode` | Throws on Vega; **silently does nothing** on Fire OS TV. Never assert offline behaviour through these. |
| `addMedia` | Fails on both Fire TV families — no media gallery. |
| `setOrientation` | Accepted but has no effect on either; TVs are fixed-orientation. |
| `clearKeychain` | iOS-only concept; no-op on both. |
| `findAndExecuteRemoteMoves` | Presses computed moves but **always reports success**, even if focus never arrived. If you use it, assert the destination yourself. |
| `assertScreenshot` | Needs a genuinely static screen. Animated home screens produce false mismatches. |
| `inputText` and `inputRandom*`, `eraseText`, `pasteText`, `hideKeyboard` | Not portable. Text entry mechanisms differ per family, and some TV UIs expose no editable node at all — see [docs/BEST_PRACTICES.md](docs/BEST_PRACTICES.md). |
| `assertWithAI`, `assertNoDefectsWithAI`, `extractTextWithAI` | Not available: they upload screenshots to a hosted AI service, and third-party cloud AI is disabled in this distribution. |
| `rebootDevice`, `factoryResetDevice` | Disruptive/destructive and device-build dependent. Not covered here. A Fire OS TV without root access cannot be reset with `factoryResetDevice` (the step fails within a few seconds, after the `adb root` attempt), and neither can a Vega TV unless it reports Developer Mode off: a reset disables Developer Mode and deregisters the device, so the CLI could not reconnect. A Vega TV reboots through `vda reboot`, and the CLI enables the Automation Toolkit again when it reconnects. |

---

## Writing portable flows

Eight rules that keep a flow working on both families:

1. **Always pass `--device <serial>`.** Required on Vega, harmless on Fire OS.
2. **Navigate with `navigateOnList`**, never `swipe`/`scroll`/`scrollUntilVisible`.
   Always pass `targetState: "focused"` and an axis-matched `code`.
3. **Restrict `pressKey` to the 17 portable keys.**
4. **Never depend on `clearState`, `setPermissions`, or `launchApp` arguments** for
   test isolation. Set up state out-of-band and assert it.
5. **Always capture `outputKey` from `runShellCommand` and assert its contents.**
   Read it as `${key}`, not `${output.key}`.
6. **Parameterise `assertActivity` / `assertAppInstalled` identifiers** and file
   destinations (`/tmp` vs `/sdcard`) per family — pass them in with `-e`.
7. **Reach the home screen with `pressKey: "HOME"`**, which works on both, rather
   than `launchApp` on a system launcher.
8. **Open flows with a wake step inside `retry`.** Both families run a screensaver
   that takes foreground when idle and will steal focus mid-flow:

```yaml
- retry:
    maxRetries: 4
    commands:
      - pressKey: "HOME"
      - extendedWaitUntil:
          visible: "Home"
          timeout: 25000
```

To branch per family, use `when: platform: Vega` or `platform: Android` (a Fire OS TV reports
Android), or `${maestro.platform}` in scripts (`vega` or `android`).

Use absolute paths for `takeScreenshot`, `pushFile`, and `pullFile` (they resolve
against the working directory), and flow-relative paths for `runScript` and
`addMedia` (they resolve against the flow file and are not interpolated).

---

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `Cannot find a Java installation ... matching {languageVersion=17}` | Your JDK is not 17. Set `JAVA_HOME` to a JDK 17 — the build cannot download one. |
| `This JDK does not have the 'ct.sym' file` | Your JDK 17 is a minimal build. Use a full distribution (Temurin, Corretto, Oracle). |
| `SDK location not found. Define a valid SDK location with an ANDROID_HOME environment variable ...` | `./gradlew build` and `./gradlew test` also build `maestro-android`, which needs the Android SDK. Set `ANDROID_HOME`, or build only the CLI with `./gradlew :maestro-cli:installDist`. |
| `Install failed: /bin/sh: cmd: command not found` | You omitted `--device` on a Vega device, so the Android driver was selected. Add `--device <serial>`. |
| `The Automation Toolkit is not running on <serial>, and the CLI could not enable it` | Turn on Developer Mode on the Vega TV (see [Vega TV](#vega-tv)), then run again. The message gives the reason for each way the CLI tried. |
| `The Automation Toolkit did not start within 90 s after the CLI enabled it` | The toolkit's enable file is there but the toolkit doesn't answer: it failed to start, or it was started more than five times within a minute (the device's limit on service starts). Restart the TV, then run again. |
| `Unable to launch app <system launcher>` | `launchApp` cannot force-stop a protected package on Fire OS. Use `pressKey: "HOME"`, or pass `stopApp: false`. |
| `Unable to launch app <appId>` on Fire OS, for an installed app | The app may have only a TV launcher entry. Pass its activity in `launchApp` `arguments`: see [KI-8](TEST_REPORT.md#ki-8-fire-tv-launchapp-fails-for-apps-that-have-only-a-tv-launcher-entry). |
| `Could not navigate to element: X` | Missing `targetState: "focused"`, or `code` does not match the list axis. |
| `Invalid Key code: REMOTE_RIGHT` | `navigateOnList.code` needs the description form: `"Remote Dpad Right"`. |
| `Key X is not mapped for Vega` | Not one of the 17 portable keys. The error lists the valid set. |
| `TypeError: Cannot read property ... of undefined` after `runShellCommand` | Read `outputKey` as `${key}`, not `${output.key}`. |
| `Assertion is false: "Home" is visible` between steps | The screensaver took foreground. Add the wake preamble from rule 8. |
| `pushFile: source file does not exist` | Relative paths resolve against the working directory. Use an absolute path. |
| Flow file does not exist for `runScript` | `runScript.file` is flow-file-relative and is not variable-interpolated. |
| `maestro: command not found` | `export PATH="$HOME/.maestro/bin:$PATH"`. |
| `Java heap space` during build | `export GRADLE_OPTS="-Xmx4g"`. |

Collect artefacts for a failing run with `--debug-output ./debug`, and inspect the
live tree with `maestro --device <serial> hierarchy`.

---

## Further documentation

| Document | Contents |
|---|---|
| [docs/SETUP_GUIDE.md](docs/SETUP_GUIDE.md) | Environment setup |
| [docs/LOCAL_TESTING_GUIDE.md](docs/LOCAL_TESTING_GUIDE.md) | Build, device connection, debugging |
| [docs/MAESTRO_OSS_GUIDE.md](docs/MAESTRO_OSS_GUIDE.md) | Full YAML command reference |
| [docs/PLUGINS_REFERENCE.md](docs/PLUGINS_REFERENCE.md) | Fire TV commands: parameters, behaviour, examples |
| [docs/BEST_PRACTICES.md](docs/BEST_PRACTICES.md) | Test authoring guidance |
| [docs/PLUGIN_AUTHORING_GUIDE.md](docs/PLUGIN_AUTHORING_GUIDE.md) | Writing custom commands |
| [docs/MAESTRO_ARCHITECTURE.md](docs/MAESTRO_ARCHITECTURE.md) | System design |
| [SUPPORT.md](SUPPORT.md) | Getting help |
| [SECURITY.md](SECURITY.md) | Reporting security issues |
| [NOTICE](NOTICE) | Attribution and third-party material |
| [Maestro documentation](https://docs.maestro.dev) | Everything that is not Fire TV specific |

---

## Privacy and network use

This distribution sends no telemetry. The Maestro CLI makes these requests on its own; this
CLI does not:

| Request in Maestro | In this distribution |
|---|---|
| Usage events to mobile.dev's PostHog project (`https://us.i.posthog.com`), with a first-run analytics notice | Not sent. No notice is printed and no analytics state is written |
| A request for the latest Maestro version (`https://api.copilot.mobile.dev/v2/maestro/version`) and Maestro's changelog (`raw.githubusercontent.com`) | Not sent, so the CLI never shows an upgrade prompt |
| Error reports with the error and the command line (`https://api.copilot.mobile.dev/maestro/error`) | Not sent |
| Screen reports with the view-hierarchy depth (`https://api.copilot.mobile.dev/maestro/screen`) | Not sent |

The switch is `Telemetry.ENABLED` in `maestro-cli/src/main/java/maestro/cli/util/Telemetry.kt`, and
each guard is marked `TELEMETRY-DISABLED`. `MAESTRO_CLI_NO_ANALYTICS` and
`MAESTRO_DISABLE_UPDATE_CHECK` are not needed.

The CLI uses the network beyond your devices only when you run a command that needs it:

- The commands for mobile.dev's hosted services (`cloud`, `login`, `logout`,
  `list-cloud-devices`, `download-samples`, `chat`) use mobile.dev's services under mobile.dev's
  terms. `record` without `--local` uploads the recording to `https://maestro-record.ngrok.io` to
  render it, and `test --analyze` uploads the run's screenshots and logs to
  `api.copilot.mobile.dev`. These requests carry an install ID (random for each run, unless an
  earlier Maestro install left one in `~/.maestro/analytics.json`), the CLI version, and the OS
  name and CPU architecture. If `MAESTRO_API_URL` is set, they go to that URL instead.
- These commands are Maestro features, not part of Fire TV support.
- Maestro's installer (`curl -Ls "https://get.maestro.mobile.dev" | bash`) installs upstream
  Maestro into `~/.maestro`, which replaces this project; upstream Maestro has no Fire TV support.

---

## Security

If you discover a potential security issue in this project, do **not** open a public GitHub issue.
Report it as described in [SECURITY.md](SECURITY.md).

### Use a trusted network

While a flow runs on a Fire OS TV, two parts of the Android driver that come from Maestro accept
connections without authentication: the driver on the TV listens on all of the TV's network
interfaces, and the port forwarder that the CLI opens on your computer listens on all of your
computer's interfaces. Anyone who can reach either port can read the screen and send input to the TV
while the session is open. Run tests on a trusted network, or block incoming connections with your
computer's firewall. The Vega OS connection listens on localhost only.

---

## Relationship to Maestro

Amazon Fire TV plugin for Maestro is derived from [Maestro](https://github.com/mobile-dev-inc/maestro)
([maestro.dev](https://maestro.dev)), created by mobile.dev inc. and licensed under the
Apache License 2.0. The YAML flow format, the CLI and most of the code come from Maestro —
thank you to the Maestro maintainers and contributors. This project adds Fire TV support and
is maintained by Amazon independently of the Maestro project; it is not affiliated with,
sponsored by or endorsed by mobile.dev inc.

- **What it adds:** the Vega OS driver (`VegaDriver`) and Fire OS driver (`FireOSDriver`), the
  plugin system (`maestro-plugins`, `maestro-plugin-sdk`) and the bundled Fire TV commands
  (`maestro-firetv-plugins`).
- **Base version:** Maestro 2.4.0. New Maestro releases are taken in over time.
- **Upstream first:** a change that is not specific to Fire TV belongs in Maestro; see
  [Maestro's contributing guide](https://github.com/mobile-dev-inc/maestro/blob/main/CONTRIBUTING.md).
- **Differences from Maestro besides Fire TV support:**
  - Third-party Generative AI clients (OpenAI, Anthropic) are excluded and Maestro's cloud AI
    commands are disabled — see the `THIRD-PARTY-GENAI-DISABLED` markers in
    `maestro-ai/build.gradle.kts`.
  - Maestro's legacy browser-based Studio is not included (Maestro removed it in 2.6.0);
    `maestro studio` prints a notice. The build needs no Node.js or npm.
  - Telemetry to mobile.dev (usage analytics, error and screen reports, the update check) is
    disabled — see [Privacy and network use](#privacy-and-network-use) and the
    `TELEMETRY-DISABLED` markers.
  - MCP (Model Context Protocol) is disabled; it is optional and not required for device
    automation. To re-enable, see the `MCP-DISABLED` markers in `settings.gradle.kts`,
    `maestro-cli/build.gradle.kts`, and `maestro-cli/.../App.kt`.
  - The build uses the public Gradle wrapper and public repositories only: Maven Central, Google's
    Maven repository and the Gradle Plugin Portal.

## Dependencies

This project is a fork of [Maestro](https://github.com/mobile-dev-inc/maestro) 2.4.0 and keeps
Maestro's dependencies; see [Relationship to Maestro](#relationship-to-maestro). Gradle resolves all
Java and Kotlin libraries from Maven Central and Google's Maven repository at build time, and the
build tools from the Gradle Plugin Portal. The build uses no Node.js, npm, CocoaPods or Python
packages. To list the full tree with versions:

```bash
./gradlew :maestro-cli:dependencies --configuration runtimeClasspath      # what the CLI ships
./gradlew :maestro-android:dependencies --configuration debugRuntimeClasspath   # maestro-app.apk
./gradlew :maestro-android:dependencies --configuration debugAndroidTestRuntimeClasspath   # maestro-server.apk
```

The `maestro` CLI distribution (`lib/`) contains 171 third-party libraries. 146 are under the Apache
License 2.0 only; the others are under the MIT, BSD-2-Clause, BSD-3-Clause, ISC, UPL-1.0, MPL-2.0,
ICU and CC0-1.0 licenses, or offer a choice (JNA: Apache-2.0 or LGPL-2.1; ALPN API: Apache-2.0 or
EPL-1.0; javax.annotation-api: CDDL-1.1 or GPL-2.0 with the Classpath Exception). The main ones:

| Used for | Libraries | License |
|---|---|---|
| Kotlin runtime and coroutines | [Kotlin](https://kotlinlang.org/), kotlinx.coroutines, kotlinx.serialization, kotlinx-html, kotlinx-io | Apache-2.0 |
| Device and driver communication | [gRPC Java](https://github.com/grpc/grpc-java), [grpc-kotlin](https://github.com/grpc/grpc-kotlin), [Netty](https://netty.io/), [Protocol Buffers](https://github.com/protocolbuffers/protobuf), [OkHttp](https://square.github.io/okhttp/), [Okio](https://github.com/square/okio), [Ktor](https://ktor.io/), [dadb](https://github.com/mobile-dev-inc/dadb) | Apache-2.0; Protocol Buffers BSD-3-Clause |
| YAML flows and data formats | [Jackson](https://github.com/FasterXML/jackson) (databind, YAML, XML, Kotlin, JSR-310), Gson, Woodstox, SnakeYAML | Apache-2.0; Stax2 API BSD-2-Clause |
| JavaScript in flows (`runScript`, `evalScript`) | [GraalJS](https://github.com/oracle/graaljs) 23.0 (default engine) with Truffle, GraalVM SDK, TRegex and [ICU4J](https://github.com/unicode-org/icu); [Mozilla Rhino](https://github.com/mozilla/rhino) (`jsEngine: rhino`) | GraalJS: UPL-1.0 (and MIT); ICU4J: ICU; Rhino: MPL-2.0 |
| Command line and output | [picocli](https://picocli.info/), [Clikt](https://github.com/ajalt/clikt), [Mordant](https://github.com/ajalt/mordant), [Jansi](https://github.com/fusesource/jansi), [JNA](https://github.com/java-native-access/jna) | Apache-2.0; JNA Apache-2.0 or LGPL-2.1 |
| Logging and metrics | [Log4j 2](https://logging.apache.org/log4j/2.x/), [SLF4J](https://www.slf4j.org/), [Micrometer](https://github.com/micrometer-metrics/micrometer) (with HdrHistogram and LatencyUtils) | Apache-2.0; SLF4J MIT; HdrHistogram BSD-2-Clause or CC0-1.0; LatencyUtils CC0-1.0 |
| Android, iOS and web helpers | [apk-parser](https://github.com/hsiafan/apk-parser), axml, [dd-plist](https://github.com/3breadt/dd-plist), [appdirs](https://github.com/harawata/appdirs), [Selenium](https://www.selenium.dev/) | apk-parser BSD-2-Clause; dd-plist MIT; others Apache-2.0 |
| Screenshots and recordings | [Skiko](https://github.com/JetBrains/skiko), [JCodec](http://jcodec.org/), [image-comparison](https://github.com/romankh3/image-comparison) | Apache-2.0; JCodec BSD-2-Clause (FreeBSD) |
| Other | Apache Commons (IO, Codec, Lang, Compress), [jarchivelib](https://github.com/thrau/jarchivelib), [Datafaker](https://www.datafaker.net/), [kotlin-result](https://github.com/michaelbull/kotlin-result), [PostHog server SDK](https://github.com/PostHog/posthog-android) (telemetry is off; see [Privacy and network use](#privacy-and-network-use)) | Apache-2.0; kotlin-result ISC; PostHog MIT |

**On-device Android driver.** The Fire OS TV path installs two APKs on the device,
`maestro-app.apk` and `maestro-server.apk` (built from `maestro-android`). Besides gRPC, Ktor, Kotlin,
Guava and Apache Commons Lang they contain AndroidX libraries and
[AndroidX Test](https://developer.android.com/testing) (UI Automator, Espresso, AndroidX JUnit;
Apache-2.0), [JUnit 4](https://github.com/junit-team/junit4) (EPL-1.0) with Hamcrest (BSD-3-Clause),
[AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) (Apache-2.0), kotlin-retry
(ISC) and [Google Play services Location](https://developers.google.com/android/guides/overview)
with its base, basement and tasks libraries (Android Software Development Kit License).

**iOS driver.** The iOS XCTest runner (`maestro-ios-xctest-runner`, prebuilt in `maestro-ios-driver`)
uses the Swift package [FlyingFox](https://github.com/swhitty/FlyingFox) 0.22.0 (MIT) and includes
code from [WebDriverAgent](https://github.com/facebookarchive/WebDriverAgent) (BSD-3-Clause). The CLI
bundles [AppleSimulatorUtils](https://github.com/wix/AppleSimulatorUtils) 0.9.10 (MIT). Their
notices are in [NOTICE](NOTICE) and [licenses/](licenses/).

**HTML pages.** The HTML test report (`--format html`) loads [Bootstrap](https://getbootstrap.com/)
5.3.3 from cdn.jsdelivr.net, and the AI report and the `login` page load the
[Tailwind CSS](https://tailwindcss.com/) Play CDN from cdn.tailwindcss.com, when they are opened in a
browser (both MIT). They are not bundled.

**Build and test only.** Not part of the CLI or the APKs: [Gradle](https://gradle.org/) and its
wrapper, the Android Gradle Plugin, the Kotlin Gradle plugin, detekt, the Protobuf Gradle plugin and
`protoc`, the gRPC Java code generator, Shadow, JReleaser and JaCoCo, and for tests
[JUnit 5](https://junit.org/junit5/), [MockK](https://mockk.io/), [Truth](https://truth.dev/),
[MockWebServer](https://github.com/square/okhttp/tree/master/mockwebserver) and
[WireMock](https://wiremock.org/) on [Eclipse Jetty](https://jetty.org/) 12.

### License notices

1. Although this repository is released under the Apache-2.0 license, its JavaScript engine for flows
   (the default for `runScript` and `evalScript`) uses the third party GraalJS project
   (org.graalvm.js:js, with org.graalvm.truffle:truffle-api, org.graalvm.regex:regex and
   org.graalvm.sdk:graal-sdk). The GraalJS project's licensing includes the UPL-1.0 license.
2. Although this repository is released under the Apache-2.0 license, its alternative JavaScript engine
   for flows (`jsEngine: rhino`) uses the third party Mozilla Rhino project. The Mozilla Rhino project's
   licensing includes the MPL-2.0 license.
3. Although this repository is released under the Apache-2.0 license, its on-device Android driver
   (`maestro-server.apk`) uses the third party JUnit 4 project. The JUnit 4 project's licensing includes
   the EPL-1.0 license.
4. Although this repository is released under the Apache-2.0 license, its on-device Android driver
   (`maestro-app.apk` and `maestro-server.apk`) uses the third party Google Play services Location
   library (com.google.android.gms:play-services-location, with play-services-base,
   play-services-basement and play-services-tasks). The Google Play services library's licensing
   includes the Android Software Development Kit License Agreement
   (https://developer.android.com/studio/terms).
5. Although this repository is released under the Apache-2.0 license, its gRPC client code (the CLI and
   `maestro-app.apk`) uses the third party javax.annotation-api project. The javax.annotation-api
   project's licensing includes the CDDL-1.1 and GPL-2.0-with-classpath-exception licenses.
6. Although this repository is released under the Apache-2.0 license, its test dependencies use the
   third party JUnit 5, Eclipse Jetty and Jakarta Servlet API projects. The licensing of these projects
   includes the EPL-2.0 and GPL-2.0-with-classpath-exception licenses.
7. Although this repository is released under the Apache-2.0 license, its build tooling (the Gradle
   plugins and tools that Gradle downloads at build time: the Android Gradle Plugin, the Kotlin
   compiler used by detekt, JReleaser and JaCoCo) uses third party projects whose licensing includes the
   Android Software Development Kit License Agreement, LGPL-2.1, EPL-1.0, EPL-2.0, MPL-1.1 and
   CDDL-1.1 licenses.

---

## License

Apache License 2.0 — see [LICENSE](LICENSE) and [NOTICE](NOTICE), which also lists the
third-party material in this repository (texts in [licenses/](licenses/)).

Maestro is a trademark of mobile.dev inc. This project is derived from the open-source
Maestro project and is not affiliated with, sponsored by or endorsed by mobile.dev inc.
