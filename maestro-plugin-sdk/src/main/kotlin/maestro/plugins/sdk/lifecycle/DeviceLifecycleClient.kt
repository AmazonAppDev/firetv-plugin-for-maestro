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

package maestro.plugins.sdk.lifecycle

import maestro.Maestro
import maestro.plugins.sdk.lifecycle.DeviceLifecycleClientInterface
import maestro.utils.MaestroTimer
import org.slf4j.LoggerFactory

/**
 * Abstract base for platform-specific device-lifecycle clients.
 */
abstract class DeviceLifecycleClient protected constructor(
    protected val maestro: Maestro,
) : DeviceLifecycleClientInterface {

    protected val logger = LoggerFactory.getLogger(this::class.java)

    abstract override fun recover(
        timeoutMs: Long,
        expectsDeviceMissing: Boolean,
        startTime: Long,
    )

    /**
     * Platform-agnostic settle gate: `/proc/uptime` exists on both FireOS/Android and Vega, so this
     * shared implementation serves both clients. Checks once up front — no-op when the device is
     * already past the threshold — then re-polls every [UPTIME_POLL_INTERVAL_MS] until it is.
     *
     * Polls without a deadline: uptime only ever increases while the device is reachable, so the gate
     * is guaranteed to clear rather than expire mid-boot.
     *
     * Reads are allowed to fail up to [MAX_CONSECUTIVE_READ_FAILURES] times in a row before giving up.
     * `driver.shell` makes a single attempt and does not retry — on Android it throws on any non-zero
     * exit, so a momentary failure while the device is still booting would otherwise abort the very
     * wait this gate exists for. Bounding *consecutive* failures (rather than total elapsed time) keeps
     * the deadline-free wait while still failing fast on a device that is genuinely gone.
     */
    override fun waitForDeviceUptime(uptimeThresholdSeconds: Long) {
        var consecutiveFailures = 0
        while (true) {
            val reached = try {
                isUptimeReached(uptimeThresholdSeconds).also { consecutiveFailures = 0 }
            } catch (e: Exception) {
                if (++consecutiveFailures >= MAX_CONSECUTIVE_READ_FAILURES) throw e
                logger.warn(
                    "Failed to read device uptime " +
                        "($consecutiveFailures/$MAX_CONSECUTIVE_READ_FAILURES), retrying",
                    e,
                )
                false
            }
            if (reached) return
            MaestroTimer.sleep(MaestroTimer.Reason.BUFFER, UPTIME_POLL_INTERVAL_MS)
        }
    }

    private fun isUptimeReached(uptimeThresholdSeconds: Long): Boolean {
        val output = maestro.driver.shell(CHECK_UPTIME_CMD).trim()
        val currentUptime = output
            .split(Regex("\\s+"))
            .first()
            .toDoubleOrNull()
            ?.toLong()
            ?: throw RuntimeException("Failed to read device uptime, got: '$output'")
        logger.info("Device uptime: ${currentUptime}s (threshold ${uptimeThresholdSeconds}s)")
        return currentUptime >= uptimeThresholdSeconds
    }

    private companion object {
        const val UPTIME_POLL_INTERVAL_MS = 2_000L
        const val CHECK_UPTIME_CMD = "cat /proc/uptime"

        /** Consecutive failed uptime reads tolerated before the wait gives up (~6s at a 2s interval). */
        const val MAX_CONSECUTIVE_READ_FAILURES = 3
    }
}
