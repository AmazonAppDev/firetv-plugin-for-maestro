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

package maestro.amazon

import dadb.Dadb
import maestro.Driver
import maestro.drivers.AndroidDriver
import maestro.drivers.FireOSDriver
import maestro.drivers.VegaDriver
import org.slf4j.LoggerFactory
import java.net.ServerSocket

/**
 * Factory for creating the appropriate Driver for Amazon devices.
 *
 * Handles device detection and driver wrapping for FireOS, Vega, and
 * potentially other Amazon platforms (Fire Tablet, Fire Phone, etc.).
 * Returns a [Driver] — callers use the existing Maestro companion methods
 * (e.g., Maestro.android()) for lifecycle management and Maestro wrapping.
 *
 * This keeps driver construction logic in one place while leaving
 * session lifecycle to the open-source Maestro/SessionManager code.
 */
object AmazonDriverFactory {

    private val LOGGER = LoggerFactory.getLogger(AmazonDriverFactory::class.java)

    /**
     * Finds an available ephemeral port on the host.
     * Used to prevent port conflicts when multiple Maestro instances run concurrently.
     */
    private fun findAvailablePort(): Int {
        ServerSocket(0).use { return it.localPort }
    }

    /**
     * Creates the appropriate Driver for an Android device.
     *
     * Detects whether the device is running FireOS. If so, wraps
     * AndroidDriver in FireOSDriver so that FOS-specific overrides
     * are active transparently. Otherwise returns a plain AndroidDriver.
     *
     * @param dadb The Dadb connection to the device
     * @param hostPort Optional port for the driver gRPC connection
     * @param emulatorName Emulator name passed to AndroidDriver
     * @param reinstallDriver Whether to reinstall the Maestro driver APKs
     * @return FireOSDriver if FireOS detected, AndroidDriver otherwise
     */
    fun createAndroid(
        dadb: Dadb,
        hostPort: Int?,  // Ignored — auto-allocated to prevent port conflicts in parallel execution
        emulatorName: String = "",
        reinstallDriver: Boolean = true,
    ): Driver {
        val effectivePort = findAvailablePort()
        LOGGER.info("Auto-allocated port $effectivePort for AndroidDriver (caller passed: $hostPort)")
        val androidDriver = AndroidDriver(dadb, effectivePort, emulatorName, reinstallDriver)
        val fireOsVersion = FireOSDriver.detectFireOSVersionOrNull(dadb)

        return if (fireOsVersion != null) {
            LOGGER.info("FireOS $fireOsVersion detected — using FireOSDriver")
            FireOSDriver(androidDriver, dadb, fireOsVersion)
        } else {
            LOGGER.info("Standard Android device — using AndroidDriver")
            androidDriver
        }
    }

    /**
     * Creates a VegaDriver for a Vega device.
     *
     * @param deviceId Device identifier (serial for a local device, host:port for a remote one)
     * @param hostPort Optional port for the driver connection
     * @param vegaOsVersion The detected Vega OS version string
     * @return VegaDriver instance
     */
    fun createVega(
        deviceId: String,
        hostPort: Int?,  // Ignored — auto-allocated to prevent port conflicts in parallel execution
        vegaOsVersion: String? = null,
    ): Driver {
        val effectivePort = findAvailablePort()
        LOGGER.info("Auto-allocated port $effectivePort for VegaDriver (caller passed: $hostPort)")
        return VegaDriver(deviceId, effectivePort, vegaOsVersion)
    }
}
