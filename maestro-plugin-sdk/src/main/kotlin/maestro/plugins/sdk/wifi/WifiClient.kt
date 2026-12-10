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

import maestro.Maestro
import maestro.plugins.sdk.wifi.WifiClientInterface
import org.slf4j.LoggerFactory

/**
 * Abstract base for platform-specific WiFi clients.
 */
abstract class WifiClient protected constructor(
    protected val maestro: Maestro,
) : WifiClientInterface {

    protected val logger = LoggerFactory.getLogger(this::class.java)

    abstract override fun connectWifi(
        ssid: String,
        password: String,
        securityType: String,
        verifyTimeoutMs: Long,
    )

    abstract override fun isWifiConnected(ssid: String?): Boolean

    abstract override fun scanWifiNetworks(timeoutMs: Long): List<WifiNetwork>

    abstract override fun setWifiEnabled(timeoutMs: Long)

    abstract override fun setWifiDisabled(timeoutMs: Long)

    abstract override fun isWifiEnabled(): Boolean
}
