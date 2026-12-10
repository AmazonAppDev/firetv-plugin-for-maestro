# Amazon Fire TV plugin for Maestro — Architecture

## Table of Contents

1. [Overview](#overview)
2. [High-Level Design](#high-level-design)
3. [Module Structure](#module-structure)
4. [Low-Level Design](#low-level-design)
5. [Data Flow](#data-flow)
6. [Plugin System](#plugin-system)
7. [Platform Drivers](#platform-drivers)
8. [AI Integration](#ai-integration)
9. [YAML Command Parsing](#yaml-command-parsing)
10. [Build & Deployment](#build--deployment)
11. [Platform Support Matrix](#platform-support-matrix)

---

## Overview

This document describes the design of Amazon Fire TV plugin for Maestro. [Maestro](https://maestro.dev), created by mobile.dev, is a cross-platform mobile/web UI testing framework that runs test flows written in YAML against Android, iOS and Web, with JavaScript expression evaluation and a modular driver system. This project adds Fire TV support to it: a driver for Vega OS devices (`VegaDriver`), a driver for Fire OS devices (`FireOSDriver`), a plugin system (`maestro-plugins`, `maestro-plugin-sdk`) and the bundled Fire TV commands (`maestro-firetv-plugins`). The YAML flow format, Orchestra and the rest of the CLI come from Maestro 2.4.0. Maestro's AI commands are not available in this distribution (see [AI Integration](#ai-integration)), and its MCP server is excluded from the build.

**Key Design Principles:**
- Platform abstraction via a unified `Driver` interface
- Declarative YAML-based test authoring
- Extensibility through plugins (ServiceLoader-based discovery)
- Multi-layer architecture separating concerns (CLI → Orchestra → Client → Driver)

---

## High-Level Design

### System Context Diagram

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           USER / CI SYSTEM                              │
│                                                                         │
│   YAML Flow Files          CLI Commands          AI agents              │
└────────┬───────────────────────┬──────────────────────┬─────────────────┘
         │                       │                      │
         ▼                       ▼                      ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                          MAESTRO CLI (maestro-cli)                      │
│                                                                         │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌─────────┐    │
│  │  Test    │  │  Record  │  │Hierarchy │  │  Cloud   │  │  Query  │    │
│  │  Command │  │  Command │  │  Command │  │  Command │  │  Command│    │
│  └────┬─────┘  └────┬─────┘  └────┬─────┘  └────┬─────┘  └────┬────┘    │
└───────┼──────────────┼─────────────┼─────────────┼──────────────┼───────┘
        │              │             │             │              │
        ▼              ▼             ▼             ▼              ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                     ORCHESTRA (maestro-orchestra)                       │
│                                                                         │
│  ┌───────────────┐  ┌────────────────┐  ┌───────────────────────────┐   │
│  │ YAML Parser   │  │  JS Engine     │  │  Command Dispatcher       │   │
│  │ (Flow Reader) │  │  (Graal/Rhino) │  │  (execute each command)   │   │
│  └───────┬───────┘  └───────┬────────┘  └────────────┬──────────────┘   │
│          │                   │                        │                 │
│  ┌───────┴───────────────────┴────────────────────────┴──────────────┐  │
│  │                    Orchestra.runFlow()                            │  │
│  │  ┌─────────┐  ┌──────────────┐  ┌────────────┐  ┌─────────────┐   │  │
│  │  │ Plugins │  │  Assertions  │  │  Control   │  │  Callbacks  │   │  │
│  │  │ Manager │  │  (AI + Std)  │  │  Flow      │  │  (Listener) │   │  │
│  │  └─────────┘  └──────────────┘  └────────────┘  └─────────────┘   │  │
│  └───────────────────────────────────────────────────────────────────┘  │
└─────────────────────────────────┬───────────────────────────────────────┘
                                  │
                                  ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                       CLIENT (maestro-client)                           │
│                                                                         │
│  ┌──────────────────────────────────────────────────────────────────┐   │
│  │                    Maestro (High-Level API)                      │   │
│  │     Smart tap with retry │ Wait for UI settle │ Grid-based swipe │   │
│  └────────────────────────────────────┬─────────────────────────────┘   │
│                                       │                                 │
│  ┌────────────────────────────────────┴─────────────────────────────┐   │
│  │                    Driver Interface                              │   │
│  │   deviceInfo() │ tap() │ swipe() │ inputText() │ screenshot()    │   │
│  └──────┬──────────────┬──────────────┬──────────────┬──────────────┘   │
└─────────┼──────────────┼──────────────┼──────────────┼──────────────────┘
          │              │              │              │
          ▼              ▼              ▼              ▼
┌────────────┐  ┌────────────┐  ┌────────────┐  ┌────────────┐  ┌────────────┐
│  Android   │  │    iOS     │  │    Web     │  │  FireOS    │  │   Vega     │
│  Driver    │  │   Driver   │  │   Driver   │  │  Driver    │  │   Driver   │
│            │  │            │  │            │  │            │  │            │
│  (gRPC)    │  │ (XCTest)   │  │   (CDP)    │  │(delegates  │  │  (VDA +    │
│            │  │            │  │            │  │ to Android │  │  JsonRPC)  │
│            │  │            │  │            │  │ + Shell)   │  │            │
└─────┬──────┘  └─────┬──────┘  └─────┬──────┘  └─────┬──────┘  └─────┬──────┘
      │                │               │               │               │
      ▼                ▼               ▼               ▼               ▼
┌────────────┐  ┌────────────┐  ┌────────────┐  ┌────────────┐  ┌────────────┐
│  Android   │  │    iOS     │  │  Chrome    │  │  Fire TV   │  │   Vega     │
│  Device    │  │  Simulator │  │  Browser   │  │  Device    │  │  Device    │
│ (ADB+APK)  │  │ /Physical  │  │            │  │ (ADB+APK)  │  │  (VDA)     │
└────────────┘  └────────────┘  └────────────┘  └────────────┘  └────────────┘
```

### Layered Architecture

```
┌─────────────────────────────────────────────────────────┐
│  Layer 1: PRESENTATION                                  │
│  ┌─────────────┐ ┌──────────────┐ ┌─────────────────┐   │
│  │  CLI (Test, │ │ Maestro      │ │  Cloud API      │   │
│  │  Record...) │ │ Studio       │ │  Integration    │   │
│  └─────────────┘ └──────────────┘ └─────────────────┘   │
├─────────────────────────────────────────────────────────┤
│  Layer 2: ORCHESTRATION                                 │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Orchestra (command execution, flow control,     │   │
│  │  JS evaluation, plugin dispatch, callbacks)      │   │
│  └──────────────────────────────────────────────────┘   │
├─────────────────────────────────────────────────────────┤
│  Layer 3: MODELS                                        │
│  ┌──────────────────────────────────────────────────┐   │
│  │  MaestroCommand, ElementSelector, MaestroConfig, │   │
│  │  SwipeDirection, KeyCode, Platform enums         │   │
│  └──────────────────────────────────────────────────┘   │
├─────────────────────────────────────────────────────────┤
│  Layer 4: CLIENT / ABSTRACTION                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Maestro class (smart retries, wait logic)       │   │
│  │  Driver interface (platform-agnostic contract)   │   │
│  └──────────────────────────────────────────────────┘   │
├──────────────────────────────────────────────────────────────────┤
│  Layer 5: PLATFORM DRIVERS                                       │
│  ┌────────┐ ┌───────┐ ┌───────┐ ┌────────┐ ┌───────┐             │
│  │Android │ │  iOS  │ │  Web  │ │ FireOS │ │ Vega  │             │
│  │Driver  │ │Driver │ │Driver │ │ Driver │ │Driver │             │
│  └────────┘ └───────┘ └───────┘ └────────┘ └───────┘             │
├──────────────────────────────────────────────────────────────────┤
│  Layer 6: TRANSPORT / PROTOCOL                                   │
│  ┌────────┐ ┌───────┐ ┌───────┐ ┌────────┐ ┌───────┐             │
│  │ gRPC/  │ │XCTest │ │  CDP  │ │gRPC +  │ │ VDA + │             │
│  │ ADB    │ │/dvctl │ │  WS   │ │ADB Shl │ │JsonRPC│             │
│  └────────┘ └───────┘ └───────┘ └────────┘ └───────┘             │
└──────────────────────────────────────────────────────────────────┘
```

---

## Module Structure

### Gradle Module Dependency Graph

```
                            settings.gradle.kts
                                    │
          ┌─────────────────────────┼──────────────────────┐
          │                         │                      │
          ▼                         ▼                       ▼
    maestro-cli              maestro-android          maestro-test
          │                  (driver APK)
          │
          ├──────────────────────────────────────────────┐
          │                                              │
          ▼                                              ▼
    maestro-orchestra                              maestro-ios
          │                                        maestro-ios-driver
          ├─────────────────────┐
          │                     │
          ▼                     ▼
    maestro-client        maestro-plugins ◀── maestro-plugin-sdk
          │                     │
          │                     ▼
          │              maestro-orchestra-models
          │                     │
          ├─────────────────────┘
          │
          ├──── maestro-web        (no project deps)
          ├──── maestro-ios
          ├──── maestro-ios-driver
          └──── maestro-utils

    maestro-proto              (standalone, no project deps)
    maestro-ai                 (standalone, no project deps)
    maestro-android            (standalone APK, bundled as resource)
    maestro-firetv-plugins     (Fire TV commands; compileOnly against maestro-client,
                                maestro-orchestra, maestro-plugins, maestro-utils;
                                bundled into maestro-cli)
```

### Module Descriptions

| Module | Purpose | Key Artifacts |
|--------|---------|---------------|
| `maestro-cli` | Entry point, CLI commands (PicoCLI). The MCP server (`maestro/cli/mcp`) is excluded from the build — see the `MCP-DISABLED` markers | TestCommand, RecordCommand, StudioCommand, DownloadSamplesCommand, CloudCommand, QueryCommand, DriverCommand |
| `maestro-orchestra` | Command execution engine, flow control | Orchestra.kt, YamlCommandReader |
| `maestro-orchestra-models` | Command/config data models | MaestroCommand, ElementSelector, MaestroConfig |
| `maestro-client` | High-level API + Driver abstraction | Maestro.kt, Driver.kt, UiElement |
| `maestro-android` | Android APK (gRPC server on device) | MaestroDriverService |
| `maestro-ios` | iOS device implementations | XCTestIOSDevice, DeviceControlIOSDevice, LocalIOSDevice |
| `maestro-ios-driver` | iOS driver utilities | IOSDevice (interface), LocalSimulatorUtils, AXElement |
| `maestro-web` | Web automation support | CdpClient, ChromeSeleniumFactory, WebScreenRecorder |
| `maestro-proto` | Protocol Buffer definitions | maestro_android.proto |
| `maestro-plugins` | Plugin interfaces & discovery | PluginManager, CommandPlugin, PlatformHandler, PluginExecutionContext, PluginSDK (interface), WebContentConfigParser |
| `maestro-plugin-sdk` | Plugin SDK implementation | MaestroPluginSDK, UiClient |
| `maestro-firetv-plugins` | The bundled Fire TV commands (`maestro.plugins.firetv.*`), registered through `META-INF/services/maestro.plugins.CommandPlugin` | NavigateToPlugin, PressKeyPlugin, AssertLogsPlugin, ConfigureWebContentPlugin |
| `maestro-ai` | AI command engine interfaces. The OpenAI and Claude clients are excluded from the build (`THIRD-PARTY-GENAI-DISABLED` in `maestro-ai/build.gradle.kts`), and the CLI gives Orchestra no engine, so the AI commands are unavailable | AIPredictionEngine, CloudAIPredictionEngine |
| `maestro-utils` | Shared utilities | MaestroTimer, Insights, SocketUtils, HttpClient |
| `maestro-test` | Test infrastructure | Test helpers and fixtures |

---

## Low-Level Design

### Core Interfaces

#### Driver Interface (maestro-client)

```
┌──────────────────────────────────────────────────────────────────┐
│                         <<interface>>                            │
│                            Driver                                │
├──────────────────────────────────────────────────────────────────┤
│ + name(): String                                                 │
│ + open() / close()                                               │
│ + isShutdown(): Boolean                                          │
├──────────────────────────────────────────────────────────────────┤
│ DEVICE OPERATIONS                                                │
│ + deviceInfo(): DeviceInfo                                       │
│ + launchApp(appId, launchArguments: Map<String, Any>)            │
│ + stopApp(appId)                                                 │
│ + killApp(appId)                                                 │
│ + clearAppState(appId)                                           │
│ + clearKeychain()                                                │
│ + capabilities(): List<Capability>                               │
│ + addMedia(mediaFiles: List<File>)                               │
├──────────────────────────────────────────────────────────────────┤
│ INTERACTIONS                                                     │
│ + tap(point) / longPress(point)                                  │
│ + pressKey(code: KeyCode)                                        │
│ + swipe(start: Point, end: Point, durationMs: Long)              │
│ + swipe(swipeDirection: SwipeDirection, durationMs: Long)         │
│ + swipe(elementPoint: Point, direction: SwipeDirection, ...)      │
│ + scrollVertical()                                               │
│ + inputText(text) / eraseText(charactersToErase: Int)            │
│ + hideKeyboard()                                                 │
│ + isKeyboardVisible(): Boolean                                   │
│ + backPress()                                                    │
│ + openLink(link, appId?, autoVerify, browser)                    │
├──────────────────────────────────────────────────────────────────┤
│ VIEWS & INSPECTION                                               │
│ + contentDescriptor(excludeKeyboardElements): TreeNode           │
│ + takeScreenshot(out: Sink, compressed: Boolean)                 │
│ + startScreenRecording(out: Sink): ScreenRecording               │
│ + waitUntilScreenIsStatic(timeoutMs: Long): Boolean              │
│ + waitForAppToSettle(initialHierarchy?, appId?, timeoutMs?)      │
│ + isUnicodeInputSupported(): Boolean                             │
├──────────────────────────────────────────────────────────────────┤
│ ENVIRONMENT                                                      │
│ + setLocation(latitude, longitude)                               │
│ + setPermissions(appId, permissions)                             │
│ + setOrientation(orientation: DeviceOrientation)                 │
│ + isAirplaneModeEnabled(): Boolean                               │
│ + setAirplaneMode(enabled: Boolean)                              │
│ + setProxy(host: String, port: Int)                              │
│ + resetProxy()                                                   │
├──────────────────────────────────────────────────────────────────┤
│ SHELL & FILES (FireOS / Vega only)                               │
│ + shell(cmd: String, expectResponse: Boolean = true): String     │
│ + pullFile(remotePath: String, localPath: String): Boolean        │
│ + pushFile(files: List<File>, destPath: String)                   │
│ + rootDevice(): Boolean                                          │
│ + reconnect(timeoutMs: Long = 30_000L)                           │
│ + pressKey(key: AmazonKeyCode, longPress: Boolean = false)       │
├──────────────────────────────────────────────────────────────────┤
│ ADVANCED                                                         │
│ + setAndroidChromeDevToolsEnabled(enabled: Boolean)              │
│ + queryOnDeviceElements(query: OnDeviceElementQuery): List<Node> │
│ + osVersion: String?   (Fire TV only)                            │
└──────────────────────────────────────────────────────────────────┘
           ▲            ▲            ▲            ▲
           │            │            │            │
    ┌──────┘     ┌──────┘     ┌──────┘     ┌──────┘
    │            │            │            │
┌───┴────┐  ┌───┴────┐  ┌───┴────┐  ┌───┴────┐  ┌───┴────┐
│Android │  │  iOS   │  │  Web   │  │ FireOS │  │  Vega  │
│Driver  │  │ Driver │  │ Driver │  │ Driver │  │ Driver │
└────────┘  └────────┘  └────────┘  └────────┘  └────────┘
```

#### Maestro Class (High-Level Wrapper)

```
┌──────────────────────────────────────────────────────────────┐
│                         Maestro                               │
├──────────────────────────────────────────────────────────────┤
│ + driver: Driver                                             │
│ + cachedDeviceInfo: DeviceInfo  (lazy)                       │
├──────────────────────────────────────────────────────────────┤
│ SMART OPERATIONS (adds retry, wait, intelligence)            │
│ + tap(element, initialHierarchy, retryIfNoChange,            │
│       waitUntilVisible, longPress, appId?, tapRepeat?,       │
│       waitToSettleTimeoutMs?)                                 │
│ + tap(x: Int, y: Int, retryIfNoChange, longPress,            │
│       tapRepeat?, waitToSettleTimeoutMs?)                     │
│ + swipe(direction?, startPoint?, endPoint?, startRelative?,  │
│       endRelative?, duration, waitToSettleTimeoutMs?)         │
│ + swipe(direction, uiElement, durationMs, waitToSettleMs?)   │
│ + swipeFromCenter(direction, durationMs, waitToSettleMs?)    │
│ + inputText(text)                                            │
│ + findElementWithTimeout(timeoutMs, filter, viewHierarchy?)  │
│       → FindElementResult?                                   │
│ + viewHierarchy(excludeKeyboardElements): ViewHierarchy      │
├──────────────────────────────────────────────────────────────┤
│ WAIT LOGIC                                                   │
│ + waitForAppToSettle(initialHierarchy?, appId?,              │
│       waitToSettleTimeoutMs?): ViewHierarchy?                │
│ + waitForAnimationToEnd(timeout?: Long)                      │
├──────────────────────────────────────────────────────────────┤
│ FACTORY METHODS (companion object)                           │
│ + android(driver, openDriver = true): Maestro                │
│ + ios(driver, openDriver = true): Maestro                    │
│ + web(isStudio, isHeadless, screenSize?): Maestro            │
└──────────────────────────────────────────────────────────────┘
```

#### Orchestra Command Execution

```
┌─────────────────────────────────────────────────────────────────┐
│                         Orchestra                                │
├─────────────────────────────────────────────────────────────────┤
│ - maestro: Maestro                                              │
│ - jsEngine: JsEngine  (lateinit, created via jsEngineFactory)   │
│ - onCommandStart: (Int, MaestroCommand) → Unit                  │
│ - onCommandComplete: (Int, MaestroCommand) → Unit               │
│ - onCommandFailed: (Int, MaestroCommand, Throwable) → ErrorResolution │
│ - onCommandWarned: (Int, MaestroCommand) → Unit                 │
│ - onCommandSkipped: (Int, MaestroCommand) → Unit                │
│ - onCommandReset: (MaestroCommand) → Unit                       │
│ - onCommandMetadataUpdate: (MaestroCommand, CommandMetadata) → Unit │
│ - onCommandGeneratedOutput: (Command, List<Defect>, Buffer) → Unit │
│ - onFlowStart: (List<MaestroCommand>) → Unit                    │
├─────────────────────────────────────────────────────────────────┤
│ + suspend fun runFlow(commands: List<MaestroCommand>): Boolean   │
│ - suspend executeCommands(commands, config)                      │
│ - suspend executeCommand(maestroCommand, config): Boolean        │
│ - suspend executeDefineVariablesCommands(commands, config)       │
│ - initJsEngine(config)                                           │
│ - executePluginCommand(command: PluginCommand, config): Boolean  │
│ - assertConditionCommand(command): Boolean                       │
│ - suspend assertWithAICommand(command, maestroCommand): Boolean  │
│ - scrollUntilVisible(command): Boolean                           │
│ - suspend executeSubflowCommands(commands, config): Boolean      │
└─────────────────────────────────────────────────────────────────┘
```

### Command Model Hierarchy

```
┌───────────────────────────────────────────────────────────────────┐
│                       MaestroCommand                              │
│ ───────────────────────────────────────────────────────────────   │
│ // Union-style data class: exactly one field is non-null          │
│ // Each inner command implements Command interface with:          │
│ //   label: String?, optional: Boolean, description(): String     │
│ tapOnElement: TapOnElementCommand?                                │
│ tapOnPoint: TapOnPointCommand?                                    │
│ swipeCommand: SwipeCommand?                                       │
│ inputTextCommand: InputTextCommand?                               │
│ launchAppCommand: LaunchAppCommand?                               │
│ assertConditionCommand: AssertConditionCommand?                   │
│ pluginCommand: PluginCommand?                                     │
│ runFlowCommand: RunFlowCommand?                                   │
│ repeatCommand: RepeatCommand?                                     │
│ ... (30+ command types)                                           │
└───────────────────────────────────────────────────────────────────┘

COMMAND CATEGORIES:
┌──────────────────────────────────────────────────────────────────┐
│ NAVIGATION         │ INTERACTION        │ CONTROL FLOW           │
│ ─────────────── │ ─────────────── │ ──────────────────── │
│ launchApp          │ tapOnElement       │ repeatCommand          │
│ stopApp            │ tapOnPointV2       │ retryCommand           │
│ killApp            │ swipeCommand       │ runFlowCommand         │
│ backPress          │ scrollCommand      │ defineVariables        │
│ openLink           │ inputTextCommand   │ evalScript             │
│ clearState         │ eraseTextCommand   │ waitForAnimationToEnd  │
│ clearKeychain      │ pressKeyCommand    │ scrollUntilVisible     │
│                    │ inputRandomText    │ runScript              │
│                    │ hideKeyboard       │                        │
├────────────────────┼────────────────────┼────────────────────────┤
│ ASSERTIONS         │ AI COMMANDS        │ ENVIRONMENT            │
│ ─────────────── │ ─────────────── │ ──────────────────── │
│ assertCondition    │ assertWithAI       │ setLocation            │
│ assertScreenshot   │ assertNoDefectsAI  │ setPermissions         │
│                    │ extractTextWithAI  │ setOrientation         │
│                    │                    │ setAirplaneMode        │
│                    │                    │ toggleAirplaneMode     │
│                    │                    │ addMedia               │
├────────────────────┼────────────────────┼────────────────────────┤
│ RECORDING          │ PLUGIN             │ CLIPBOARD / OTHER      │
│ ─────────────── │ ─────────────── │ ──────────────────── │
│ takeScreenshot     │ pluginCommand      │ copyTextFrom           │
│ startRecording     │ (dynamic dispatch) │ pasteText              │
│ stopRecording      │                    │ setClipboard           │
│                    │                    │ travel                 │
└────────────────────┴────────────────────┴────────────────────────┘
```

### Element Selection System

```
┌───────────────────────────────────────────────────────────────┐
│                     ElementSelector                            │
├───────────────────────────────────────────────────────────────┤
│ TEXT MATCHING                                                  │
│ + textRegex: String?         (matches displayed text)         │
│ + idRegex: String?           (matches resource-id)            │
│                                                               │
│ TRAIT FILTERING                                               │
│ + traits: List<ElementTrait>?  (ANY_TEXT, LONG_TEXT, etc.)    │
│ + enabled / selected / checked / focused: Boolean?            │
│                                                               │
│ SPATIAL RELATIONS (relative to another element)               │
│ + below: ElementSelector?                                     │
│ + above: ElementSelector?                                     │
│ + leftOf: ElementSelector?                                    │
│ + rightOf: ElementSelector?                                   │
│                                                               │
│ HIERARCHY RELATIONS                                           │
│ + childOf: ElementSelector?                                   │
│ + containsChild: ElementSelector?                             │
│ + containsDescendants: List<ElementSelector>?                 │
│                                                               │
│ POSITION & SIZE                                               │
│ + index: String?             (Nth match)                      │
│ + size: SizeSelector?        (min/max width/height)           │
│                                                               │
│ WEB-SPECIFIC                                                  │
│ + css: String?               (CSS selector for web elements)  │
└───────────────────────────────────────────────────────────────┘

Resolution Flow:
┌───────────┐    ┌──────────────┐    ┌───────────────┐    ┌──────────┐
│  Selector │───▶│ View         │───▶│ Filter by     │───▶│ Resolve  │
│  (YAML)   │    │ Hierarchy    │    │ text/id/trait │    │ spatial  │
└───────────┘    │ (TreeNode)   │    │ /state/size   │    │ /index   │
                 └──────────────┘    └───────────────┘    └──────────┘
                                                                │
                                                                ▼
                                                         ┌──────────┐
                                                         │ UiElement│
                                                         │ (Bounds) │
                                                         └──────────┘
```

---

## Data Flow

### End-to-End Test Execution

```
┌──────────────────────────────────────────────────────────────────────┐
│                        EXECUTION PIPELINE                             │
└──────────────────────────────────────────────────────────────────────┘

 1. USER INPUT                 2. PARSING                  3. RESOLUTION
 ┌─────────────┐         ┌─────────────────┐         ┌────────────────┐
 │ flow.yaml   │────────▶│ YamlCommandReader│────────▶│ MaestroCommand │
 │             │         │                 │         │ objects         │
 │ - tapOn:    │         │ - Parse YAML    │         │                │
 │   "Login"   │         │ - Resolve refs  │         │ [tapOnElement, │
 │ - inputText │         │ - Plugin check  │         │  inputText,    │
 │   "pass"    │         │ - Build models  │         │  assertCond]   │
 └─────────────┘         └─────────────────┘         └───────┬────────┘
                                                              │
 ┌────────────────────────────────────────────────────────────┘
 │
 │  4. SCRIPT EVALUATION          5. COMMAND DISPATCH
 │  ┌─────────────────────┐       ┌──────────────────────────────────┐
 └─▶│ JsEngine            │──────▶│ Orchestra.executeCommand()       │
    │                     │       │                                  │
    │ - Evaluate ${expr}  │       │  ┌─ Is it a plugin command?      │
    │ - Resolve variables │       │  │  YES → PluginManager.execute()│
    │ - Run evalScript()  │       │  │  NO  → Built-in handler       │
    └─────────────────────┘       │  │                               │
                                  │  ├─ tapOnElement → Maestro.tap() │
                                  │  ├─ swipe → Maestro.swipe()      │
                                  │  ├─ assert → evaluate condition  │
                                  │  └─ repeat → recursive exec      │
                                  └──────────────┬───────────────────┘
                                                 │
    6. MAESTRO (SMART LAYER)                     │
    ┌────────────────────────────────────────────┘
    │
    ▼
    ┌─────────────────────────────────────────────────────────────────┐
    │ Maestro.tap(element, initialHierarchy, ...)                      │
    │                                                                 │
    │  ┌──────────────────┐     ┌───────────────────┐                │
    │  │ 1. waitForApp    │────▶│ 2. Refresh element│                │
    │  │    ToSettle()    │     │    position in     │                │
    │  └──────────────────┘     │    hierarchy       │                │
    │                           └────────┬──────────┘                │
    │                                    │                            │
    │  ┌──────────────────┐     ┌────────▼──────────┐                │
    │  │ 4. Compare       │◀────│ 3. Call driver.tap │                │
    │  │    hierarchy     │     │    at element      │                │
    │  │    before/after  │     │    center point    │                │
    │  └────────┬─────────┘     └───────────────────┘                │
    │           │                                                     │
    │           ├── Changed? → Success                                │
    │           └── No change? → Retry (up to N times)                │
    └─────────────────────────────────────────────────────────────────┘

    7. DRIVER (PLATFORM LAYER)         8. DEVICE
    ┌──────────────────────────┐       ┌──────────────────┐
    │ AndroidDriver.tap(point) │──────▶│ maestro-android  │
    │                          │ gRPC  │ APK on device    │
    │ - Serialize to protobuf  │       │                  │
    │ - Send over ADB tunnel   │       │ - UiAutomator    │
    │ - Wait for response      │       │ - AccessService  │
    └──────────────────────────┘       └──────────────────┘
```

### YAML to Command Parsing Detail

```
┌─────────────────────────────────────────────────────────────┐
│                    YAML PARSING PIPELINE                     │
└─────────────────────────────────────────────────────────────┘

Input YAML:
┌──────────────────────────────┐
│ appId: com.example.app       │
│ tags:                        │
│   - smoke-test               │
│ ---                          │
│ - launchApp                  │
│ - tapOn:                     │
│     text: "Login"            │
│     below:                   │
│       id: "header"           │
│ - inputText: "${username}"   │
│ - assertVisible: "Welcome"  │
│ - runShellCommand:           │
│     command: "getprop"       │
└──────────────────────────────┘
        │
        ▼
┌──────────────────────────────────────────────────────────────┐
│  Step 1: YAML Deserialization (Jackson YAML)                 │
│  → Raw Map<String, Any> / List<Map> structures               │
├──────────────────────────────────────────────────────────────┤
│  Step 2: Config Extraction                                   │
│  → YamlConfig(appId, name, tags, env, onFlowStart, ext)      │
│  → env applied to commands via .withEnv()                     │
│  → MaestroConfig(appId, name, tags, ext, onFlowStart,        │
│     onFlowComplete, properties)                               │
├──────────────────────────────────────────────────────────────┤
│  Step 3: Command Recognition (plugin-first priority)         │
│  For each entry:                                             │
│    ├── PluginManager.isPluginCommand(name)?                  │
│    │      YES → PluginManager.parsePluginCommand()           │
│    ├── Known built-in command?                               │
│    │      YES → Parse as typed Command                       │
│    └── Neither → Error: unknown command                      │
├──────────────────────────────────────────────────────────────┤
│  Step 4: Expression Marking                                  │
│  → Mark ${...} expressions for deferred JS evaluation        │
├──────────────────────────────────────────────────────────────┤
│  Step 5: Output                                              │
│  → List<MaestroCommand> ready for Orchestra                  │
└──────────────────────────────────────────────────────────────┘
```

---

## Plugin System

### Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                      PLUGIN ARCHITECTURE                             │
└─────────────────────────────────────────────────────────────────────┘

DISCOVERY (ServiceLoader)
┌─────────────────────────────────────────────────────────────────────┐
│                                                                     │
│  META-INF/services/maestro.plugins.CommandPlugin                    │
│  ─────────────────────────────────────────                          │
│  com.example.plugins.RunShellCommandPlugin                          │
│  com.example.plugins.DeviceDetailsPlugin                            │
│  com.example.plugins.CustomAssertPlugin                             │
│                                                                     │
│  JVM loads all CommandPlugin implementations on first access (lazy) │
└─────────────────────────────────────────────────────────────────────┘
         │
         ▼
┌─────────────────────────────────────────────────────────────────────┐
│                  PluginManager  (object / singleton)                 │
├─────────────────────────────────────────────────────────────────────┤
│ - plugins: Map<String, CommandPlugin<Any>>  (lazy, ServiceLoader)   │
├─────────────────────────────────────────────────────────────────────┤
│ + isPluginCommand(name): Boolean                                    │
│ + availableCommands(): List<String>                                  │
│ + pluginCount(): Int                                                │
│ + parsePluginCommand(name, yaml, location): PluginCommand?          │
│ + executePluginCommand(command, context): Boolean                    │
└─────────────────────────────────────────────────────────────────────┘
         │
         │  Execution
         ▼
┌─────────────────────────────────────────────────────────────────────┐
│                     CommandPlugin<T>                                  │
├─────────────────────────────────────────────────────────────────────┤
│ IDENTITY                                                            │
│ + commandName: String            ("runShellCommand")                 │
│ + commandClass: Class<T>         (RunShellCommandData::class)        │
│                                                                     │
│ LIFECYCLE                                                           │
│ + parseCommand(yaml, location): T                                   │
│ + evaluateScripts(data, jsEngine): T                                │
│ + getDescription(data): String                                      │
│                                                                     │
│ PLATFORM HANDLERS (Strategy Pattern)                                │
│ + androidHandler: PlatformHandler<T>?                               │
│ + vegaHandler: PlatformHandler<T>?                                  │
│ + iosHandler: PlatformHandler<T>?                                   │
│ + webHandler: PlatformHandler<T>?                                   │
│ + defaultHandler: PlatformHandler<T>?                               │
└─────────────────────────────────────────────────────────────────────┘
         │
         │  Platform dispatch
         ▼
┌─────────────────────────────────────────────────────────────────────┐
│               PlatformHandler<T>                                     │
├─────────────────────────────────────────────────────────────────────┤
│ + execute(commandData: T, context: PluginExecutionContext): Boolean  │
└─────────────────────────────────────────────────────────────────────┘
         │
         │  Uses
         ▼
┌─────────────────────────────────────────────────────────────────────┐
│            PluginExecutionContext                                     │
├─────────────────────────────────────────────────────────────────────┤
│ + maestro: Maestro              (device control)                     │
│ + jsEngine: JsEngine            (expression evaluation)             │
│ + config: MaestroConfig?        (flow configuration)                │
│ + httpClient: OkHttpClient?     (network calls)                     │
│ + screenshotsDir: Path?         (output directory)                  │
│ + insights: Insights            (status reporting)                  │
│ + lookupTimeoutMs: Long         (element timeout)                   │
│ + pluginsdk: PluginSDK          (high-level APIs)                   │
│   └── ui: UiClientInterface     (element interaction)               │
└─────────────────────────────────────────────────────────────────────┘
```

### Plugin Execution Flow

```
YAML Command (plugin-first resolution)
        │
        ▼
┌─────────────────────────────────────────┐
│ MaestroFlowParser encounters            │
│ "runShellCommand:"                      │
│                                         │
│ 1. PluginManager.isPluginCommand()? YES │
│ 2. PluginManager.parsePluginCommand()   │
│ 3. Wrap in PluginCommand model          │
│ (Plugins checked BEFORE built-ins)      │
└──────────────────┬──────────────────────┘
                   │
                   ▼
┌─────────────────────────────────────────┐
│ Orchestra.executeCommand()              │
│                                         │
│ 1. Detect pluginCommand is non-null     │
│ 2. Call PluginManager.execute(          │
│      command, context)                  │
│ 3. PluginManager resolves platform      │
│    from context.maestro.driver:         │
│    platform=ANDROID → androidHandler    │
│    platform=VEGA → vegaHandler          │
│    fallback → defaultHandler            │
│ 4. handler.execute(data, context)       │
└──────────────────┬──────────────────────┘
                   │
                   ▼
┌─────────────────────────────────────────┐
│ RunShellCommandPlugin.androidHandler    │
│                                         │
│ 1. Extract: command, timeout, outputKey │
│ 2. maestro.driver.shell(cmd)            │
│ 3. Store result in jsEngine[outputKey]  │
│ 4. Return true (success)               │
└─────────────────────────────────────────┘
```

---

## Platform Drivers

### Android Driver Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                     ANDROID DRIVER STACK                            │
└────────────────────────────────────────────────────────────────────┘

  HOST MACHINE                              ANDROID DEVICE
  ─────────────                             ──────────────
┌────────────────────┐                   ┌────────────────────────────┐
│   AndroidDriver    │                   │                            │
│                    │                   │  maestro-android APK       │
│  ┌──────────────┐  │    ADB Port       │  ┌────────────────────┐   │
│  │ gRPC Client  │──┼──── Forward ──────┼─▶│  gRPC Server       │   │
│  │ (Stub)       │  │    (7001)         │  │  MaestroDriverSvc  │   │
│  └──────────────┘  │                   │  └─────────┬──────────┘   │
│                    │                   │            │              │
│  ┌──────────────┐  │                   │  ┌─────────▼──────────┐   │
│  │ ADB Client   │──┼──── USB/WiFi ────┼─▶│  UiAutomator       │   │
│  │ (install,    │  │                   │  │  Accessibility     │   │
│  │  forward)    │  │                   │  │  Service           │   │
│  └──────────────┘  │                   │  └─────────┬──────────┘   │
└────────────────────┘                   │            │              │
                                         │  ┌─────────▼──────────┐   │
                                         │  │  Android Framework │   │
                                         │  │  - View hierarchy  │   │
                                         │  │  - Input injection │   │
                                         │  │  - Screenshots     │   │
                                         │  └────────────────────┘   │
                                         └────────────────────────────┘

Protocol Buffer Service (maestro_android.proto):
┌───────────────────────────────────────────────────────────────────────┐
│ service MaestroDriver {                                               │
│   rpc deviceInfo(DeviceInfoRequest) → DeviceInfo                      │
│   rpc viewHierarchy(ViewHierarchyRequest) → ViewHierarchyResponse     │
│   rpc screenshot(ScreenshotRequest) → ScreenshotResponse              │
│   rpc tap(TapRequest) → TapResponse                                   │
│   rpc inputText(InputTextRequest) → InputTextResponse                  │
│   rpc eraseAllText(EraseAllTextRequest) → EraseAllTextResponse         │
│   rpc setLocation(SetLocationRequest) → SetLocationResponse           │
│   rpc isWindowUpdating(CheckWindowUpdatingReq) → CheckWindowUpdatingResp │
│   rpc launchApp(LaunchAppRequest) → LaunchAppResponse                 │
│   rpc addMedia(stream AddMediaRequest) → AddMediaResponse             │
│   rpc enableMockLocationProviders(EmptyRequest) → EmptyResponse       │
│   rpc disableLocationUpdates(EmptyRequest) → EmptyResponse            │
│ }                                                                     │
└───────────────────────────────────────────────────────────────────────┘
```

### iOS Driver Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                       iOS DRIVER STACK                              │
└────────────────────────────────────────────────────────────────────┘

  HOST MACHINE                              iOS DEVICE / SIMULATOR
  ─────────────                             ──────────────────────
┌────────────────────┐                   ┌────────────────────────────┐
│    IOSDriver       │                   │                            │
│                    │                   │                            │
│  ┌──────────────┐  │                   │  ┌────────────────────┐   │
│  │ XCTest       │──┼── idb/devicectl ─┼─▶│  XCTest Runner     │   │
│  │ IOSDevice    │  │                   │  │  (UIAutomation)    │   │
│  └──────────────┘  │                   │  └─────────┬──────────┘   │
│                    │                   │            │              │
│  ┌──────────────┐  │                   │  ┌─────────▼──────────┐   │
│  │ DeviceControl│──┼── devicectl ─────┼─▶│  Accessibility      │   │
│  │ IOSDevice    │  │                   │  │  Framework          │   │
│  └──────────────┘  │                   │  │  (AXElement tree)   │   │
│                    │                   │  └────────────────────┘   │
└────────────────────┘                   └────────────────────────────┘
```

### Web Driver Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                       WEB DRIVER STACK                              │
└────────────────────────────────────────────────────────────────────┘

┌────────────────────┐                   ┌────────────────────────────┐
│   CdpWebDriver     │                   │                            │
│                    │                   │  Chrome Browser            │
│  ┌──────────────┐  │    WebSocket      │  ┌────────────────────┐   │
│  │ CDP Client   │──┼── (DevTools) ────┼─▶│  DevTools Protocol │   │
│  │              │  │    Port 9222      │  │  - DOM access      │   │
│  └──────────────┘  │                   │  │  - Input events    │   │
│                    │                   │  │  - Screenshots     │   │
│  ┌──────────────┐  │                   │  │  - JS execution    │   │
│  │ Selenium     │──┼── HTTP ──────────┼─▶│  - Network         │   │
│  │ WebDriver    │  │                   │  └────────────────────┘   │
│  └──────────────┘  │                   │                            │
└────────────────────┘                   └────────────────────────────┘
```

### FireOS Driver Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                     FIRE OS DRIVER STACK                             │
│          (delegates to AndroidDriver + shell overrides)             │
└────────────────────────────────────────────────────────────────────┘

  HOST MACHINE                              FIRE TV DEVICE
  ─────────────                             ──────────────
┌────────────────────┐                   ┌────────────────────────────┐
│  FireOSDriver      │                   │                            │
│  (: Driver by      │                   │  Fire TV (Android-based)   │
│   androidDriver)   │                   │                            │
│                    │                   │  maestro-android APK       │
│  ┌──────────────┐  │    ADB Port       │  ┌────────────────────┐   │
│  │ AndroidDriver│──┼──── Forward ──────┼─▶│  gRPC Server       │   │
│  │ (gRPC, most  │  │    (7001)         │  │  (same as Android) │   │
│  │  operations) │  │                   │  └────────────────────┘   │
│  └──────────────┘  │                   │                            │
│                    │                   │  Shell overrides:          │
│  ┌──────────────┐  │    ADB Shell      │  ┌────────────────────┐   │
│  │ Dadb         │──┼── (exec/run) ────┼─▶│ - launchApp (am)   │   │
│  │ (shell, pull,│  │                   │  │ - shell()          │   │
│  │  push, root) │  │                   │  │ - pressKey         │   │
│  └──────────────┘  │                   │  │ - pullFile/pushFile│   │
│                    │                   │  └────────────────────┘   │
│  ┌──────────────┐  │  ADB abstract     │  ┌────────────────────┐   │
│  │ WebContent   │──┼── sockets ───────┼─▶│  Browser DevTools  │   │
│  │ Augmenter +  │  │  (CDP /json,      │  │  (WebView, Silk,   │   │
│  │ DevTools     │  │   websocket)      │  │   ...)             │   │
│  │ Transport    │  │                   │  └────────────────────┘   │
│  └──────────────┘  │                   │                            │
└────────────────────┘                   └────────────────────────────┘
```

**Web content profiles.** While a `configureWebContent` profile is installed, `FireOSDriver.contentDescriptor`
passes the native hierarchy through `WebContentAugmenter` (`maestro.amazon.webcontent`), which is built on the
first such read. The augmenter lists the DevTools sockets of the browsers on the device (`@webview_devtools_remote_*`
plus the names the profile adds), lists each browser's pages over the Chrome DevTools Protocol, evaluates an
extractor script in every selected page and places the resulting DOM trees in the hierarchy: merged onto
`android.webkit.WebView` nodes by bounds (upstream's algorithm with the profile's merge rules on top), injected under
the anchor node the profile names (`placement.anchor`), or attached beside the native tree at the root
(`placement.fallback: attachAtRoot`). A page that does not answer within the websocket timeout is skipped with a
warning; when no page answers, the hierarchy is the native tree. A page that cannot be read and a browser whose page
list does not parse are skipped with a warning; any other failure of the engine during a read (the browsers cannot be
listed) is logged as a warning and the hierarchy is the native tree.
The profile file is read into a `WebContentConfig` by `WebContentConfigParser` in the plugin interfaces module
`maestro-plugins` (package `maestro.plugins.sdk.webcontent`): plugins hand the SDK the file path and do not build the
configuration themselves. The parser lives in that module rather than in `maestro-plugin-sdk` because plugins compile
against `maestro-plugins` only, and a literal profile path is checked when the flow is parsed. Without a profile the
driver hands every read to `AndroidDriver` unchanged.

### Vega Driver Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                      VEGA DRIVER STACK                               │
│             (standalone, VDA + JsonRPC transport)                    │
└────────────────────────────────────────────────────────────────────┘

  HOST MACHINE                              VEGA DEVICE
  ─────────────                             ───────────
┌────────────────────┐                   ┌────────────────────────────┐
│  VegaDriver        │                   │                            │
│                    │                   │  Vega OS                    │
│  ┌──────────────┐  │    VDA commands   │  ┌────────────────────┐   │
│  │ VDAClient    │──┼── (shell, file ──┼─▶│  VDA (Vega Dev     │   │
│  │              │  │   transfer, port) │  │  Automation)       │   │
│  └──────────────┘  │                   │  │  - shell commands  │   │
│                    │                   │  │  - file transfer   │   │
│  ┌──────────────┐  │    HTTP/JSON      │  │  - port forwarding │   │
│  │ JsonRPCClient│──┼── localhost:port ─┼─▶│  └────────────────┘   │
│  │              │  │                   │  │                        │
│  └──────────────┘  │                   │  ┌────────────────────┐   │
│                    │                   │  │ Automation Toolkit │   │
│  Modular ops:      │                   │  │ (JsonRPC server)   │   │
│  - VegaDeviceOps   │                   │  │ - UI hierarchy     │   │
│  - VegaAppOps      │                   │  │ - Input injection  │   │
│  - VegaInputOps    │                   │  │ - Screenshots      │   │
│  - VegaUIOperations│                   │  └────────────────────┘   │
└────────────────────┘                   └────────────────────────────┘
```

**Without root.** The CLI only uses what the Developer Mode of a retail Vega device allows, and follows the Vega 2.0
docs wherever they cover a step. It enables the Automation Toolkit with `touch /tmp/automation-toolkit.enable` (Set Up
Testing with Appium) and leaves it enabled when a session ends; screenshots come from the toolkit's `takeScreenshot`
JSON-RPC method; `rebootDevice` uses `vda reboot` (VDA Reference); `factoryResetDevice` uses `vfr reset --type shallow`
(Resolve Fire TV Stick Issues) and refuses unless the device reports Developer Mode off; and where the shell has no
`journalctl`,
`clearLogs` records the log with `loggingctl log -f -S now` (loggingctl) in the background on the device
(`VegaLogCapture`, `vega-log-capture.sh`) for `assertLogs` to search, in a directory of the shell user's own, until
the session that started it ends. `systemctl start --no-block automation-toolkit.service` is only a fallback: the CLI
tries it when the enable file cannot be created, and once more when the toolkit does not answer after the file was
created, and it works only on images whose shell may use `systemctl` (rooted images). Some device commands that the
plugin SDK uses are not in the public Vega docs, for example `graphicsutility -d` and `vlcm dump-state` (playback
state) and most `ace mw wifi_cli` and `ace mw net_cli` commands (Wi-Fi); they work without root.

---

## AI Integration

> **Not available in this distribution.** The AI commands (`assertWithAI`, `assertNoDefectsWithAI`,
> `extractTextWithAI`) still parse, but the CLI gives Orchestra no `AIPredictionEngine`, so they always fail with an
> error asking for `MAESTRO_CLOUD_API_KEY` (setting it does not enable them). The `OpenAI` and `Claude` clients (`maestro/ai/openai`,
> `maestro/ai/anthropic`) are excluded from the build by the `THIRD-PARTY-GENAI-DISABLED` block in
> `maestro-ai/build.gradle.kts`. The diagram shows the AI design that Maestro ships, for reference.

```
┌─────────────────────────────────────────────────────────────────────┐
│                       AI MODULE ARCHITECTURE                         │
└─────────────────────────────────────────────────────────────────────┘

YAML COMMANDS:
  - assertWithAI: "Login button should be visible"
  - assertNoDefectsWithAI: { categories: [layout, content] }
  - extractTextWithAI: { query: "What is the price?", outputKey: "price" }

                    │
                    ▼
┌─────────────────────────────────────────────────────────────────────┐
│           Orchestra AI Command Handler (uses AIPredictionEngine)     │
│                                                                     │
│  1. Capture screenshot (PNG bytes)                                  │
│  2. Call AIPredictionEngine method with screenshot + assertion/query │
│  3. On failure: fetch hierarchy for error reporting                  │
└──────────────────────────────┬──────────────────────────────────────┘
                               │
         ┌─────────────────────┴─────────────────────┐
         │                                           │
         ▼ (Orchestra uses this)                     ▼ (Available for other uses)
┌──────────────────────────┐              ┌─────────────────────────────────┐
│   AIPredictionEngine     │              │   AI (Abstract Base, Closeable) │
│   (interface)            │              │                                 │
├──────────────────────────┤              │   abstract suspend fun          │
│ + findDefects(screen)    │              │     chatCompletion(prompt,      │
│ + performAssertion(      │              │     images, temperature, model, │
│     screen, assertion)   │              │     maxTokens, imageDetail,     │
│ + extractText(           │              │     identifier, jsonSchema)     │
│     screen, query)       │              │   → CompletionData              │
└────────────┬─────────────┘              └──────┬──────────────┬───────────┘
             │                                   │              │
             ▼                                   ▼              ▼
┌──────────────────────────┐          ┌──────────────┐  ┌──────────────┐
│   CloudAIPredictionEngine│          │   OpenAI     │  │    Claude    │
│                          │          │   (class)    │  │    (class)   │
│   Calls hosted cloud API │          │              │  │              │
│   (mobile.dev/Maestro    │          │  extends AI  │  │  extends AI  │
│    Cloud service)        │          │  GPT-4o      │  │  claude-3-5  │
└──────────────────────────┘          └──────────────┘  └──────────────┘
```

---

## YAML Command Parsing

### Flow File Structure

```yaml
# ─── CONFIGURATION HEADER (optional) ─────────────────────
appId: com.example.app
tags:
  - smoke-test
  - android-smoke-test
env:
  USERNAME: "testuser"
  PASSWORD: "${MAESTRO_PASSWORD}"
onFlowStart:
  - launchApp
onFlowComplete:
  - stopApp
# ─── COMMAND BODY ─────────────────────────────────────────
---
- launchApp:
    appId: "com.example.app"
    clearState: true

- tapOn:
    text: "Login"
    retryTapIfNoChange: true
    waitUntilVisible: true

- inputText: "${USERNAME}"

- pressKey: "Enter"

- assertVisible:
    text: "Welcome, ${USERNAME}"
    enabled: true

- repeat:
    times: 3
    commands:
      - swipe:
          direction: "LEFT"
          duration: 500

- runFlow: "subflows/common_logout.yaml"

- runShellCommand:
    command: "getprop ro.build.version.sdk"
    outputKey: "sdkVersion"
```

### Parser Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│            YamlCommandReader → delegates to MaestroFlowParser        │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│  readCommands(flowPath: Path): List<MaestroCommand>                 │
│                                                                     │
│  PIPELINE:                                                          │
│  ┌────────────┐  ┌──────────────┐  ┌────────────┐  ┌────────────┐  │
│  │ Read File  │─▶│ Split Header │─▶│ Parse Cmds │─▶│ Validate   │  │
│  │ (Jackson)  │  │ / Body       │  │ (typed)    │  │ & Return   │  │
│  └────────────┘  └──────────────┘  └─────┬──────┘  └────────────┘  │
│                                          │                          │
│                                          ▼                          │
│  FOR EACH RAW COMMAND (plugin-first resolution):                    │
│  ┌─────────────────────────────────────────────────────────────┐    │
│  │  1. PluginManager.isPluginCommand(name)?                    │    │
│  │       YES → PluginManager.parsePluginCommand(name, yaml)    │    │
│  │  2. stringCommands map? (bare commands: launchApp, back...) │    │
│  │  3. objectCommands (YamlFluentCommand params):              │    │
│  │       "tapOn"        → TapOnElementCommand(text, id, ...)   │    │
│  │       "swipe"        → SwipeCommand(direction, duration)    │    │
│  │       "launchApp"    → LaunchAppCommand(appId, clear, ...)  │    │
│  │       "assertVisible"→ AssertConditionCommand(visible=...)  │    │
│  │       "repeat"       → RepeatCommand(times, commands=[...]) │    │
│  │       "runFlow"      → RunFlowCommand [recursive parse]    │    │
│  │       "evalScript"   → EvalScriptCommand(script)            │    │
│  │  4. NONE → Error: unknown command                           │    │
│  └─────────────────────────────────────────────────────────────┘    │
│                                                                     │
│  SUBFLOW RESOLUTION:                                                │
│  ┌─────────────────────────────────────────────────────────────┐    │
│  │  runFlow: "path/to/sub.yaml"                                │    │
│  │  → Recursively parse sub.yaml                               │    │
│  │  → Inline commands OR store as RunFlowCommand               │    │
│  │  → Relative paths resolved from parent flow location        │    │
│  └─────────────────────────────────────────────────────────────┘    │
└─────────────────────────────────────────────────────────────────────┘
```

---

## Build & Deployment

### Build System

```
┌─────────────────────────────────────────────────────────────────────┐
│                     BUILD CONFIGURATION                              │
└─────────────────────────────────────────────────────────────────────┘

TOOLCHAIN:
  - Gradle (Kotlin DSL)
  - JDK 17 exactly (the build pins a Java 17 toolchain and configures no toolchain download)
  - Kotlin JVM targeting Java 17
  - Protobuf plugin (gRPC + Kotlin codegen)

PUBLISHING:
  - No artifact repository is configured; nothing is published
  - Distribution: ./gradlew :maestro-cli:installDist → maestro-cli/build/install/maestro/
    (bin/maestro + lib/*.jar); ./gradlew release → maestro-cli/build/distributions/maestro.tar
  - CLI version: 2.4.0 (CLI_VERSION in maestro-cli/gradle.properties)

KEY BUILD TASKS:
  ┌────────────────────────────────────────────────────────────┐
  │ maestro-proto                                              │
  │   └─ jar → packages .proto file as resource               │
  │                                                            │
  │ maestro-client                                             │
  │   └─ generateProto → Kotlin/Java gRPC stubs               │
  │      (protobuf plugin, consumes maestro-proto)             │
  │                                                            │
  │ maestro-android                                            │
  │   └─ assembleDebug → APK                                   │
  │   └─ copyMaestroAndroid → bundle APK into                  │
  │      maestro-client/src/main/resources/                     │
  │                                                            │
  │ maestro-cli                                                │
  │   └─ shadowJar → Fat JAR (all dependencies)               │
  │   └─ distTar / distZip → Distribution archives            │
  │   └─ jreleaser → GitHub release + Homebrew (configuration  │
  │      inherited from Maestro; it targets Maestro's repos)   │
  │                                                            │
  │ maestro-firetv-plugins                                     │
  │   └─ jar → maestro-firetv-plugins-1.0.0.jar, bundled into  │
  │      the CLI's lib/ and loaded via ServiceLoader           │
  └────────────────────────────────────────────────────────────┘

DISTRIBUTION:
  ┌─────────┐     ┌──────────┐     ┌────────────┐
  │ Source  │────▶│  Build   │────▶│  Artifacts │
  │  Code   │     │ (Gradle) │     │            │
  └─────────┘     └──────────┘     │ - CLI JAR  │
                                    │ - APK      │
                                    │ - Plugins  │
                                    │ - Dist tar │
                                    └────────────┘
```

### Installation & Execution

```
┌─────────────────────────────────────────────────────────────────────┐
│                    RUNTIME ARCHITECTURE                              │
└─────────────────────────────────────────────────────────────────────┘

  $ maestro test flow.yaml
        │
        ▼
  ┌──────────────────────────────────────────────────┐
  │ ./maestro script (dev) or installed bin/maestro  │
  │ → gradlew :maestro-cli:installDist (dev mode)   │
  │ → bin/maestro wrapper calls java with classpath  │
  └──────────────────────────┬───────────────────────┘
         │
         ▼
  ┌─────────────────────────────────────────────────────┐
  │  JVM Process                                        │
  │                                                     │
  │  ┌─────────────────────────────────────────────┐    │
  │  │ maestro-cli (installDist: lib/*.jar)        │    │
  │  │   direct deps:                              │    │
  │  │   - maestro-orchestra                       │    │
  │  │   - maestro-client                          │    │
  │  │   - maestro-utils                           │    │
  │  │   - maestro-ios + maestro-ios-driver        │    │
  │  │   - maestro-firetv-plugins                  │    │
  │  │   transitive (via maestro-orchestra):       │    │
  │  │   - maestro-orchestra-models                │    │
  │  │   - maestro-ai                              │    │
  │  │   - maestro-plugins + maestro-plugin-sdk    │    │
  │  │   transitive (via maestro-client):          │    │
  │  │   - maestro-web                             │    │
  │  │   - maestro-proto (generated gRPC stubs)    │    │
  │  │   - maestro-android APK (as resource)       │    │
  │  │   - All external library dependencies       │    │
  │  └─────────────────────────────────────────────┘    │
  │                                                     │
  │  RUNTIME STEPS:                                     │
  │  1. Detect connected device (ADB / simctl / CDP)    │
  │  2. Install maestro-android APK (if Android)        │
  │  3. Start gRPC server on device                     │
  │  4. Establish connection (port forward)             │
  │  5. Parse YAML flow                                 │
  │  6. Execute commands via Orchestra                  │
  │  7. Report results (console / JUnit XML / JSON)     │
  └─────────────────────────────────────────────────────┘
```

---

## Platform Support Matrix

Which YAML commands behave the same way on both Fire TV families is listed in the README's
[Supported commands](../README.md#supported-commands) and [Not portable](../README.md#not-portable--do-not-use-in-shared-flows) sections; this
table shows how each driver implements the features.

| Feature | Android | iOS | Web | Fire OS TV | Vega TV |
|---------|---------|-----|-----|---------|------|
| **Transport** | ADB + gRPC | XCTest / devicectl | CDP WebSocket | ADB + gRPC (as Android), ADB shell for the Fire OS overrides | `vda` (shell, file transfer, port forwarding) + Automation Toolkit JSON-RPC |
| **Hierarchy** | XML (UiAutomator) | AXElement tree | DOM tree | XML (UiAutomator) | Automation Toolkit `getPageSource` (XML) |
| **Screenshots** | Framebuffer | Framebuffer | Canvas capture | Framebuffer | Automation Toolkit `takeScreenshot` (PNG) |
| **Text Input** | gRPC inputText | XCTest typeText | CDP Input.dispatch | gRPC inputText (not portable) | `inputd-cli send_text` over `vda shell` (not portable) |
| **Tap/Swipe** | gRPC tap; `input swipe` | XCTest coordinate | CDP Input.dispatch | gRPC tap; `input swipe` | Tap: Automation Toolkit `setFocus` on the focusable element under the point, then CENTER via `inputd-cli button_press` (no touch on a D-pad TV). Swipe and scroll throw on a D-pad TV |
| **App Lifecycle** | am start/stop | simctl | Navigate URL | am start/stop | `vmsgr send orpheus://<appId>`; `vlcm terminate-app` |
| **Shell Commands** | adb shell | N/A | JS execute | adb shell | `vda shell` |
| **Screen Recording** | screenrecord | simctl | N/A | screenrecord | N/A (`startRecording` throws) |
| **Location Mock** | gRPC setLocation | simctl location | Geolocation API | gRPC setLocation | N/A (`setLocation` throws) |
| **Deep Links** | am start -d | simctl openurl | window.open | am start -d | `vmsgr send <link>` |
| **WebView** | Chrome bridge | Safari bridge | Native | Chrome bridge; web content profiles (DevTools over `webview_devtools_remote_*` and the sockets the profile names, scripted extraction) | N/A |

---

## Key Architectural Patterns

| Pattern | Where Used | Purpose |
|---------|-----------|---------|
| **Strategy** | Platform handlers in plugins | Select platform-specific execution |
| **Factory** | `Maestro.android()`, `Maestro.ios()`, `Maestro.web()` | Create platform-appropriate instances |
| **Adapter** | Maestro wraps Driver | Provide high-level API over raw driver |
| **Composite** | Commands → Flows → Test Suites | Hierarchical test organization |
| **Observer** | Orchestra callbacks | Decouple execution from reporting |
| **Service Locator** | Java ServiceLoader for plugins | Runtime plugin discovery |
| **Template Method** | CommandPlugin lifecycle | Standardized parse → evaluate → execute |
| **Decorator** | Insights/Metrics wrapping | Add observability without modifying core |
| **Interpreter** | YAML → Command objects | Declarative test definition |

---

## Glossary

| Term | Definition |
|------|-----------|
| **Flow** | A YAML file containing a sequence of Maestro commands |
| **Orchestra** | The engine that executes parsed commands against a device |
| **Driver** | Platform-specific implementation of device interaction |
| **Maestro (class)** | High-level wrapper adding smart retry/wait over raw Driver |
| **Plugin** | Extension implementing `CommandPlugin` interface via ServiceLoader |
| **TreeNode** | Hierarchical representation of UI elements on screen |
| **UiElement** | TreeNode + Bounds (resolved screen position) |
| **ElementSelector** | Query object for finding elements by text/id/trait/position |
| **JsEngine** | JavaScript runtime (Graal/Rhino) for expression evaluation |
| **Insight** | Progress/status update emitted during execution |
| **Capability** | Feature flag reported by driver (e.g., FAST_HIERARCHY) |
| **VDA** | Vega Developer Automation (Vega platform tooling) |
| **CDP** | Chrome DevTools Protocol (web automation) |
