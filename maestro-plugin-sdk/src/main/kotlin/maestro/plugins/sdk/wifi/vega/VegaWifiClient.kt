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

package maestro.plugins.sdk.wifi.vega

import maestro.Maestro
import maestro.plugins.sdk.wifi.WifiClient
import maestro.plugins.sdk.wifi.WifiNetwork
import maestro.plugins.sdk.wifi.utils.ShellUtils
import maestro.utils.MaestroTimer

/**
 * Vega WiFi client.
 *
 * Uses `ace mw wifi_cli` (add_network + connect + save_config). Retries the sequence
 * in a loop because a single attempt can silently fail post-reset. The [securityType]
 * param is ignored — Vega infers security from whether a PSK is present. Turning Wi-Fi
 * on/off uses `ace mw net_cli` on the Wi-Fi interface.
 */
class VegaWifiClient internal constructor(
    maestro: Maestro,
) : WifiClient(maestro) {

    private companion object {
        const val WIFI_CONNECT_ATTEMPT_INTERVAL_MS = 5_000L
        const val WIFI_STATE_POLL_INTERVAL_MS = 1_000L
        const val WIFI_SCAN_POLL_INTERVAL_MS = 1_000L
        // A scan request can be dropped (e.g. while the radio is coming back up), so it's re-sent at this interval.
        const val WIFI_RESCAN_INTERVAL_MS = 5_000L

        const val WIFI_INTERFACE_NAME = "wlan0"

        // `get_iface_by_name` line, e.g. `wlan0's interface ID: 1`.
        val IFACE_ID_LINE = Regex("""interface ID:\s*(\d+)""")

        // `get_iface_state` line, e.g. `Interface State (Interface 1): Enabled persistently`.
        val IFACE_STATE_LINE = Regex("""Interface State \(Interface \d+\):\s*(\S+)""")

        // `get_detailed_scan_results` row: #, SSID (may be empty or contain spaces), BSSID, AUTH, RSSI, FREQ, flags
        val SCAN_ROW =
            Regex("""^\s*\d+\s+(?:(.*?)\s+)?([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})\s+\S+\s+(-?\d+)\s+(\d+)\s*(\S*)\s*$""")
    }

    override fun connectWifi(
        ssid: String,
        password: String,
        securityType: String,
        verifyTimeoutMs: Long,
    ) {
        logger.info("Connecting WiFi via CLI: SSID=$ssid")

        var attempt = 0
        val onAttemptError = { e: Exception ->
            logger.warn("WiFi connect attempt $attempt failed with error, will retry: ${e.message}", e)
        }

        // First attempt runs up front: retryUntilTrue sleeps its interval BEFORE invoking the block,
        // so going straight into the loop would idle for WIFI_CONNECT_ATTEMPT_INTERVAL_MS first.
        var connected = try {
            attemptConnect(ssid, password, ++attempt)
        } catch (e: Exception) {
            onAttemptError(e)
            false
        }

        if (!connected) {
            connected = MaestroTimer.retryUntilTrue(
                verifyTimeoutMs,
                WIFI_CONNECT_ATTEMPT_INTERVAL_MS,
                onException = onAttemptError,
            ) {
                attemptConnect(ssid, password, ++attempt)
            }
        }

        if (!connected) {
            throw RuntimeException("WiFi did not connect to \"$ssid\" within timeout after $attempt attempt(s)")
        }
        logger.info("WiFi connected successfully after $attempt attempt(s)")
    }

    /**
     * Runs one connect cycle and reports whether the device ends up on [ssid].
     *
     * Short-circuits when already connected — on a retry that also covers association completing
     * during the interval between attempts, so a successful connect isn't needlessly re-issued.
     */
    private fun attemptConnect(ssid: String, password: String, attempt: Int): Boolean {
        if (isWifiConnected(ssid)) return true

        val addResult = maestro.driver.shell(
            "ace mw wifi_cli add_network ssid=\"${ShellUtils.escapeForShell(ssid)}\" psk=\"${ShellUtils.escapeForShell(password)}\"", false
        ).trim()
        if (isVegaCliError(addResult)) {
            logger.warn("WiFi add_network attempt $attempt failed, will retry: $addResult")
            return false
        }

        val connectResult = maestro.driver.shell(
            "ace mw wifi_cli connect \"${ShellUtils.escapeForShell(ssid)}\"", false
        ).trim()
        logger.info("WiFi connect attempt $attempt result: $connectResult")
        if (isVegaCliError(connectResult)) {
            logger.warn("WiFi connect attempt $attempt failed, will retry: $connectResult")
            return false
        }

        maestro.driver.shell("ace mw wifi_cli save_config", false)

        return isWifiConnected(ssid)
    }

    /**
     * `get_net_state` only reports CONNECTED/DISCONNECTED with no SSID, so when [ssid] is given the
     * joined network's name is read from `get_conn_info` (which prints a `SSID : <ssid>` line) and
     * must match. Used by [connectWifi] so a device already on a *different* network isn't mistaken
     * for success — it still gets switched to the requested [ssid].
     */
    override fun isWifiConnected(ssid: String?): Boolean {
        val connected = maestro.driver.shell("ace mw wifi_cli get_net_state", false)
            .trim()
            .contains("networkState: CONNECTED")
        if (!connected || ssid == null) return connected
        val connInfo = maestro.driver.shell("ace mw wifi_cli get_conn_info", false).trim()
        val connectedSsid = connInfo.lineSequence()
            .firstOrNull { it.trimStart().startsWith("SSID", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
        return connectedSsid == ssid
    }

    /**
     * net_cli id of the Wi-Fi interface. Ids are assigned by the network manager at runtime (on a
     * device with Ethernet, wlan0 and eth0 each get one), so it's looked up by name, not assumed.
     */
    private val wifiInterfaceId: Int by lazy {
        val output = maestro.driver.shell("ace mw net_cli get_iface_by_name $WIFI_INTERFACE_NAME", false)
        IFACE_ID_LINE.find(output)?.groupValues?.get(1)?.toInt()
            ?: throw RuntimeException("Could not find the $WIFI_INTERFACE_NAME interface id: ${output.trim()}")
    }

    /** Enables the Wi-Fi interface. */
    override fun setWifiEnabled(timeoutMs: Long) {
        logger.info("Enabling WiFi")
        val result = maestro.driver.shell("ace mw net_cli enable_iface $wifiInterfaceId 1", false).trim()
        if (isVegaCliError(result)) {
            throw RuntimeException("`ace mw net_cli enable_iface $wifiInterfaceId 1` failed: $result")
        }

        // Unreadable get_iface_state output is neither state, so it keeps polling rather than passing.
        val enabled = MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_STATE_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi state poll failed with error, will retry: ${e.message}", e) },
        ) {
            readInterfaceEnabled(getInterfaceState()) == true
        }
        if (!enabled) {
            throw RuntimeException("WiFi did not become enabled within $timeoutMs ms")
        }
    }

    /** Disables the Wi-Fi interface and waits until it's disconnected. */
    override fun setWifiDisabled(timeoutMs: Long) {
        logger.info("Disabling WiFi")
        val result = maestro.driver.shell("ace mw net_cli disable_iface $wifiInterfaceId 1", false).trim()
        if (isVegaCliError(result)) {
            throw RuntimeException("`ace mw net_cli disable_iface $wifiInterfaceId 1` failed: $result")
        }

        // Unreadable get_iface_state output is neither state, so it keeps polling rather than passing.
        val disabled = MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_STATE_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi state poll failed with error, will retry: ${e.message}", e) },
        ) {
            readInterfaceEnabled(getInterfaceState()) == false && !isWifiConnected(null)
        }
        if (!disabled) {
            throw RuntimeException("WiFi did not become disabled within $timeoutMs ms")
        }
    }

    /** Whether the Wi-Fi interface is enabled. */
    override fun isWifiEnabled(): Boolean {
        val output = getInterfaceState()
        return readInterfaceEnabled(output)
            ?: throw RuntimeException("Unrecognised `ace mw net_cli get_iface_state` output: ${output.trim()}")
    }

    private fun getInterfaceState(): String =
        maestro.driver.shell("ace mw net_cli get_iface_state $wifiInterfaceId", false)

    /** `Enabled …` / `Disabled …` from `get_iface_state` (e.g. `Enabled persistently`). */
    private fun readInterfaceEnabled(output: String): Boolean? =
        when (IFACE_STATE_LINE.find(output)?.groupValues?.get(1)?.lowercase()) {
            "enabled" -> true
            "disabled" -> false
            else -> null
        }

    /**
     * `get_detailed_scan_results` keeps listing the previous scan until a new one lands, and its rows carry no
     * age, so this waits for the list to differ from the one read before `scan`. A list that never changes may be
     * the pre-scan results, so it's a timeout rather than a result.
     */
    override fun scanWifiNetworks(timeoutMs: Long): List<WifiNetwork> {
        val before = parseScanResults(maestro.driver.shell("ace mw wifi_cli get_detailed_scan_results", false))
        var lastRequestAt = System.currentTimeMillis()
        maestro.driver.shell("ace mw wifi_cli scan", false)

        var networks: List<WifiNetwork>? = null
        MaestroTimer.retryUntilTrue(
            timeoutMs,
            WIFI_SCAN_POLL_INTERVAL_MS,
            onException = { e -> logger.warn("WiFi scan poll failed with error, will retry: ${e.message}", e) },
        ) {
            val rows = parseScanResults(maestro.driver.shell("ace mw wifi_cli get_detailed_scan_results", false))
            if (rows.isNotEmpty() && rows != before) {
                networks = rows
                return@retryUntilTrue true
            }
            val now = System.currentTimeMillis()
            if (now - lastRequestAt >= WIFI_RESCAN_INTERVAL_MS) {
                maestro.driver.shell("ace mw wifi_cli scan", false)
                lastRequestAt = now
            }
            false
        }

        val result = networks
            ?: throw RuntimeException("No new WiFi scan results within $timeoutMs ms")
        logger.info("WiFi scan finished: ${result.size} network(s)")
        return result
    }

    /** Rows of `get_detailed_scan_results`; the header and any non-row lines are skipped. Vega reports no age. */
    private fun parseScanResults(output: String): List<WifiNetwork> =
        output.lineSequence().mapNotNull { line ->
            SCAN_ROW.matchEntire(line.trimEnd('\r'))?.destructured?.let { (ssid, bssid, rssi, freq, flags) ->
                WifiNetwork(bssid, freq.toInt(), rssi.toInt(), 0.0, ssid.trim(), flags)
            }
        }.toList()

    /**
     * Decides whether an `ace mw wifi_cli` invocation failed.
     *
     * Vega's `ace mw wifi_cli` does not return a reliable process exit code, so success/failure has
     * to be inferred from its stdout. This treats the output as an error when it contains a known
     * failure marker (`status failed`, `ret: 1`) or the word `error` — unless that `error` is part
     * of a success phrase (`no error`, `status ok`). Needed so [connectWifi] can retry a genuinely
     * failed `add_network`/`connect` instead of proceeding on a silent failure.
     */
    private fun isVegaCliError(output: String): Boolean {
        val lower = output.lowercase()
        return lower.contains("status failed") ||
            lower.contains("ret: 1") ||
            (lower.contains("error") && !lower.contains("no error") && !lower.contains("status ok"))
    }
}
