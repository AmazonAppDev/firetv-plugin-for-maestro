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

package maestro.plugins.sdk.lifecycle.android

import maestro.Maestro
import maestro.plugins.sdk.lifecycle.DeviceLifecycleClient
import maestro.plugins.sdk.lifecycle.utils.TimeoutUtils
import maestro.utils.MaestroTimer

/**
 * Android/FireOS lifecycle client.
 *
 * `recover()` waits for the device to disconnect, come back on the transport, finish booting,
 * reconnects the driver, and enables `svc power stayon true` to keep the freshly-rebooted device
 * awake. Disconnect/reconnect detection is delegated to the driver's `waitForDisconnect` /
 */
class AndroidDeviceLifecycleClient internal constructor(
    maestro: Maestro,
) : DeviceLifecycleClient(maestro) {

    private companion object {
        const val POLL_INTERVAL_MS = 2_000L
    }

    override fun recover(
        timeoutMs: Long,
        expectsDeviceMissing: Boolean,
        startTime: Long,
    ) {
        if (expectsDeviceMissing) {
            maestro.driver.waitForDisconnect(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "offline detection"))
        }
        maestro.driver.waitForDevice(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "online detection"))
        waitForBootCompleted(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "boot completion"))
        maestro.driver.reconnect(TimeoutUtils.remainingOrThrow(timeoutMs, startTime, "driver reconnect"))

        preventSuspend()
    }

    private fun preventSuspend() {
        maestro.driver.shell("svc power stayon true", false)
        logger.info("Set power stayon true to prevent STR mode")
    }

    private fun waitForBootCompleted(timeoutMs: Long) {
        // Broad catch is intentional: shell may still throw while OS services are starting.
        val booted = MaestroTimer.retryUntilTrue(timeoutMs, POLL_INTERVAL_MS) {
            try {
                maestro.driver.shell("getprop sys.boot_completed", false).trim() == "1"
            } catch (e: Exception) {
                false
            }
        }
        if (booted) {
            logger.info("OS boot completed")
        } else {
            throw RuntimeException("OS boot did not complete within $timeoutMs ms")
        }
    }
}
