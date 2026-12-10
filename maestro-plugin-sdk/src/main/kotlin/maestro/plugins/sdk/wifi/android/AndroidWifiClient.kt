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

package maestro.plugins.sdk.wifi.android

import maestro.Maestro
import maestro.plugins.sdk.wifi.WifiClient
import maestro.plugins.sdk.wifi.WifiNetwork
import maestro.plugins.sdk.wifi.utils.ShellUtils
import maestro.utils.MaestroTimer

/**
 * Android/FireOS WiFi client.
 *
 * Uses `cmd wifi connect-network` with a security type flag. Retries the connect command
 * in a loop because a single connect can silently fail post-reset.
 */
class AndroidWifiClient internal constructor(
    maestro: Maestro,
) : WifiClient(maestro) {

    private companion object {
        const val WIFI_SETTLE_TIMEOUT_MS = 3_000L
        const val WIFI_POLL_CHECK_INTERVAL_MS = 500L
        const val WIFI_SCAN_POLL_INTERVAL_MS = 1_000L
        const val WIFI_STATE_POLL_INTERVAL_MS = 1_000L
        // start-scan can be throttled and silently not run, so it's re-sent at this interval.
        const val WIFI_RESCAN_INTERVAL_MS = 5_000L

        // BSSID, frequency, RSSI, Age(sec), SSID (may be empty or contain spaces), flags
        val SCAN_ROW = Regex("""^\s*(\S+)\s+(\d+)\s+(-?\d+)\s+(\d+(?:\.\d+)?)\s+(.*?)\s*((?:\[[^\]]*])*)\s*$""")
    }

    override fun connectWifi(ssid: String, password: String, securityType: String, verifyTimeoutMs: Long) {
        logger.info("Connecting WiFi via CLI: SSID=$ssid, securityType=$securityType")

        // Fast path: skip the retry loop (and its leading delay) if already on the target network.
        if (isWifiConnected(ssid)) {
            logger.info("WiFi already connected to \"$ssid\"")
            return
        }

        val cmd = "cmd wifi connect-network " +
            "\"${ShellUtils.escapeForShell(ssid)}\" \"${ShellUtils.escapeForShell(securityType)}\" \"${ShellUtils.escapeForShell(password)}\""
        var attempt = 0

        // No leading delay on the outer loop: the first connect fires immediately, and the inner
        // settle-poll (below) both waits for association and paces retries between attempts.
        val connected = MaestroTimer.retryUntilTrue(
            verifyTimeoutMs,
            onException = { e -> logger.warn("WiFi connect attempt $attempt failed with error, will retry: ${e.message}", e) },
        ) {
            attempt++
            if (isWifiConnected(ssid)) return@retryUntilTrue true
            logger.info("WiFi connect attempt $attempt")
            maestro.driver.shell(cmd, false)
            MaestroTimer.retryUntilTrue(WIFI_SETTLE_TIMEOUT_MS, WIFI_POLL_CHECK_INTERVAL_MS) {
                isWifiConnected(ssid)
            }
        }
        if (!connected) {
            throw RuntimeException("WiFi did not connect to \"$ssid\" within timeout")
        }
        logger.info("WiFi connected successfully")
    }

    /**
     * `cmd wifi status` reports the joined network's SSID double-quoted (e.g.
     * `Wifi is connected to "<ssid>"` / `WifiInfo: SSID: "<ssid>"`), so when [ssid] is given, an
     * established connection plus the quoted SSID confirms we're on that specific network.
     */
    override fun isWifiConnected(ssid: String?): Boolean {
        val status = maestro.driver.shell("cmd wifi status", false).trim()
        if (!isConnectedStatus(status)) return false
        return ssid == null || status.contains("\"$ssid\"")
    }

    /**
     * A scan is done once `list-scan-results` has a row younger than the request: the list is
     * replaced in one step when a scan finishes, so one fresh row means the whole scan is in.
     * A scan that finds no networks can't be detected this way and times out.
     */
    override fun scanWifiNetworks(timeoutMs: Long): List<WifiNetwork> {
        val requestedAt = System.currentTimeMillis()
        var lastRequestAt = requestedAt
        maestro.driver.shell("cmd wifi start-scan", false)

        var networks: List<WifiNetwork>? = null
        MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_SCAN_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi scan poll failed with error, will retry: ${e.message}", e) },
        ) {
            val rows = parseScanResults(maestro.driver.shell("cmd wifi list-scan-results", false))
            val sinceRequestSec = (System.currentTimeMillis() - requestedAt) / 1000.0
            if (rows.isNotEmpty() && rows.minOf { it.ageSec } <= sinceRequestSec) {
                networks = rows
                return@retryUntilTrue true
            }
            val now = System.currentTimeMillis()
            if (now - lastRequestAt >= WIFI_RESCAN_INTERVAL_MS) {
                maestro.driver.shell("cmd wifi start-scan", false)
                lastRequestAt = now
            }
            false
        }

        val result = networks ?: throw RuntimeException(
            "No WiFi scan finished within $timeoutMs ms (scan requests may have been throttled)"
        )
        logger.info("WiFi scan finished: ${result.size} network(s)")
        return result
    }

    /** Enables Wi-Fi. */
    override fun setWifiEnabled(timeoutMs: Long) {
        logger.info("Enabling WiFi")
        maestro.driver.shell("cmd wifi set-wifi-enabled enabled", false)

        // Unrecognised status output is neither state, so it keeps polling rather than passing.
        val enabled = MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_STATE_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi state poll failed with error, will retry: ${e.message}", e) },
        ) {
            parseWifiEnabled(maestro.driver.shell("cmd wifi status", false)) == true
        }
        if (!enabled) {
            throw RuntimeException("WiFi did not become enabled within $timeoutMs ms")
        }
    }

    /** Disables Wi-Fi. */
    override fun setWifiDisabled(timeoutMs: Long) {
        logger.info("Disabling WiFi")
        maestro.driver.shell("cmd wifi set-wifi-enabled disabled", false)

        // Unrecognised status output is neither state, so it keeps polling rather than passing.
        val disabled = MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_STATE_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi state poll failed with error, will retry: ${e.message}", e) },
        ) {
            parseWifiEnabled(maestro.driver.shell("cmd wifi status", false)) == false
        }
        if (!disabled) {
            throw RuntimeException("WiFi did not become disabled within $timeoutMs ms")
        }
    }

    /** Whether Wi-Fi is enabled. */
    override fun isWifiEnabled(): Boolean {
        val status = maestro.driver.shell("cmd wifi status", false)
        return parseWifiEnabled(status)
            ?: throw RuntimeException("Unrecognised `cmd wifi status` output: ${status.trim()}")
    }

    // First line of `cmd wifi status` is `Wifi is enabled` / `Wifi is disabled`; null for anything else.
    private fun parseWifiEnabled(status: String): Boolean? = when {
        status.contains("Wifi is enabled") -> true
        status.contains("Wifi is disabled") -> false
        else -> null
    }

    private fun isConnectedStatus(status: String): Boolean =
        status.contains("connected") && !status.contains("not connected") && !status.contains("disconnected")

    /** Rows of `cmd wifi list-scan-results`; the header and any non-row lines are skipped. */
    private fun parseScanResults(output: String): List<WifiNetwork> =
        output.lineSequence().mapNotNull { line ->
            SCAN_ROW.matchEntire(line.trimEnd('\r'))?.destructured?.let { (bssid, freq, rssi, age, ssid, flags) ->
                WifiNetwork(bssid, freq.toInt(), rssi.toInt(), age.toDouble(), ssid, flags)
            }
        }.toList()
}
