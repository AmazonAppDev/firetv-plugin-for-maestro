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

/**
 * Device lifecycle client — reconnect the driver session after a reboot or factory reset.
 * Access via context.pluginsdk.lifecycle
 */
interface DeviceLifecycleClientInterface {

    companion object {
        /** Default budget for the entire recovery sequence when a caller doesn't specify one. */
        const val DEFAULT_RECOVER_TIMEOUT_MS = 180_000L
    }

    /**
     * Full recovery cycle after a reboot or factory reset.
     *
     * Android: waits for device disconnect → back on transport → boot complete → reconnects driver
     * → `svc power stayon true`.
     *
     * Vega: waits for VDA disconnect → device back → services ready → reconnects driver.
     *
     * @param timeoutMs Total budget for the entire recovery sequence (defaults to
     *   [DEFAULT_RECOVER_TIMEOUT_MS]).
     * @param expectsDeviceMissing When true, wait for — and require — the device to disconnect first
     *   (the reboot/reset must take). When false, the device is expected to stay reachable, so the
     *   disconnect wait is skipped (for driverReconnect-style recovery). Defaults to true.
     * @param startTime When the timeout clock started (defaults to now).
     */
    fun recover(
        timeoutMs: Long = DEFAULT_RECOVER_TIMEOUT_MS,
        expectsDeviceMissing: Boolean = true,
        startTime: Long = System.currentTimeMillis(),
    )

    /**
     * Block until the device has been up for at least [uptimeThresholdSeconds] seconds, polling
     * `/proc/uptime`. Intended as a post-reboot settle gate: the device may accept a driver session
     * before it has fully settled, and interacting that early races the boot. No-op when the device
     * is already up past the threshold.
     *
     * There is deliberately no timeout: uptime only increases while the device is reachable, so the
     * wait is bounded by the threshold itself. An unreachable device surfaces as a failed uptime read
     * and throws, rather than the gate silently expiring. Transient read failures are retried a small
     * number of consecutive times first, so a hiccup mid-boot does not abort the wait.
     *
     * @param uptimeThresholdSeconds Minimum device uptime (in seconds) to wait for.
     * @throws RuntimeException if the device uptime cannot be read on several consecutive attempts.
     */
    fun waitForDeviceUptime(uptimeThresholdSeconds: Long)
}
