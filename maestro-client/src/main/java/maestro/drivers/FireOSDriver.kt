/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package maestro.drivers

import dadb.Dadb
import maestro.*
import maestro.amazon.AmazonKeyCode
import maestro.amazon.ShellRedaction
import maestro.amazon.fireos.DpadFocusMover
import maestro.amazon.webcontent.WebContentAugmenter
import maestro.amazon.webcontent.WebContentConfig
import maestro.utils.ScreenshotUtils
import okio.Sink
import okio.sink
import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * FireOS Driver wrapping AndroidDriver with FOS-specific behavior.
 * Uses Kotlin delegation (Driver by androidDriver) for all base Driver methods.
 *
 * - Overrides Driver methods where FOS needs different device-level behavior
 *   (launchApp, pressKey; tap and longPress, D-pad focus + CENTER on a TV;
 *   setAndroidChromeDevToolsEnabled, contentDescriptor, waitForAppToSettle and close for the web content engine)
 * - Implements Fire TV device primitives added to Driver.kt
 *   (shell, pressKey with longPress, pullFile, pushFile)
 *
 * Capture card screenshot/recording is NOT handled here — capture cards are
 * host-side hardware, not FireOS-specific. Plugins access CaptureCardUtil directly.
 *
 * This class is `open` to support future version-specific subclasses
 * (e.g., FireOS7Driver, FireOS8Driver).
 */
