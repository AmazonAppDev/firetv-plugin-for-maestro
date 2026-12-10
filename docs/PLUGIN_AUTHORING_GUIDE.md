# Amazon Fire TV plugin for Maestro — Plugin authoring guide

## Prerequisites for Code Agents: Read Before Writing Code

Before implementing any plugin, you MUST read and load into context every source file listed below. Do NOT rely on the prose summaries or code snippets in this document alone — they are illustrative, not exhaustive. The source files are the source of truth.

### Local Source Preference

Read the source files from your local checkout of this repository — they are the source of truth. The paths below are relative to this `docs/` directory.

### Required Reading — Interfaces & SDK
- [`CommandPlugin.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/CommandPlugin.kt)
- [`PluginExecutionContext.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/PluginExecutionContext.kt)
- [`PluginParseContext.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/PluginParseContext.kt) — parse-time capabilities (selector parsing)
- [`Orchestration.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/Orchestration.kt) — run built-in commands, reuse Maestro's element matching
- [`PluginSDK.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/PluginSDK.kt)
- [`UiClientInterface.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/UiClientInterface.kt)
- [`ElementFilter.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/ElementFilter.kt)
- [`ElementAttribute.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/ElementAttribute.kt)
- [`TreeNodeExtensions.kt`](../maestro-plugin-sdk/src/main/kotlin/maestro/plugins/sdk/ui/TreeNodeExtensions.kt)
- [`AmazonKeyCode.kt`](../maestro-client/src/main/java/maestro/amazon/AmazonKeyCode.kt)
- [`Driver.kt`](../maestro-client/src/main/java/maestro/Driver.kt)

### Required Reading — Reference Implementation (Build & Structure)
A plugin package is a standard Gradle project. Its structure consists of:
- A `build.gradle.kts` — Kotlin/Java compilation and dependencies
- A `settings.gradle.kts` — project name and repository resolution
- A `src/main/resources/META-INF/services/maestro.plugins.CommandPlugin` — ServiceLoader registration

