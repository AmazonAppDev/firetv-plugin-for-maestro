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

package maestro.plugins.sdk.lifecycle.vega

import maestro.Maestro
import maestro.amazon.vega.VDAException
import maestro.plugins.sdk.lifecycle.DeviceLifecycleClient
import maestro.plugins.sdk.lifecycle.utils.TimeoutUtils
import maestro.utils.MaestroTimer

/**
 * Vega lifecycle client.
 *
 * `recover()` drives recovery through the driver's VDA-backed host commands
 * (`waitForDisconnect` / `waitForDevice`). After the device is back, reconnect the 
 * driver session.
 */
class VegaDeviceLifecycleClient internal constructor(
    maestro: Maestro,
) : DeviceLifecycleClient(maestro) {

    private companion object {
        const val SERVICE_POLL_INTERVAL_MS = 2_000L
    }

    override fun recover(
        timeoutMs: Long,
        expectsDeviceMissing: Boolean,
        startTime: Long,
    ) {
        // Only wait for the device to drop when we actually expect a reboot/reset (mirrors Android).
        // For driverReconnect-style recovery (expectsDeviceMissing=false) the device stays reachable, so
        // waitForDevice below returns immediately; reconnect stays gated by device-present + services.
        if (expectsDeviceMissing) {
            awaitDisconnect(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "offline detection"))
        }
        maestro.driver.waitForDevice(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "online detection"))
        waitForServicesReady(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "services ready"))
        maestro.driver.reconnect(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "session reconnect"))
    }

    private fun awaitDisconnect(timeoutMs: Long) {
        logger.info("Waiting for device disconnect (timeout: ${timeoutMs / 1000}s)")
        try {
            maestro.driver.waitForDisconnect(timeoutMs)
        } catch (e: VDAException) {
            throw RuntimeException("Device did not disconnect within ${timeoutMs / 1000}s — reset may have failed", e)
        }
    }

    private fun waitForServicesReady(timeoutMs: Long) {
        logger.info("Waiting for Vega services to be ready (timeout: ${timeoutMs / 1000}s)")

        // Broad catch is intentional: during early startup, the inputd probe may throw
        // (transport not ready) or return nothing — any failure means "not ready yet."
        val ready = MaestroTimer.retryUntilTrue(timeoutMs, SERVICE_POLL_INTERVAL_MS) {
            try {
                maestro.driver.shell("inputd-cli --version", false).isNotBlank()
            } catch (e: Exception) {
                false
            }
        }
        if (ready) {
            logger.info("Vega services ready (inputd responding)")
        } else {
            throw RuntimeException("Vega services did not become ready within ${timeoutMs / 1000}s")
        }
    }
}