open class FireOSDriver(
    private val androidDriver: AndroidDriver,
    private val dadb: Dadb,
    private val fireOsVersion: String
) : Driver by androidDriver {

    // ── Fire TV device property ──
    override val osVersion: String = fireOsVersion

    // ── Web content (DevTools) hierarchy augmentation ──
    // While a configureWebContent profile is installed, the browser pages are added to every hierarchy by the web
    // content engine instead of by AndroidDriver's own DevTools support, whose flag is therefore withheld. The engine
    // is built at the first hierarchy read with a profile installed.

    private val webContentAugmenter = lazy { WebContentAugmenter(dadb) }
    private var webContentConfig: WebContentConfig? = null

    /** The last DevTools flag the flow asked for, handed back to AndroidDriver when the profile is removed. */
    private var devToolsRequested = false

    override fun setAndroidChromeDevToolsEnabled(enabled: Boolean) {
        devToolsRequested = enabled
        androidDriver.setAndroidChromeDevToolsEnabled(enabled && webContentConfig == null)
    }

    override fun contentDescriptor(excludeKeyboardElements: Boolean): TreeNode {
        val tree = androidDriver.contentDescriptor(excludeKeyboardElements)
        val config = webContentConfig ?: return tree
        return try {
            webContentAugmenter.value.augment(tree, config)
        } catch (e: Exception) {
            LOGGER.warn("Web content augmentation failed; using the native hierarchy", e)
            tree
        }
    }

    // AndroidDriver's settle loop compares its own hierarchies, which carry no page nodes while a profile is installed,
    // so the loop runs against this driver instead.
    override fun waitForAppToSettle(initialHierarchy: ViewHierarchy?, appId: String?, timeoutMs: Int?): ViewHierarchy? {
        if (webContentConfig == null) return androidDriver.waitForAppToSettle(initialHierarchy, appId, timeoutMs)
        return ScreenshotUtils.waitForAppToSettle(initialHierarchy, this, timeoutMs)
    }

    override fun configureWebContent(config: WebContentConfig?) {
        webContentConfig = config
        androidDriver.setAndroidChromeDevToolsEnabled(devToolsRequested && config == null)
    }

    override fun close() {
        try {
            if (webContentAugmenter.isInitialized()) webContentAugmenter.value.close()
        } finally {
            androidDriver.close()
        }
    }

    // ── Driver method overrides (FOS-specific behavior) ──

    /**
     * Launches an app with FOS-specific support for activity and action launch modes.
     *
     * Why override: AndroidDriver's launchApp uses gRPC to call getLaunchIntentForPackage(),
     * which always resolves to the default launcher activity. It cannot target a specific
     * activity component or launch via an intent action. This override adds:
     * - activity mode (-n flag): launches a specific activity component directly via am start
     * - action mode (-a flag): launches via a custom intent action string
     * - default: delegates to androidDriver for standard gRPC launch
     *
     * RuntimeStats collection is intentionally NOT included here — it belongs in the plugin layer.
     */
    override fun launchApp(appId: String, launchArguments: Map<String, Any>) {
        val activity = launchArguments["activity"]
        val action = launchArguments["action"]

        when {
            activity != null -> {
                LOGGER.debug("Launching app with explicit activity: $appId/$activity")
                shell("am start -n $appId/$activity")
                // Wait for the activity window to appear and stabilize before returning
                androidDriver.waitUntilScreenIsStatic(1000)
            }

            action != null -> {
                LOGGER.debug("Launching app with action: $action")
                shell("am start -a $action")
                // Wait for the intent-launched activity to stabilize before returning
                androidDriver.waitUntilScreenIsStatic(1000)
            }

            else -> {
                // Delegate to androidDriver for standard gRPC-based launch
                androidDriver.launchApp(appId, launchArguments)
            }
        }
    }

    /**
     * Presses a key via ADB shell command using AmazonKeyCode.
     * This is the primary key press path — called by the custom pressKey plugin.
     *
     * Why override: The open-source pressKey(KeyCode) cannot be extended with new
     * Fire TV-specific keys (NETFLIX, MUTE, GUIDE, etc.) without modifying open-source
     * code. This method accepts our own AmazonKeyCode enum, giving us full control
     * over key mappings without touching AndroidDriver.
     */
    override fun pressKey(key: AmazonKeyCode, longPress: Boolean) {
        val intCode = KEY_CODE_MAP[key]
            ?: throw UnsupportedOperationException(
                "Key ${key.name} is not mapped for FireOS. Supported: ${KEY_CODE_MAP.keys.joinToString()}."
            )
        if (longPress) {
            shell("input keyevent --longpress $intCode")
        } else {
            shell("input keyevent $intCode")
        }
        // Allow the UI framework to process the key event and update focus state
        // before the next command executes
        Thread.sleep(300)
    }

    // ── Tap and long press: D-pad focus + CENTER on a TV ──

    /**
     * True when the device has a touchscreen: a Fire tablet or an Echo Show, not a Fire TV. Read once per
     * session from the `android.hardware.touchscreen` feature, which a Fire TV does not declare.
     */
    private val hasTouchscreen: Boolean by lazy {
        val output = runCatching { dadb.shell("pm has-feature android.hardware.touchscreen").output.trim() }
            .getOrElse { "error: ${it.message}" }
        // Anything but a clear "false" keeps the touch path, which is what AndroidDriver does.
        (output != "false").also { touch ->
            LOGGER.info("Touchscreen: $output — ${if (touch) "tap with touch" else "tap with D-pad focus + CENTER"}")
        }
    }

    private val focusMover = DpadFocusMover(
        readHierarchy = { waitForAppToSettle(null, null, null)?.root ?: contentDescriptor(false) },
        press = { key -> pressKey(key, longPress = false) },
    )

    /**
     * Taps the element at [point].
     *
     * Why override: AndroidDriver injects a touch event, and a Fire TV has no touch input: its screens ignore the
     * event, so `tapOn` reported success and did nothing. On a device without a touchscreen this moves focus onto
     * the element at [point] with the D-pad and presses CENTER, as the remote does (and as VegaDriver does on a
     * D-pad Vega TV). The element, or one that contains it, must be focusable.
     */
    override fun tap(point: Point) {
        if (hasTouchscreen) return androidDriver.tap(point)
        focusMover.moveFocusTo(point)
        pressKey(AmazonKeyCode.REMOTE_CENTER, longPress = false)
    }

    /** Long-presses the element at [point]: on a device without a touchscreen, D-pad focus + a long CENTER press. */
    override fun longPress(point: Point) {
        if (hasTouchscreen) return androidDriver.longPress(point)
        focusMover.moveFocusTo(point)
        pressKey(AmazonKeyCode.REMOTE_CENTER, longPress = true)
    }

    // ── Fire TV device primitive implementations ──

    /**
     * Executes a shell command on the device via ADB.
     *
     * Does NOT auto-escalate to root on permission denied. Callers that need
     * root should explicitly prefix with "su root": shell("su root $cmd").
     *
     * @param cmd The shell command to execute
     * @param expectResponse If false, disconnection exceptions are silently handled
     *        (useful for commands like reboot that kill the connection)
     * @return The command output string
     */
    override fun shell(cmd: String, expectResponse: Boolean): String {
        return try {
            val response = dadb.shell(cmd)
            if (response.exitCode != 0) {
                throw IOException("${ShellRedaction.redact(cmd)}: ${response.allOutput}")
            }
            response.output
        } catch (e: IOException) {
            val shown = ShellRedaction.redact(cmd)
            if (!expectResponse && isDisconnectionException(e)) {
                // Commands like reboot kill the ADB connection before responding —
                // this is expected, not an error
                LOGGER.info("Expected disconnection for command: $shown")
                return ""
            }
            LOGGER.warn("Shell command failed: $shown", e)
            throw IOException(shown, e)
        }
    }

    /**
     * Pulls a file from the device to a local path via ADB.
     *
     * @param remotePath The file path on the device
     * @param localPath The destination path on the host
     * @return true if the file was successfully pulled and exists locally
     */
    override fun pullFile(remotePath: String, localPath: String): Boolean {
        val localFile = File(localPath)
        return try {
            localFile.sink().use { sink ->
                dadb.pull(sink, remotePath)
            }
            localFile.exists()
        } catch (e: Exception) {
            LOGGER.error("Failed to pull file from $remotePath: ${e.message}")
            if (localFile.exists()) {
                localFile.delete()
            }
            throw e
        }
    }

    /**
     * Pushes files to the device via ADB.
     *
     * @param files List of local files to push
     * @param destPath Destination path on the device
     */
    override fun pushFile(files: List<File>, destPath: String) {
        LOGGER.info("[Start] Pushing ${files.size} file(s) to $destPath")
        files.forEach { file ->
            val dest = if (files.size > 1 || destPath.endsWith("/")) {
                "${destPath.trimEnd('/')}/${file.name}"
            } else {
                destPath
            }
            LOGGER.info("Pushing ${file.name} -> $dest")
            try {
                dadb.push(file, dest)
            } catch (e: Exception) {
                throw RuntimeException("Failed to push file '${file.name}' to '$dest': ${e.message}", e)
            }
        }
        LOGGER.info("[Done] Pushing file(s) to device")
    }

    /**
     * Installs an app on the device via `adb install`.
     *
     * @param appFile The APK file to install
     * @return true if the install completed without throwing
     */
    override fun installApp(appFile: File): Boolean {
        LOGGER.info("Installing app from ${appFile.absolutePath}")
        return try {
            dadb.install(appFile)
            true
        } catch (e: Exception) {
            LOGGER.error("Failed to install ${appFile.name}", e)
            false
        }
    }

    // ── Private helpers ──

    /**
     * Checks if the given IOException is likely due to an expected ADB disconnection.
     */
    private fun isDisconnectionException(e: IOException): Boolean {
        return when {
            e is java.io.EOFException -> true
            e.message?.contains("connection reset", ignoreCase = true) == true -> true
            e.message?.contains("broken pipe", ignoreCase = true) == true -> true
            e.message?.contains("connection refused", ignoreCase = true) == true -> true
            else -> false
        }
    }

    /**
     * Elevates the ADB daemon to root via dadb.root().
     *
     * Required before commands that need root access on FireOS:
     * - Factory reset (am broadcast FACTORY_RESET)
     * - Writing to system partitions
     */
    override fun rootDevice(): Boolean {
        LOGGER.info("Elevating ADB daemon to root")
        val future = CompletableFuture.supplyAsync { dadb.root() }
        runCatching {
            future.get(ROOT_RECONNECT_WAIT_MS, TimeUnit.MILLISECONDS)
        }.onFailure { e ->
            when (e) {
                is TimeoutException -> {
                    LOGGER.warn("dadb.root() timed out — daemon likely restarting")
                }
                else -> {
                    LOGGER.info("dadb.root() threw (expected during daemon restart): ${e.cause?.message ?: e.message}")
                }
            }
        }

        var rootConfirmed = false
        val deadline = System.currentTimeMillis() + ROOT_RECONNECT_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            try {
                val uid = shell("id -u").trim()
                if (uid == "0") {
                    rootConfirmed = true
                    break
                }
            } catch (e: Exception) {
                // Daemon not ready yet, keep polling
            }
            Thread.sleep(ROOT_POLL_INTERVAL_MS)
        }

        if (!rootConfirmed) {
            LOGGER.warn("Root verification timed out — uid did not become 0")
            return false
        }

        LOGGER.info("Root confirmed (uid=0) — reconnecting instrumentation session")
        waitForAdbStable(timeoutMs = ROOT_ADB_TIMEOUT_MS, requiredStableMs = ROOT_ADB_STABLE_MS)
        open()
        return true
    }

    /**
     * Re-establishes the driver session after reboot/factory reset.
     *
     * adbd restarts AFTER sys.boot_completed flips to 1, briefly dropping the
     * connection — so we wait for ADB to be stable before open()'s first command. We
     * deliberately do NOT retry open() itself; a failure there should surface, not be masked.
     */
    override fun reconnect(timeoutMs: Long) {
        LOGGER.info("Reconnecting FireOS session (budget: ${timeoutMs}ms)")
        waitForAdbStable(timeoutMs)
        open()
    }

    /**
     * Blocks until ADB responds continuously for ADB_STABLE_REQUIRED_MS; throws if it
     * never does within the bound. A single probe isn't enough — it can be the calm right
     * before the adbd-restart drop — so any failed probe resets the streak.
     */
    private fun waitForAdbStable(timeoutMs: Long, requiredStableMs: Long = ADB_STABLE_REQUIRED_MS) {
        LOGGER.info("Waiting for ADB to be stable (continuously responsive for ${requiredStableMs}ms, max wait ${timeoutMs}ms)")
        val deadline = System.currentTimeMillis() + timeoutMs
        var streakStart: Long? = null
        while (System.currentTimeMillis() < deadline) {
            val responsive = try {
                shell("echo ok").trim() == "ok"
            } catch (e: Exception) {
                false
            }
            if (responsive) {
                val start = streakStart ?: System.currentTimeMillis().also { streakStart = it }
                if (System.currentTimeMillis() - start >= requiredStableMs) {
                    LOGGER.info("ADB stable — responsive for ${requiredStableMs}ms continuously")
                    return
                }
            } else {
                if (streakStart != null) {
                    LOGGER.info("ADB probe failed — resetting stability streak")
                }
                streakStart = null
            }
            Thread.sleep(ADB_STABLE_POLL_INTERVAL_MS)
        }
        throw RuntimeException(
            "ADB did not stay stable for ${requiredStableMs}ms within ${timeoutMs}ms — " +
                "device is not in a usable state for reconnect"
        )
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(FireOSDriver::class.java)
        // Max timeout for root elevation — polls exit early on success
        private const val ROOT_RECONNECT_WAIT_MS = 5000L
        // How often to check shell("id -u") during polling
        private const val ROOT_POLL_INTERVAL_MS = 500L

        // Required continuous-responsiveness streak before reconnect() calls open().
        private const val ADB_STABLE_REQUIRED_MS = 10_000L
        // Shorter streak for rootDevice() — adbd doesn't oscillate after root.
        private const val ROOT_ADB_STABLE_MS = 1_000L
        // Max time to wait for ADB after root elevation.
        private const val ROOT_ADB_TIMEOUT_MS = 10_000L
        // Probe interval while waiting for stability.
        private const val ADB_STABLE_POLL_INTERVAL_MS = 500L

        /**
         * Detects FireOS version on the connected Android device.
         * Checks `ro.build.version.fireos` first, then falls back to checking
         * `ro.system.build.version.release` with `ro.build.version.name` for
         * newer FireOS versions that may not set the fireos property.
         *
         * @param dadb The Dadb instance connected to the device
         * @return FireOS version string if detected, null otherwise
         */
        fun detectFireOSVersionOrNull(dadb: Dadb): String? = runCatching {
            val fireOsVersion = dadb.shell("getprop ro.build.version.fireos").output.trim()
            if (fireOsVersion.isNotBlank()) {
                LOGGER.info("Detected FireOS version: $fireOsVersion")
                return@runCatching fireOsVersion
            }

            // Newer FireOS versions may not set ro.build.version.fireos.
            // Fall back to checking OS version + manufacturer to avoid misidentifying
            // non-Amazon Android devices (e.g., a Pixel running Android 14).
            val manufacturer = dadb.shell("getprop ro.product.manufacturer").output.trim()
            if (!manufacturer.equals("Amazon", ignoreCase = true)) {
                LOGGER.info("Not an Amazon device (manufacturer=$manufacturer), skipping FireOS detection")
                return@runCatching null
            }

            val osVersion = dadb.shell("getprop ro.system.build.version.release").output.trim()
            if (osVersion.isNotBlank()) {
                LOGGER.info("Detected FireOS device via manufacturer — OS version: $osVersion")
                return@runCatching osVersion
            }

            LOGGER.warn("Amazon device detected but could not determine OS version")
            null
        }.onFailure {
            LOGGER.warn("Failed to detect FireOS version: ${it.message}")
        }.getOrNull()

        /**
         * FireOS Android keycode mapping for AmazonKeyCode.
         * Maps key names to Android integer keycodes sent via `input keyevent`.
         */
        internal val KEY_CODE_MAP: Map<AmazonKeyCode, Int> = mapOf(
            AmazonKeyCode.ENTER to 66,
            AmazonKeyCode.BACKSPACE to 67,
            AmazonKeyCode.BACK to 4,
            AmazonKeyCode.VOLUME_UP to 24,
            AmazonKeyCode.VOLUME_DOWN to 25,
            AmazonKeyCode.HOME to 3,
            AmazonKeyCode.LOCK to 276,
            AmazonKeyCode.ESCAPE to 111,
            AmazonKeyCode.TAB to 61,
            AmazonKeyCode.POWER to 26,
            AmazonKeyCode.REMOTE_UP to 19,
            AmazonKeyCode.REMOTE_DOWN to 20,
            AmazonKeyCode.REMOTE_LEFT to 21,
            AmazonKeyCode.REMOTE_RIGHT to 22,
            AmazonKeyCode.REMOTE_CENTER to 23,
            AmazonKeyCode.REMOTE_PLAY_PAUSE to 85,
            AmazonKeyCode.REMOTE_STOP to 86,
            AmazonKeyCode.REMOTE_NEXT to 87,
            AmazonKeyCode.REMOTE_PREVIOUS to 88,
            AmazonKeyCode.REMOTE_REWIND to 89,
            AmazonKeyCode.REMOTE_FAST_FORWARD to 90,
            AmazonKeyCode.REMOTE_SYSTEM_NAVIGATION_UP to 280,
            AmazonKeyCode.REMOTE_SYSTEM_NAVIGATION_DOWN to 281,
            AmazonKeyCode.REMOTE_BUTTON_A to 96,
            AmazonKeyCode.REMOTE_BUTTON_B to 97,
            AmazonKeyCode.REMOTE_MENU to 82,
            AmazonKeyCode.TV_INPUT to 178,
            AmazonKeyCode.TV_INPUT_HDMI_1 to 243,
            AmazonKeyCode.TV_INPUT_HDMI_2 to 244,
            AmazonKeyCode.TV_INPUT_HDMI_3 to 245,
            AmazonKeyCode.CHANNEL_UP to 166,
            AmazonKeyCode.CHANNEL_DOWN to 167,
            AmazonKeyCode.REMOTE_TV to 170,
            AmazonKeyCode.REMOTE_GUIDE to 172,
            AmazonKeyCode.REMOTE_TELETEXT to 233,
            AmazonKeyCode.REMOTE_PROG_RED to 183,
            AmazonKeyCode.REMOTE_PROG_GREEN to 184,
            AmazonKeyCode.REMOTE_PROG_YELLOW to 185,
            AmazonKeyCode.REMOTE_PROG_BLUE to 186,
            AmazonKeyCode.NUMPAD_0 to 144,
            AmazonKeyCode.NUMPAD_1 to 145,
            AmazonKeyCode.NUMPAD_2 to 146,
            AmazonKeyCode.NUMPAD_3 to 147,
            AmazonKeyCode.NUMPAD_4 to 148,
            AmazonKeyCode.NUMPAD_5 to 149,
            AmazonKeyCode.NUMPAD_6 to 150,
            AmazonKeyCode.NUMPAD_7 to 151,
            AmazonKeyCode.NUMPAD_8 to 152,
            AmazonKeyCode.NUMPAD_9 to 153,
        )
    }
}