### Required Reading — Example Plugins
- [`AssertLogsPlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/assertlogs/AssertLogsPlugin.kt) — platform-specific handlers
- [`RecoverDevicePlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/recoverdevice/RecoverDevicePlugin.kt) — defaultHandler pattern
- [`NavigateToPlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/navigateto/NavigateToPlugin.kt) — takes an element selector: splits its own control keys from the selector, parses it with `context.parseSelector(...)`, matches with `orchestration.findElements(...)`, and reads state/geometry through `pluginsdk.ui`

**Do not proceed to implementation until all files above have been read and loaded into your working context.**

## Overview

This project adds a plugin system to Maestro: custom YAML commands are plugins, discovered at runtime via Java ServiceLoader, so adding a command needs no change to the CLI or the YAML parser. The plugin system (`maestro-plugins`, `maestro-plugin-sdk`) is part of this project, not of upstream Maestro. The [`PluginManager`](../maestro-plugins/src/main/kotlin/maestro/plugins/PluginManager.kt) routes unknown YAML keys to registered plugins and selects the appropriate platform handler based on the active driver.

Before writing a new plugin, check your existing plugin packages for commands that solve the same problem.

## Quick Start

A plugin package needs 4 things:
1. A **data class** for parsed command parameters
2. A **CommandPlugin** implementation (parsing + description)
3. **PlatformHandlers** for Android and/or Vega (execution logic)
4. A **ServiceLoader registration** file

## Step 1: Create Your Data Class

```kotlin
data class AssertActivityData(
    val expected: String,
    val timeout: Long = 5000,
)
```

## Step 2: Implement CommandPlugin

```kotlin
class AssertActivityPlugin : CommandPlugin<AssertActivityData> {

    override val commandName = "assertActivity"
    override val commandClass = AssertActivityData::class.java

    override val androidHandler = AndroidAssertActivityHandler()
    override val vegaHandler = VegaAssertActivityHandler()

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): AssertActivityData {
        return when (yamlContent) {
            is String -> AssertActivityData(expected = yamlContent)
            is Map<*, *> -> AssertActivityData(
                expected = yamlContent["expected"] as? String
                    ?: throw PluginValidationException("assertActivity", "'expected' is required"),
                timeout = (yamlContent["timeout"] as? Number)?.toLong() ?: 5000,
            )
            null -> throw PluginValidationException("assertActivity", "requires an activity name")
            else -> throw PluginValidationException("assertActivity", "Invalid format")
        }
    }

    override fun getDescription(data: AssertActivityData): String {
        return "Assert activity: ${data.expected}"
    }
}
```

**Key points:**
- `commandName` is the YAML key — must be unique across all plugins
- `parseCommand` receives raw YAML content (`String`, `Map`, or `null`) — parse and validate here
- `parseCommand` has a second overload taking a `PluginParseContext`. The framework always calls
  that one, and its default delegates to the two-argument version, so most plugins need only the
  latter. Override the context overload when your command accepts a Maestro **selector**: call
  `context.parseSelector(rawSelector)` to reuse the built-in selector parsing (`text`, `id`,
  `above`/`below`/`containsDescendants`, `focused`/`selected`, …) instead of hand-rolling it, and
  store the resulting `ElementSelector` on your data class
- `context` is **non-null** — no null check needed. Note the two-argument overload is still the
  abstract member, so you must implement it even when you override the context one. It has no
  context to parse a selector with, so make it fail rather than return a placeholder: a selector
  with all-null fields constrains nothing and would make an assertion pass without checking.

  ```kotlin
  override fun parseCommand(yamlContent: Any?, location: JsonLocation): MyData =
      throw PluginValidationException(
          commandName,
          "parseCommand(yamlContent, location) is not implemented for $commandName - " +
              "it requires a PluginParseContext. Use the overload that takes one.",
      )
  ```

  Do **not** implement it as `parseCommand(yamlContent, location, null)`: `context` is non-null so
  that will not compile, and even where it did it created infinite mutual recursion
  (`StackOverflowError`) if the context overload was ever removed, because the interface default
  delegates back into it.
- `getDescription` returns human-readable text shown in test output
- `evaluateScripts` has a default (returns data unchanged) — override only if your command accepts `${variable}` expressions

**Validation rules:**
- Always validate in `parseCommand`, never in `execute` — fail early with clear messages
- Always use `PluginValidationException` — not `IllegalArgumentException` or `RuntimeException`
- `PluginValidationException` includes the command name so the user knows which YAML line failed

```kotlin
// CORRECT
throw PluginValidationException("myCommand", "Missing required 'target' parameter")

// WRONG
throw RuntimeException("invalid params")
throw IllegalArgumentException("missing field")
```

## Step 3: Implement Platform Handlers

```kotlin
class AndroidAssertActivityHandler : PlatformHandler<AssertActivityData> {
    override fun execute(commandData: AssertActivityData, context: PluginExecutionContext): Boolean {
        val output = context.maestro.driver.shell("dumpsys window").trim()
        val regex = "mCurrentFocus=Window\\{[^}]+\\s+([^/]+)/([^}]+)\\}".toRegex()
        val current = regex.find(output)?.groupValues?.get(2)?.trim()

        if (current != commandData.expected) {
            throw MaestroException.AssertionFailure(
                "Expected activity '${commandData.expected}' but found '$current'",
                context.maestro.viewHierarchy().root,
                "Activity mismatch"
            )
        }
        return false  // no UI mutation
    }
}

