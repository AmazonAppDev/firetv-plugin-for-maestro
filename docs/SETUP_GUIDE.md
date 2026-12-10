# Amazon Fire TV plugin for Maestro — Setup guide

Instructions for an AI agent to set up a workspace and generate Maestro YAML tests for Fire TV devices (Vega TV and Fire OS TV).

## Overview

To generate and run tests you need:
1. **JDK 17** — exactly 17, not "17 or higher"; the build pins a Java 17 toolchain (see [README → Requirements](../README.md#requirements))
2. **The Maestro CLI built from this repository** — `./gradlew :maestro-cli:installDist` builds it into `maestro-cli/build/install/maestro/` (`bin/maestro` plus `lib/`), and `./installLocally.sh` installs that build to `~/.maestro/`
3. **A connected device** — Vega TV (via `vda`) or Fire OS TV (via `adb`)

The Fire TV commands are bundled into the CLI's `lib/` folder as `maestro-firetv-plugins-1.0.0.jar`. There is no separate plugin download or install step.

---

## Step 1: Verify Java 17

Maestro requires Java 17. Check and set it:

```bash
java -version
```

If not Java 17, set it:

```bash
export JAVA_HOME=/path/to/jdk-17
# or on Mac with multiple JDKs:
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export PATH="$JAVA_HOME/bin:$PATH"
```

Verify:
```bash
java -version 2>&1 | grep -E 'version "17(\.|")'
```

---

## Step 2: Check for Connected Device

Before authoring tests, detect what device is available. This determines which platform-specific commands to use.

### Android / Fire TV (ADB)

```bash
adb devices
```

Expected output:
```
List of devices attached
G0W0MA0123456789    device
```

A Vega TV also appears in `adb devices`, so the serial alone does not tell you the family. Check the Fire OS version: it is set on a Fire OS TV and empty on a Vega TV.

Get device info for test logic:
```bash
# Fire OS version (empty on a Vega TV)
adb -s <device-id> shell getprop ro.build.version.fireos

# Device model (e.g., AFTSS, AFTT for Fire TV Stick)
adb -s <device-id> shell getprop ro.product.model

# Android API level
adb -s <device-id> shell getprop ro.build.version.sdk
```

### Vega

```bash
vda devices
```

Get device info:
```bash
vda -s <device-id> shell "cat /etc/os-release"
```

### No device connected

If no device is found:
- For ADB: `adb connect <device-ip>:5555`
- For Vega: install the [Vega Developer Tools](https://developer.amazon.com/docs/vega/2.0/install-vega-sdk.html), then run `vda devices`
- If neither is available, you can still author YAML flows but cannot run them.

---

## Step 3: Build from Source

Build the Maestro CLI and install it locally. The Fire TV commands are bundled in it.

### Build and install the CLI

From the repository root:

```bash
./installLocally.sh
export PATH="$HOME/.maestro/bin:$PATH"
```

This runs `./gradlew :maestro-cli:installDist` and copies `bin/` and `lib/` into `~/.maestro/`, replacing any Maestro already installed there. After it completes, `~/.maestro/bin/maestro` is your local Maestro binary. Add the `export` line to your shell profile to make it permanent.

To use the build without installing it, run `./gradlew :maestro-cli:installDist` and call `maestro-cli/build/install/maestro/bin/maestro` instead.

### Custom plugins

A custom plugin is a JAR with a `META-INF/services/maestro.plugins.CommandPlugin` registration. Build it and copy
the JAR into `~/.maestro/lib/`; the CLI discovers it at startup (see [PLUGIN_AUTHORING_GUIDE.md](PLUGIN_AUTHORING_GUIDE.md)).

---

## Step 4: Verify the Installation

Installed layout (`maestro-cli/build/install/maestro/` has the same `bin/` and `lib/`):

```
~/.maestro/
├── bin/
│   └── maestro
└── lib/
    ├── maestro-cli-*.jar
    ├── maestro-orchestra.jar
    ├── maestro-plugin-sdk.jar
    ├── maestro-plugins.jar
    ├── maestro-firetv-plugins-1.0.0.jar  ← Fire TV commands
    └── ...
```

Check it:

```bash
# Check CLI works
~/.maestro/bin/maestro --version

# Check the Fire TV commands are bundled
ls ~/.maestro/lib | grep -i firetv
```

`maestro-firetv-plugins-1.0.0.jar` must be listed.

---

## Step 5: Run Tests

Always pass `--device <device-id>`: it is mandatory on a Vega TV, and harmless on a Fire OS TV (see [README → `--device` is mandatory on Vega TV](../README.md#--device-is-mandatory-on-vega-tv)).

### Single flow

```bash
maestro --device <device-id> test path/to/flow.yaml
```

### Directory of flows

```bash
maestro --device <device-id> test path/to/tests/
```

### CLI Arguments Reference

| Argument | Description |
|----------|-------------|
| `test <path>` | Run a single flow file or all flows in a directory |
| `--device <id>` | Target a specific device (from `adb devices` or `vda devices`). Mandatory on a Vega TV |
| `-e KEY=VALUE` | Pass environment variables to flows |
| `--include-tags=tag1,tag2` | Only run flows with these tags |
| `--exclude-tags=tag1,tag2` | Skip flows with these tags |
| `--format=junit` | Output format: `junit`, `html`, `html_detailed` |
| `--output=results.xml` | Write report to file |
| `--debug-output=./debug` | Save screenshots and logs to directory |
| `--continuous` | Re-run flow on file change (single flow only) |
| `--shard-split=N` | Split tests across N connected devices |
| `--shard-all=N` | Run all tests on N connected devices |
| `--config=config.yaml` | Workspace config file for suite execution |
| `-p, --platform` | Force platform: `android`, `ios`, `web` |

### Viewing Results in Real Time

Do NOT tail logs. Maestro renders a live ANSI progress view to the terminal by default. Run:

```bash
maestro --device <device-id> test flow.yaml
```

The CLI shows each command's status (pass/fail/running) as it executes. For CI or non-TTY environments where ANSI is unavailable, use:

```bash
maestro --device <device-id> test --format=junit --output=results.xml flow.yaml
```

After execution, debug artifacts (screenshots, hierarchy dumps) are in the debug output directory:

```bash
maestro --device <device-id> test --debug-output=./test-results flow.yaml
# Then inspect: ls ./test-results/
```

---

## Quick One-Liner Setup

Build the CLI from source in one step:

```bash
./installLocally.sh
```

This installs the Maestro CLI, with the Fire TV commands, to `~/.maestro/bin/maestro`.

---

## What To Read Next

After setup is complete, read these docs in order to author tests:

1. **[MAESTRO_OSS_GUIDE.md](MAESTRO_OSS_GUIDE.md)** — Full YAML command reference (all available commands, selectors, flow control)
2. **[BEST_PRACTICES.md](BEST_PRACTICES.md)** — Test design rules, navigation patterns, tagging conventions

These documents contain everything needed to write correct, maintainable YAML test flows.
