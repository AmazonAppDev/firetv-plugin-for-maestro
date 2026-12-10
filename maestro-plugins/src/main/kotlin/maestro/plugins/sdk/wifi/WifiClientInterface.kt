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

package maestro.plugins.sdk.wifi

/**
 * WiFi client — turning Wi-Fi on/off, scanning, connection and verification.
 * Access via context.pluginsdk.wifi
 *
 * Uniform API across platforms:
 * - Android uses `cmd wifi` (`start-scan`, `list-scan-results`, `connect-network` with a security type)
 * - Vega uses `ace mw wifi_cli` (`scan`, `add_network` + `connect` + `save_config`) and
 *   `ace mw net_cli` (Wi-Fi interface on/off)
 */
interface WifiClientInterface {

    companion object {
        /** Default upper bound on how long [connectWifi] waits for the connection to establish. */
        const val DEFAULT_VERIFY_TIMEOUT_MS = 30_000L

        /** Default upper bound on how long [scanWifiNetworks] waits for a scan to finish. */
        const val DEFAULT_SCAN_TIMEOUT_MS = 20_000L

        /** Default upper bound on how long [setWifiEnabled] / [setWifiDisabled] wait for the new state. */
        const val DEFAULT_SET_WIFI_STATE_TIMEOUT_MS = 10_000L
    }

    /**
     * Enables Wi-Fi and waits until the device reports it enabled.
     *
     * - Android: `cmd wifi set-wifi-enabled enabled`, then polls `cmd wifi status`.
     * - Vega: enables the Wi-Fi interface (`ace mw net_cli enable_iface`).
     *
     * @param timeoutMs Maximum time to wait (defaults to [DEFAULT_SET_WIFI_STATE_TIMEOUT_MS]).
     * @throws RuntimeException if the device doesn't report Wi-Fi enabled within the timeout.
     */
    fun setWifiEnabled(timeoutMs: Long = DEFAULT_SET_WIFI_STATE_TIMEOUT_MS)

    /**
     * Disables Wi-Fi and waits until the device reports it disabled.
     *
     * - Android: `cmd wifi set-wifi-enabled disabled`, then polls `cmd wifi status`.
     * - Vega: disables the Wi-Fi interface (`ace mw net_cli disable_iface`) and waits until it's disconnected.
     *
     * @param timeoutMs Maximum time to wait (defaults to [DEFAULT_SET_WIFI_STATE_TIMEOUT_MS]).
     * @throws RuntimeException if the device doesn't report Wi-Fi disabled within the timeout.
     */
    fun setWifiDisabled(timeoutMs: Long = DEFAULT_SET_WIFI_STATE_TIMEOUT_MS)

    /**
     * Returns whether Wi-Fi is enabled.
     *
     * - Android: `cmd wifi status` reports `Wifi is enabled`.
     * - Vega: the Wi-Fi interface is enabled (`ace mw net_cli get_iface_state` reports `Enabled`).
     */
    fun isWifiEnabled(): Boolean

    /**
     * Connects to a WiFi network and verifies the connection comes up.
     *
     * @param ssid Network SSID.
     * @param password Network password (defaults to empty for open networks).
     * @param securityType Security type for Android (open, wpa2, wpa3, wep, owe). Ignored on Vega
     *   because Vega's `ace mw wifi_cli` infers security from whether a PSK is present.
     * @param verifyTimeoutMs Maximum time to wait for connection to establish
     *   (defaults to [DEFAULT_VERIFY_TIMEOUT_MS]).
     * @throws RuntimeException if not connected within the timeout.
     */
    fun connectWifi(
        ssid: String,
        password: String = "",
        securityType: String = "",
        verifyTimeoutMs: Long = DEFAULT_VERIFY_TIMEOUT_MS,
    )

    /**
     * Returns whether the device currently has an established WiFi connection.
     *
     * @param ssid When non-null, returns true only if the device is connected to that specific
     *   network; when null (default), returns true if connected to any network.
     * - Android: parses `cmd wifi status` (the joined SSID appears double-quoted).
     * - Vega: parses `ace mw wifi_cli get_net_state` for `networkState: CONNECTED`, and
     *   `ace mw wifi_cli get_conn_info` for the joined SSID when [ssid] is given.
     */
    fun isWifiConnected(ssid: String? = null): Boolean

    /**
     * Starts a WiFi scan and returns the networks once it finishes. Callers decide what the list
     * should or shouldn't contain.
     *
     * - Android: `cmd wifi start-scan`, then `cmd wifi list-scan-results`.
     * - Vega: `ace mw wifi_cli scan`, then `ace mw wifi_cli get_detailed_scan_results`. Vega reports no
     *   age, so [WifiNetwork.ageSec] is 0.
     *
     * @param timeoutMs Maximum time to wait for a scan to finish (defaults to [DEFAULT_SCAN_TIMEOUT_MS]).
     * @throws RuntimeException if no scan finishes within the timeout, or the scan finds no networks.
     */
    fun scanWifiNetworks(timeoutMs: Long = DEFAULT_SCAN_TIMEOUT_MS): List<WifiNetwork>
}


/** One network from a WiFi scan. */
data class WifiNetwork(
    val bssid: String,
    val frequencyMhz: Int,
    /** Signal strength in dBm. */
    val rssi: Int,
    /** Seconds since the network was last seen in a scan. */
    val ageSec: Double,
    /** Empty for hidden networks. */
    val ssid: String,
    val flags: String,
)