class VegaAssertActivityHandler : PlatformHandler<AssertActivityData> {
    override fun execute(commandData: AssertActivityData, context: PluginExecutionContext): Boolean {
        // `vlcm list` prints one row per component: id, type, ..., state. Keep the visible interactive
        // (type I) ones, as the bundled plugin does (maestro-firetv-plugins: shared/ActivityUtils.kt).
        val visible = context.maestro.driver.shell("vlcm list").lines()
            .map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 5 && it[1] == "I" && it[4] == "VISIBLE" }
            .map { it[0] }
        if (commandData.expected !in visible) {
            throw MaestroException.AssertionFailure(
                "Expected activity '${commandData.expected}' but found '$visible'",
                context.maestro.viewHierarchy().root,
                "Activity mismatch"
            )
        }
        return false
    }
}
```

**Return value:**
- `true` — command caused UI mutations (triggers hierarchy re-evaluation)
- `false` — read-only operation (assertions, queries)

**Context provides:** `maestro` (device interaction), `jsEngine` (JS evaluation), `config`, `httpClient`, `screenshotsDir`, `insights`, `lookupTimeoutMs`, `pluginsdk`, `orchestration`.

### Using defaultHandler

For platform-agnostic commands that work on any platform via the Driver API:

```kotlin
override val defaultHandler = object : PlatformHandler<MyData> {
    override fun execute(commandData: MyData, context: PluginExecutionContext): Boolean {
        context.maestro.findElementWithTimeout(
            timeoutMs = context.lookupTimeoutMs,
            filter = { ... }
        )
        return false
    }
}
```

### Handler selection priority

1. Platform-specific handler (`androidHandler`, `vegaHandler`, `webHandler`, `iosHandler`)
2. `defaultHandler` (fallback)
3. Error if neither exists for the current platform

### Error handling in handlers

Use `MaestroException.AssertionFailure` for assertion failures:

```kotlin
throw MaestroException.AssertionFailure(
    message = "Expected '$expected' but found '$actual'",
    hierarchyRoot = context.maestro.viewHierarchy().root,
)
```

Don't swallow exceptions:

```kotlin
// WRONG — silent failure
try {
    context.maestro.driver.shell(cmd)
} catch (e: Exception) {
    logger.warn("Failed: ${e.message}")
}

// CORRECT — propagate or handle explicitly
val output = try {
    context.maestro.driver.shell(cmd)
} catch (e: IOException) {
    throw RuntimeException("Shell command '$cmd' failed: ${e.message}", e)
}
```

Use timeouts from context:

```kotlin
// CORRECT — respects the flow's configured timeout
val timeout = context.lookupTimeoutMs

// WRONG — hardcoded
val timeout = 17000L
```

### Shell command guidelines

Acceptable uses of `driver.shell()`:
- Querying device state (`getprop`, `dumpsys`, `pm list`)
- Device-level operations with no Driver API equivalent (`vpm list packages`, `vdcm get`). Stop apps with `stopApp` /
  `killApp`, not through the shell. The shell is unprivileged: on Vega user builds there is no `reboot` (use
  `VegaDriver.reboot()`, i.e. `vda reboot`), `systemctl` or real `journalctl`
- Reading system properties for conditional logic

Always trim output:

```kotlin
val output = context.maestro.driver.shell("getprop ro.build.version.sdk").trim()
```

Use `grep -w` for exact word matching:

```kotlin
// WRONG — matches "NOT_VISIBLE" too
context.maestro.driver.shell("dumpsys window | grep VISIBLE")

// CORRECT
context.maestro.driver.shell("dumpsys window | grep -w VISIBLE")
```

## Step 4: Register via ServiceLoader

Create `src/main/resources/META-INF/services/maestro.plugins.CommandPlugin`:

```
maestro.plugins.firetv.assertactivity.AssertActivityPlugin
```

One fully-qualified class name per line. Multiple plugins can be registered in the same file. The line above is
from the bundled Fire TV commands' file
([`META-INF/services/maestro.plugins.CommandPlugin`](../maestro-firetv-plugins/src/main/resources/META-INF/services/maestro.plugins.CommandPlugin));
a custom plugin lists its own classes, in its own package.

Without this registration, the plugin is silently not loaded.

## Step 5: Build Configuration

A plugin package is a standard Gradle project. The key build files are:

| File | Purpose |
|------|---------|
| `build.gradle.kts` | Kotlin/Java compilation and dependencies |
| `settings.gradle.kts` | Project name and repository resolution |
| `gradlew`, `gradle/wrapper/` | Gradle wrapper (this repository builds with Gradle 8.14) |
| `gradle.properties` | `kotlin.stdlib.default.dependency=false` |
| `src/main/resources/META-INF/services/maestro.plugins.CommandPlugin` | ServiceLoader registration |

The Maestro interface JARs (`maestro-plugins`, `maestro-plugin-sdk`, `maestro-client`, etc.) must be available to the plugin at compile time. Build the CLI from this repository first with `./installLocally.sh`, then reference the resulting JARs in `~/.maestro/lib/` with `compileOnly`. Gradle does not expand `~`, so build the path from the `user.home` system property:

```kotlin
// build.gradle.kts
dependencies {
    // Provided at runtime by the CLI, which loads every JAR in ~/.maestro/lib
    compileOnly(fileTree("${System.getProperty("user.home")}/.maestro/lib") { include("*.jar") })
}
```

**Critical Constraints:**
- **Java/Kotlin target:** 17
- Build Maestro (`./installLocally.sh`) before building the plugin so the interface JARs exist.

## YAML Usage

String form (no parameters):
```yaml
- factoryReset
```

Object form with options:
```yaml
- assertActivity:
    expected: com.amazon.tv.launcher.ui.HomeActivity
    timeout: 10000
