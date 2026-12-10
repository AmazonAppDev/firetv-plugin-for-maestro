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

package maestro.amazon.vega.methods

import maestro.Capability
import maestro.DeviceInfo
import maestro.MaestroDriverStartupException
import maestro.device.Platform
import maestro.amazon.vega.JsonRPCClient
import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VDAException
import maestro.amazon.vega.VegaConstants
import maestro.amazon.vega.VegaDisplayUtils
import org.slf4j.LoggerFactory

/**
 * Device lifecycle operations: initialization, shutdown, deviceInfo, capabilities.
 */
class VegaDeviceOperations(
    private val deviceId: String,
    private val vdaClient: VDAClient,
    private val jsonRpc: JsonRPCClient,
    private val hostPort: Int = VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT
) {
    @Volatile private var driverInitialized = false
    @Volatile private var driverShutdown = false
    private var touchscreenCache: Boolean? = null

    fun name() = "Vega Device ($deviceId)"

    fun open() {
        if (driverInitialized) return
        if (driverShutdown) throw IllegalStateException("Cannot re-open a shutdown VegaDriver. Create a new instance.")
        LOGGER.info("Initializing VegaDriver for device: $deviceId")

        try {
            vdaClient.portForward(hostPort, VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT)
        } catch (e: VDAException) {
            throw MaestroDriverStartupException.AndroidInstrumentationSetupFailure(
                "Failed to set up port forwarding: ${e.message}", e
            )
        }

        ensureAutomationToolkitRunning()
        driverInitialized = true
        LOGGER.info("VegaDriver initialized successfully")
    }

    /** When [restorePortForward] last tried, to try at most once every [FORWARD_RESTORE_INTERVAL_MS]. */
    private var lastForwardRestore = 0L

    /**
     * Sets the port forward to the Automation Toolkit up again, for [JsonRPCClient]'s refused connections: vda drops
     * a device's forwards when its USB connection resets, which a TV does late in a reboot, after the CLI reconnected.
     * Only while the session is open, and at most once every few seconds; returns whether it set the forward up.
     */
    fun restorePortForward(): Boolean = synchronized(this) {
        if (!driverInitialized || driverShutdown) return false
        val now = System.currentTimeMillis()
        if (now - lastForwardRestore < FORWARD_RESTORE_INTERVAL_MS) return false
        lastForwardRestore = now
        try {
            try {
                vdaClient.portForward(hostPort, VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT)
            } catch (e: VDAException) {
                // The TV can still be reconnecting: wait for it briefly, then try once more.
                vdaClient.waitForDevice(FORWARD_RESTORE_WAIT_SECONDS)
                vdaClient.portForward(hostPort, VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT)
            }
            LOGGER.warn(
                "The port forward to the Automation Toolkit was gone (did the TV's USB connection reset?); " +
                    "set it up again"
            )
            true
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (e: Exception) {
            LOGGER.warn("Could not set the port forward to the Automation Toolkit up again: ${e.message}")
            false
        }
    }

    /** Device shell commands to run when the session closes, by key: a later registration replaces an earlier one. */
    private val closeCommands = LinkedHashMap<String, String>()

    /**
     * Runs [command] in the device shell when this session closes (best effort); see
     * [maestro.drivers.VegaDriver.runOnClose].
     */
    fun runOnClose(key: String, command: String) {
        synchronized(closeCommands) { closeCommands[key] = command }
    }

    /** Shares [restorePortForward]'s lock, so no restore can set the forward up again after the cleanup removed it. */
    fun close() {
        synchronized(this) {
            if (driverShutdown) return
            driverShutdown = true
            driverInitialized = false
            LOGGER.info("Shutting down VegaDriver")

            // Best effort, also when the closing thread was interrupted: clear the flag for the cleanup, then
            // restore it.
            val interrupted = Thread.interrupted()
            try {
                val commands = synchronized(closeCommands) {
                    closeCommands.values.toList().also { closeCommands.clear() }
                }
                for (command in commands) {
                    try { vdaClient.shellResult(command) }
                    catch (e: Exception) { LOGGER.warn("Failed to run a session cleanup command: ${e.message}") }
                }

                // The Automation Toolkit stays enabled: turning it off and on again for every session would soon hit
                // the device's limit on service starts (about five a minute), after which it no longer starts until a
                // reboot.
                try { vdaClient.removePortForward(hostPort) }
                catch (e: Exception) { LOGGER.warn("Failed to remove port forwarding during shutdown: ${e.message}") }
            } finally {
                if (interrupted) Thread.currentThread().interrupt()
            }
        }
    }

    fun deviceInfo(): DeviceInfo {
        ensureDriverInitialized()
        val (width, height) = VegaDisplayUtils.getDisplaySize(jsonRpc)
        return DeviceInfo(
            platform = Platform.VEGA,
            widthPixels = width,
            heightPixels = height,
            widthGrid = width,
            heightGrid = height,
        )
    }

    fun isShutdown() = driverShutdown

    /**
     * True when this Vega device has a touchscreen rather than a D-pad TV.
     * Determined once per session by probing /proc/bus/input/devices for a touchscreen input device on
     * first use. If the probe fails, the D-pad path is cached for the session.
     */
    fun isTouchscreen(): Boolean {
        touchscreenCache?.let { return it }
        val output = runCatching { vdaClient.shell(VegaConstants.TOUCHSCREEN_PROBE_CMD, timeout = 3L) }
            .getOrElse { "error: ${it.message}" }
        val touchscreen = output.trim().toIntOrNull()?.let { it > 0 } ?: run {
            LOGGER.warn("Touchscreen probe failed, using the D-pad path for this session: $output")
            false
        }
        LOGGER.info("Touchscreen probe → touchscreen=$touchscreen")
        touchscreenCache = touchscreen
        return touchscreen
    }

    fun capabilities() = listOf(Capability.FAST_HIERARCHY)

    fun ensureDriverInitialized() {
        if (!driverInitialized) {
            throw IllegalStateException("VegaDriver is not initialized. Call open() first.")
        }
    }

    /**
     * Re-establishes the Vega session after a disruptive operation (reboot, factory reset).
     *
     * After reboot/reset: port forwarding is dead, AT is not running.
     * Removes stale port forward, resets the initialization guard, then calls open()
     * to re-establish — same pattern as Android's reconnect().
     */
    fun reconnect(remainingTimeoutMs: Long = VegaConstants.Timing.DEFAULT_RECONNECT_TIMEOUT_MS) {
        LOGGER.info("Reconnecting session: cleanup stale state and re-open (budget: ${remainingTimeoutMs}ms)")

        try {
            vdaClient.removePortForward(hostPort)
        } catch (e: VDAException) {
            LOGGER.debug("Old port forward removal failed (expected after reboot): ${e.message}")
        }

        driverInitialized = false
        open()
    }

    fun ensureAutomationToolkitRunning(
        maxAttempts: Int = VegaConstants.Timing.SERVICE_START_MAX_ATTEMPTS,
        intervalMs: Long = VegaConstants.Timing.SERVICE_START_POLL_INTERVAL_MS
    ) {
        if (jsonRpc.isAccessible()) return

        LOGGER.debug("Automation Toolkit not accessible, enabling it...")
        val failures = mutableListOf<String>()
        val touched = createEnableFile(failures)
        val enabled = touched || startThroughSystemd(failures)
        // When nothing could enable the toolkit, wait only briefly (it may have been enabled just before the run),
        // then say how to fix it instead of polling for minutes.
        val grace = minOf(maxAttempts, VegaConstants.Timing.SERVICE_START_FAILED_GRACE_ATTEMPTS)
        val attempts = if (enabled) maxAttempts else grace

        for (attempt in 1..attempts) {
            try { Thread.sleep(intervalMs) }
            catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw MaestroDriverStartupException.AndroidInstrumentationSetupFailure(
                    "Interrupted while waiting for AT accessibility", e
                )
            }
            if (jsonRpc.isAccessible()) {
                LOGGER.info("AT accessible after ${attempt * intervalMs}ms")
                return
            }
            // The enable file is there but nothing answers: try the systemd start once (rooted
            // images).
            if (touched && attempt == grace) startThroughSystemd(mutableListOf())
        }

        if (!enabled) {
            throw MaestroDriverStartupException.AndroidInstrumentationSetupFailure(
                "The Automation Toolkit is not running on $deviceId, and the CLI could not enable it " +
                    "(${failures.joinToString("; ")}). Turn on Developer Mode on the device " +
                    "(README: Connect a device > Vega TV), then run again."
            )
        }
        throw MaestroDriverStartupException.AndroidInstrumentationSetupFailure(
            "The Automation Toolkit did not start within ${attempts * intervalMs / 1000} s after the CLI enabled it " +
                "on $deviceId. Restart the TV, then run again (README: Connect a device > Vega TV)."
        )
    }

    /** Enables the Automation Toolkit as the Vega docs do, by creating [VegaConstants.AT_ENABLE_FILE]. */
    private fun createEnableFile(failures: MutableList<String>): Boolean {
        val touch = shellAttempt(VegaConstants.AT_ENABLE_CMD)
        if (touch.getOrNull()?.succeeded == true) {
            LOGGER.info("Enabled the Automation Toolkit (${VegaConstants.AT_ENABLE_FILE})")
            return true
        }
        failures += "enable file: " + reason(touch)
        return false
    }

    /** Starts the toolkit through systemd; works only where the shell may use systemctl. */
    private fun startThroughSystemd(failures: MutableList<String>): Boolean {
        val systemd = shellAttempt(VegaConstants.AT_START_CMD)
        if (systemd.getOrNull()?.succeeded == true) {
            LOGGER.info("Started the Automation Toolkit through systemd")
            return true
        }
        failures += "systemctl: " + reason(systemd)
        LOGGER.warn("Could not start the Automation Toolkit through systemd: ${reason(systemd)}")
        return false
    }

    /** Runs [command]; a failure is returned, except an interrupt, which is passed on. */
    private fun shellAttempt(command: String): Result<VDAClient.ShellResult> = try {
        Result.success(vdaClient.shellResult(command))
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun reason(result: Result<VDAClient.ShellResult>): String =
        result.getOrNull()?.output?.trim()?.replace(Regex("\\s*\\n\\s*"), "; ")?.ifBlank { null }
            ?: result.exceptionOrNull()?.message ?: "exit code ${result.getOrNull()?.exitCode}"

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaDeviceOperations::class.java)
        private const val FORWARD_RESTORE_INTERVAL_MS = 2_000L
        private const val FORWARD_RESTORE_WAIT_SECONDS = 20L
    }
}
