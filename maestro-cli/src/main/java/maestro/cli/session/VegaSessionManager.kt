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

package maestro.cli.session

import maestro.Driver
import maestro.Maestro
import maestro.cli.session.MaestroSessionManager.MaestroSession
import maestro.cli.util.ScreenReporter
import maestro.device.Device
import maestro.device.DeviceSpec
import maestro.device.DeviceSpecRequest
import maestro.device.Platform
import maestro.drivers.VegaDriver
import maestro.amazon.AmazonDriverFactory
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Manages Vega device session lifecycle independently of the open-source
 * MaestroSessionManager flow.
 *
 * Vega devices use VDA (not ADB), so they can't go through the standard
 * selectDevice() → createMaestro() path which assumes Dadb connections.
 * This manager handles Vega detection, session creation, heartbeat, and
 * cleanup — keeping the open-source SessionManager untouched beyond a
 * single early-return check in newSession().
 *
 * Uses Platform.ANDROID for session store keys since Vega does not have its
 * own Platform enum entry (adding one would ripple across many open-source files).
 * This is acceptable because the session store only uses Platform for key namespacing
 * to prevent concurrent session conflicts — it has no customer-facing or telemetry impact.
 */
object VegaSessionManager {

    private val logger = LoggerFactory.getLogger(VegaSessionManager::class.java)
    private val executor = Executors.newScheduledThreadPool(1) { r ->
        Thread(r).apply {
            isDaemon = true
            name = "vega-session-heartbeat"
        }
    }

    fun tryCreateVegaSession(deviceId: String?, driverHostPort: Int?): MaestroSession? {
        if (deviceId == null) return null

        // Probe whether this device is Vega via VDA. Any failure (VDA not installed,
        // timeout, non-Vega device) means "not Vega" — fall through to the standard
        // Android/FireOS session flow.
        val vegaVersion = try {
            val vdaClient = maestro.amazon.vega.VDAClient(deviceId)
            VegaDriver.detectVegaVersionOrNull(vdaClient)
        } catch (e: Exception) {
            logger.debug("Vega detection failed for device $deviceId: ${e.message}")
            return null
        }

        if (vegaVersion == null) return null

        logger.info("Vega device detected (version: $vegaVersion), creating Vega session")

        var driver: Driver? = null
        return try {
            driver = AmazonDriverFactory.createVega(
                deviceId = deviceId,
                hostPort = driverHostPort,
                vegaOsVersion = vegaVersion,
            )
            driver.open()
            val deviceType = if (deviceId.startsWith("emulator")) {
                Device.DeviceType.EMULATOR
            } else {
                Device.DeviceType.REAL
            }
            val device = Device.Connected(
                instanceId = deviceId,
                deviceSpec = DeviceSpec.fromRequest(DeviceSpecRequest.Android()),
                description = deviceId,
                platform = Platform.ANDROID,
                deviceType = deviceType,
            )
            MaestroSession(maestro = Maestro(driver), device = device)
        } catch (e: Exception) {
            // Close the driver if it was opened but session construction failed.
            runCatching { driver?.close() }
            throw e
        }
    }

    /**
     * Attempts to create a Vega session for the given device ID.
     *
     * Returns null if the device is not a Vega device, allowing the caller
     * to fall through to the standard session creation flow.
     *
     * @param deviceId The device identifier provided by the user (e.g., --device=<id>)
     * @param driverHostPort Optional port for the driver connection
     * @param block The session block to execute
     * @return Result of the block, or null if not a Vega device
     */
    fun <T> tryNewSession(
        deviceId: String?,
        driverHostPort: Int?,
        block: (MaestroSession) -> T,
    ): T? {
        val session = tryCreateVegaSession(deviceId, driverHostPort) ?: return null

        val sessionId = UUID.randomUUID().toString()

        // Use Platform.ANDROID for session tracking — Vega does not have its own
        // Platform enum entry. This only affects session key namespacing.
        val heartbeatFuture = executor.scheduleAtFixedRate(
            {
                try {
                    SessionStore.heartbeat(sessionId, Platform.ANDROID)
                } catch (e: Exception) {
                    logger.error("Failed to record Vega session heartbeat", e)
                }
            },
            0L,
            5L,
            TimeUnit.SECONDS
        )

        var shutdownHook: Thread? = null

        return try {
            // Shutdown hook as safety net for abnormal JVM termination (kill -9, etc.)
            // Closes unconditionally — session.close() is idempotent.
            shutdownHook = thread(start = false) {
                MaestroSessionManager.closeSecondarySessions()
                heartbeatFuture.cancel(true)
                SessionStore.delete(sessionId, Platform.ANDROID)
                runCatching { ScreenReporter.reportMaxDepth() }
                runCatching { session.close() }
            }
            Runtime.getRuntime().addShutdownHook(shutdownHook!!)

            block(session)
        } finally {
            // Remove shutdown hook to prevent accumulation across multiple invocations.
            // Wrapped in runCatching because removeShutdownHook throws if JVM is already shutting down.
            runCatching { shutdownHook?.let { Runtime.getRuntime().removeShutdownHook(it) } }
            MaestroSessionManager.closeSecondarySessions()
            heartbeatFuture.cancel(true)
            SessionStore.delete(sessionId, Platform.ANDROID)
            runCatching { ScreenReporter.reportMaxDepth() }
            runCatching { session.close() }
        }
    }
}
