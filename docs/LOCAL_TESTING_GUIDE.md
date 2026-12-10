# Amazon Fire TV plugin for Maestro — Local build and test guide

How to build the CLI from this repository, install plugins, connect devices, and run tests locally.

## Table of Contents

1. [Prerequisites](#prerequisites)
2. [Building Maestro](#building-maestro)
3. [Building Plugins](#building-plugins)
4. [Connecting Devices](#connecting-devices)
5. [Running Tests](#running-tests)
6. [Development Workflow](#development-workflow)
7. [Debugging](#debugging)

---

## Prerequisites

| Requirement | Version | Check |
|-------------|---------|-------|
| Java (JDK) | exactly 17 (not "17 or higher") | `java -version` |
| Gradle | 8.14 (via wrapper) | `./gradlew --version` |
| ADB | 31+ | `adb version` |

Gradle wrapper is included — you don't need to install Gradle separately. The build pins a Java 17 toolchain and cannot download one, so any other JDK fails at configuration time (see [README → Requirements](../README.md#requirements)).

---

## Building Maestro

### Full Build

```bash
./gradlew release
```

### Install Locally (recommended for testing)

This builds the CLI and installs it to `~/.maestro/`:

```bash
./installLocally.sh
```

What it does:
1. Runs `./gradlew :maestro-cli:installDist`
2. Copies `bin/` and `lib/` to `~/.maestro/`

After this, `~/.maestro/bin/maestro` is your local Maestro binary.

### Add to PATH

```bash
export PATH="$HOME/.maestro/bin:$PATH"
```

Add to your `~/.zshrc` or `~/.bashrc` for persistence.

### Quick Dev Build (no install)

For rapid iteration, use the `maestro` launcher script which builds and runs in one step:

```bash
./maestro test my_flow.yaml
```

This runs `gradlew :maestro-cli:installDist -q` then executes the CLI directly from the build output.

---

## Building Plugins

The Fire TV commands are built with the CLI (module `maestro-firetv-plugins`) and bundled into its `lib/` folder.
A custom plugin is a separate Gradle project that produces a JAR loaded at runtime via ServiceLoader: build it and
copy the JAR into `~/.maestro/lib/` (see [PLUGIN_AUTHORING_GUIDE.md](PLUGIN_AUTHORING_GUIDE.md)).

### Verifying Plugins Loaded

Run any flow with `--verbose` and check the logs for plugin discovery:

```bash
maestro --verbose --device <device-id> test my_flow.yaml 2>&1 | grep -i "plugin"
```

Without `--verbose` these lines go only to `maestro.log` in the run's debug folder (`~/.maestro/tests/<date>_<time>/` by default). You should see lines like:
```
Registered plugin: 'runShellCommand' → maestro.plugins.firetv.runshellcommand.RunShellCommandPlugin
Plugin discovery complete. 20 plugin(s) loaded: [rebootDevice, assertActivity, ...]
```

---

## Connecting Devices

### Fire TV (ADB)

```bash
# List connected devices
adb devices

# Connect to a device over WiFi (if needed)
adb connect <device-ip>:5555

# Verify
adb shell getprop ro.build.version.sdk
```

### Vega

```bash
# vda comes with the Vega Developer Tools:
# https://developer.amazon.com/docs/vega/2.0/install-vega-sdk.html

# List devices
vda devices

# Verify device is accessible
vda -s <device-id> shell "echo hello"
```

### Multiple Devices

If multiple devices are connected, specify which one:

```bash
# List what Maestro sees
maestro list-devices

# Target a specific device
maestro test --device <device-id> my_flow.yaml
```

---

## Running Tests

On a Vega TV, add `--device <device-id>` to every command below: without it the run falls through to the Android
driver and fails (see [README → `--device` is mandatory on Vega TV](../README.md#--device-is-mandatory-on-vega-tv)).

### Single Flow

```bash
maestro test path/to/flow.yaml
```

### Directory of Flows

```bash
maestro test path/to/tests/
```

### Filtering by Tags

```bash
# Only flows tagged "smoke-test"
maestro test --include-tags=smoke-test tests/

# Exclude specific tags
maestro test --exclude-tags=vega-only tests/
```

### Output Formats

```bash
# JUnit XML (for CI)
maestro test --format=junit --output=results.xml tests/

# HTML report
maestro test --format=html --output=results.html tests/
```

### Environment Variables

Pass variables from CLI to override `env:` in flow config:

```bash
maestro test -e USERNAME=testuser -e PASSWORD=secret tests/login.yaml
```

---

## Development Workflow

### Typical Cycle

```bash
# 1. Make code changes to Maestro or plugins

# 2. Rebuild and install
./installLocally.sh           # also rebuilds the bundled Fire TV commands

# 3. Run your test
maestro test my_flow.yaml

# 4. Inspect UI if test fails
maestro hierarchy             # print view tree
```

### Fast Iteration (no install step)

Use the dev launcher script — it rebuilds on every run:

```bash
./maestro test my_flow.yaml
```

Trade-off: adds ~10-15s build time per run. Use `./installLocally.sh` when you're not changing framework code.

### Building Only Specific Modules

```bash
# Just the CLI (fastest)
./gradlew :maestro-cli:installDist

# Just the Android APK
./gradlew :maestro-android:assembleDebug

# Just the plugin interfaces
./gradlew :maestro-plugins:build

# Just the plugin SDK
./gradlew :maestro-plugin-sdk:build
```

---

## Debugging

### Inspect View Hierarchy

```bash
# Print to terminal
maestro --device <device-id> hierarchy
```

`maestro studio` is not included in this distribution (Maestro removed its legacy browser-based Studio in 2.6.0).
Use `maestro hierarchy` to inspect Fire TV screens.

### Check Syntax Without Running

```bash
maestro check-syntax flow.yaml
```

### Debug Output

Maestro saves debug artifacts (screenshots, hierarchy dumps) to a debug output directory:

```bash
maestro test --debug-output ./debug-results flow.yaml
```

### Common Build Issues

| Issue | Fix |
|-------|-----|
| `Java heap space` | Increase memory: `export GRADLE_OPTS="-Xmx4g"` |
| `maestro: command not found` | Add `~/.maestro/bin` to PATH |
| Plugin not loading | Check JAR is in `~/.maestro/lib/`, verify ServiceLoader file exists in JAR |
| APK install fails on device | Ensure device is connected: `adb devices`. Try `adb uninstall dev.mobile.maestro` first |

### Checking Installed JARs

```bash
# List all JARs in Maestro runtime
ls ~/.maestro/lib/ | grep -i plugin

# Check which plugins are registered in a JAR
jar tf ~/.maestro/lib/MyPlugin.jar | grep "META-INF/services"
```