```

With framework metadata (handled automatically — stripped before reaching your plugin):
```yaml
- assertActivity:
    expected: com.amazon.tv.launcher.ui.HomeActivity
    optional: true
    label: "Verify home screen loaded"
```

## Naming Conventions

| What | Convention | Example |
|------|-----------|---------|
| Command name | camelCase, verb-first | `navigateTo`, `assertActivity` |
| Data class | Match plugin + `Data` suffix | `NavigateToData` |
| Plugin class | Match command + `Plugin` suffix | `NavigateToPlugin` |
| Package | Feature-based subdirectory | `maestro.plugins.firetv.navigateto` (bundled commands; use your own package for a custom plugin) |

## Interface Reference

> Source: [`CommandPlugin.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/CommandPlugin.kt)

```kotlin
interface CommandPlugin<T : Any> {
    val commandName: String                                         // YAML key name
    val commandClass: Class<T>                                      // Type token
    fun parseCommand(yamlContent: Any?, location: JsonLocation): T  // Parse + validate
    // Same, plus parse-time capabilities. The framework calls THIS one; its default delegates to
    // the overload above. Override it instead when you need `context` — e.g. to parse a Maestro
    // selector via context.parseSelector(...). `context` is non-null.
    fun parseCommand(yamlContent: Any?, location: JsonLocation, context: PluginParseContext): T
    fun getDescription(commandData: T): String                      // Test output text
    val androidHandler: PlatformHandler<T>?                         // Android/FireOS
    val vegaHandler: PlatformHandler<T>?                            // Vega
    val webHandler: PlatformHandler<T>?                             // Web
    val iosHandler: PlatformHandler<T>?                             // iOS
    val defaultHandler: PlatformHandler<T>?                         // Fallback
    fun evaluateScripts(commandData: T, jsEngine: JsEngine): T = commandData
}

interface PlatformHandler<T> {
    fun execute(commandData: T, context: PluginExecutionContext): Boolean
}
```

**PluginExecutionContext** fields ([source](../maestro-plugins/src/main/kotlin/maestro/plugins/PluginExecutionContext.kt)):

| Field | Type | Purpose |
|-------|------|---------|
| `maestro` | `Maestro` | Device interaction (driver, viewHierarchy, findElement) |
| `jsEngine` | `JsEngine` | JavaScript evaluation and variable management |
| `config` | `MaestroConfig?` | Flow configuration (appId, tags, env) |
| `httpClient` | `OkHttpClient?` | Network requests |
| `screenshotsDir` | `Path?` | Screenshot storage directory |
| `insights` | `Insights` | Status reporting during execution |
| `lookupTimeoutMs` | `Long` | Element lookup timeout (use this, don't hardcode) |
| `pluginsdk` | `PluginSDK` | High-level SDK modules (prefer over raw Driver) |
| `orchestration` | `Orchestration` | Delegate to Maestro's built-in commands via `executeBuiltIn(command)`, or reuse Maestro's element matching via `findElements(selector, hierarchy?)` — returns **all** matches against a supplied snapshot, empty list instead of throwing (see [`Orchestration.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/Orchestration.kt)) |

## Plugin SDK & APIs

Access via `context.pluginsdk.ui`. **Priority Rule:** SDK methods > TreeNode methods/extensions > raw Driver calls.

> Source: [`PluginSDK.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/PluginSDK.kt)

### UiClientInterface Methods

| Method | Purpose |
|--------|---------|
| `getElements(filter, parentNode?)` | Find elements matching filter |
| `waitForElements(filter, timeoutMs?, pollIntervalMs?, isExpected?)` | Wait for elements to appear/disappear |
| `isElementPresent(filter, parentNode?)` | Check existence (Boolean) |
| `getSelectedElements(parentNode?)` | Get focused elements |
| `getClickableElements(parentNode?)` | Get clickable elements |

> Source: [`UiClientInterface.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/UiClientInterface.kt)

### ElementFilter

Fields: `text`, `id`, `className`, `contentDescription`, `focused`, `selected`, `clickable`, `enabled`, `useRegex` (false), `ignoreCase` (true), `containsAll` (true = AND logic).

> Source: [`ElementFilter.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/ElementFilter.kt)

### TreeNode Extensions

Extension functions — require an explicit import at the call site:

```kotlin
import maestro.plugins.sdk.ui.getText
import maestro.plugins.sdk.ui.isSelected
import maestro.plugins.sdk.ui.getBounds

node.getText(checkChildren: Boolean = false): List<String>
node.isSelected(checkChildren: Boolean = false): Boolean
node.getBounds(): Bounds?   // element geometry in raw device pixels, or null if unparseable
```

`getBounds()` returns null (rather than throwing) when a node carries no parseable `bounds`
attribute, so a plugin walking a hierarchy can skip such a node without guarding every one.

The extension lives in `maestro-plugin-sdk`. Plugins that depend only on `maestro-plugins`
(and so can't import the extension) reach the same parsing through the SDK:
`context.pluginsdk.ui.getBounds(node)` — the `UiClient` implementation delegates to this extension.

> Source: [`TreeNodeExtensions.kt`](../maestro-plugin-sdk/src/main/kotlin/maestro/plugins/sdk/ui/TreeNodeExtensions.kt)

### ElementAttribute

Standardizes the hierarchy attribute-name strings so plugins read attributes through the enum
instead of hardcoding keys like `"selected"` or `"text"`. Mirrors the attribute keys the drivers
write into `TreeNode.attributes`: boolean states (`SELECTED`, `FOCUSED`, `FOCUSABLE`, `CLICKABLE`,
`ENABLED`, `CHECKED`, `SCROLLABLE`), string attributes (`TEXT`, `ACCESSIBILITY_TEXT`, `HINT_TEXT`,
`RESOURCE_ID`, `CLASS_NAME`, `IMPORTANT_FOR_ACCESSIBILITY`, `ERROR`), and `BOUNDS` (the raw geometry
string — use `getBounds()` for a parsed value). All supported platforms normalize their
accessibility label to `accessibilityText`, so `ACCESSIBILITY_TEXT` (not `content-desc`) is the key.

```kotlin
import maestro.plugins.sdk.ui.ElementAttribute

// Read an attribute by its standardized key:
val isSelected = node.attributes[ElementAttribute.SELECTED.attribute] == "true"   // boolean state
val text = node.attributes[ElementAttribute.TEXT.attribute]                       // string value, or null
// Boolean states are also typed TreeNode fields: node.selected, node.focused, …

// Resolve a state name from YAML (case-insensitive); null on an unknown name:
val attr = ElementAttribute.getByName(userState)
```

`node.attributes[attr.attribute]` returns the raw attribute value, or null when the node does not
carry it — `"true"`/`"false"` for a boolean state, the text for a string attribute.

> Source: [`ElementAttribute.kt`](../maestro-plugins/src/main/kotlin/maestro/plugins/sdk/ui/ElementAttribute.kt)

### SDK Usage Example

```kotlin
val ui = context.pluginsdk.ui
val elements = ui.getElements(ElementFilter(text = "Settings"))
val found = ui.waitForElements(ElementFilter(id = "btn"), timeoutMs = 10000)
found.firstOrNull()?.getText(checkChildren = true)
```

## AmazonKeyCode Reference

> Source: [`AmazonKeyCode.kt`](../maestro-client/src/main/java/maestro/amazon/AmazonKeyCode.kt)

### `getByName(name: String): AmazonKeyCode?`

Resolves a string to an enum value. Normalization: case-insensitive, space-to-underscore, `REMOTE_DPAD_` → `REMOTE_`.

### Recommended Pattern

Store raw string in `parseCommand`, resolve in `execute`:

```kotlin
// In parseCommand
data class PressKeyData(val key: String)

// In execute
val keyCode = AmazonKeyCode.getByName(commandData.key)
    ?: throw RuntimeException("Unknown key: '${commandData.key}'")
context.maestro.driver.pressKey(keyCode)
```

### Common Key Categories

| Category | YAML Name | Enum |
|----------|-----------|------|
| Navigation | `Remote Dpad Up/Down/Left/Right/Center` | `REMOTE_UP/DOWN/LEFT/RIGHT/CENTER` |
| System | `Home`, `Back`, `Remote Menu`, `Enter`, `Escape`, `Tab` | `HOME`, `BACK`, `REMOTE_MENU`, `ENTER`, `ESCAPE`, `TAB` |
| Media | `Remote Play Pause/Stop/Next/Previous/Rewind/Fast Forward` | `REMOTE_PLAY_PAUSE/STOP/NEXT/PREVIOUS/REWIND/FAST_FORWARD` |
| Hardware | `Volume Up/Down`, `Power`, `Lock` | `VOLUME_UP/DOWN`, `POWER`, `LOCK` |

## Driver API Quick Reference

Low-level device interaction. **Prefer SDK when possible.**

> Source: [`Driver.kt`](../maestro-client/src/main/java/maestro/Driver.kt)

**Driver methods** (`context.maestro.driver`): `pressKey`, `contentDescriptor`, `inputText`, `launchApp`, `stopApp`, `shell` (runs as the unprivileged shell user — production devices are never rooted, so do not rely on root in plugins)

**Maestro methods** (`context.maestro`): `viewHierarchy()`, `waitForAppToSettle()`

**Notes:** Always trim `shell()` output. Driver is low-level — prefer `context.pluginsdk.ui` for UI queries.

## Anti-Patterns

| Anti-Pattern | Why it's bad | Do instead |
|-------------|--------------|------------|
| `Thread.sleep(N)` | Wastes time, still flaky | Use `MaestroTimer.withTimeout` or poll |
| Hardcoded package names | Breaks across FOS versions | Accept as parameter |
| Swallowing exceptions | Masks real failures | Throw or handle explicitly |
| Shell for navigation | Bypasses retry/wait logic | Use `driver.pressKey()` or navigation plugins |
| Single handler for all platforms | Breaks when behavior differs | Provide per-platform handlers |
| Returning wrong boolean | Stale hierarchy or unnecessary re-eval | `true` = UI changed, `false` = read-only |
| No ServiceLoader registration | Plugin silently not loaded | Always register in META-INF/services |
| Hardcoded English text | Breaks in JP/EU/IN | Use resource IDs or parameterize |
| `evalScript` for complex logic | Hard to debug | Move logic into plugin Kotlin code |
| Not reusing existing plugins | Duplicated effort | Check your existing plugin packages first |
| Validating in `execute` | Late error, bad UX | Validate in `parseCommand` |
| Generic exceptions | Missing command context | Use `PluginValidationException` |

### Compilation-Breaking Signatures

| ❌ Wrong | ✅ Correct |
|----------|-----------|
| `parseCommand(yaml: Map<String, Any?>): T` | `parseCommand(yamlContent: Any?, location: JsonLocation): T` |
| `parseCommand(..., context: PluginParseContext?): T` | `parseCommand(..., context: PluginParseContext): T` — non-null; a nullable param no longer matches the interface, so it silently stops being an override (`'parseCommand' overrides nothing`) |
| Omitting the two-argument `parseCommand` when you override the context one | Implement both — the two-argument overload is the abstract member (`ABSTRACT_MEMBER_NOT_IMPLEMENTED` otherwise) |
| `execute(command: T, driver: Driver, maestro: Maestro)` | `execute(commandData: T, context: PluginExecutionContext): Boolean` |
| `commandClass = MyData::class` | `commandClass = MyData::class.java` |
| `toMaestroCommand(...)` | *(does not exist)* |
| `getPlatformHandlers()` | *(does not exist — use handler properties)* |

### Build Anti-Patterns

| ❌ Wrong | ✅ Correct |
|----------|-----------|
| Maestro JARs from a Maven repository (`implementation("…:maestro-client:…")`) — no repository publishes this project's JARs, and upstream Maestro's have no plugin interfaces | `compileOnly(fileTree("${System.getProperty("user.home")}/.maestro/lib") { include("*.jar") })` — compile against the locally built JARs, which the CLI provides at runtime |

### Behavioral Anti-Patterns

| ❌ Wrong | ✅ Correct |
|----------|-----------|
| `Thread.sleep(5000)` | `MaestroTimer.retryUntilTrue(timeoutMs, intervalMs) { ... }` |
| Hardcoded timeout (`17000L`) | `context.lookupTimeoutMs` |
| `catch (e: Exception) { log(e) }` | Propagate or rethrow with context |
| `return false` on failure | `throw MaestroException.AssertionFailure(...)` |
| `data class MyData(val label: String, ...)` | Omit `label`/`optional` — framework-managed |

### Correct Import Paths

```kotlin
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.ui.ElementFilter
import maestro.plugins.sdk.ui.ElementAttribute
import maestro.plugins.sdk.ui.getText
import maestro.plugins.sdk.ui.isSelected
import maestro.plugins.sdk.ui.getBounds
import maestro.amazon.AmazonKeyCode
import com.fasterxml.jackson.core.JsonLocation
import maestro.MaestroException
```

**Wrong imports to avoid:** `maestro.sdk.ui.*`, `maestro.plugins.ui.*`, `maestro.KeyCode`

## Troubleshooting

| Error | Cause | Resolution |
|-------|-------|------------|
| `Invalid Command 'myCommand'` | JAR not on classpath | Copy JAR to `~/.maestro/lib/`; verify ServiceLoader file |
| `NoSuchMethodError` at runtime | Stale JARs in `lib/` | Delete `lib/*.jar`, rebuild this repository (`./installLocally.sh`), rebuild plugin |
| `'execute' overrides nothing` | Interface changed | Pull the latest version of this repository, rebuild, check signature |
| `No JARs found` | The framework is not built | Run `./installLocally.sh` in this repository first |

### Debugging

```bash
maestro test --debug-output ./debug your-flow.yaml
```

Check for `Registered plugin: 'myCommand'` in `maestro.log` under `./debug` (or on the console with `maestro --verbose test …`). If missing, the JAR is not loaded or ServiceLoader file is wrong.

## Code Examples

The patterns shown throughout this guide are the primary reference for working plugins:

- **Platform-agnostic:** [`RecoverDevicePlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/recoverdevice/RecoverDevicePlugin.kt) — single `defaultHandler`
- **Selector-based:** [`NavigateToPlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/navigateto/NavigateToPlugin.kt) — `PluginParseContext.parseSelector`, `Orchestration.findElements`, and a platform-agnostic engine injected with lambdas so it is unit-testable without a device
- **Platform-specific:** [`AssertLogsPlugin.kt`](../maestro-firetv-plugins/src/main/kotlin/maestro/plugins/firetv/assertlogs/AssertLogsPlugin.kt) — separate Android/Vega handlers
- **ServiceLoader:** [`META-INF/services/maestro.plugins.CommandPlugin`](../maestro-firetv-plugins/src/main/resources/META-INF/services/maestro.plugins.CommandPlugin)

## Local Development

1. Build and install the CLI from this repository: `./installLocally.sh`
2. Build your plugin (`./gradlew build`) and copy its JAR into `~/.maestro/lib/`
3. Run tests: `maestro test your-flow.yaml`
