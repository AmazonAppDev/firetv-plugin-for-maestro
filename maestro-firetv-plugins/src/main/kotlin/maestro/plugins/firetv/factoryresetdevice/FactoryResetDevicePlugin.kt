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

package maestro.plugins.firetv.factoryresetdevice

import maestro.plugins.firetv.factoryresetdevice.android_impl.AndroidFactoryResetHandler
import maestro.plugins.firetv.factoryresetdevice.vega_impl.VegaFactoryResetHandler
import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginValidationException

data class FactoryResetDeviceData(
    val timeout: Long? = null,
)

/**
 * Plugin command: factoryResetDevice
 *
 * Factory resets the connected Fire TV device and waits for it to come back online.
 * Supports both Android/FireOS 14 (ADB) and Vega (VDA) devices.
 *
 * YAML usage:
 *   - factoryResetDevice                  (uses default 600s timeout)
 *   - factoryResetDevice:
 *       timeout: 900000                    (custom timeout in ms, 15 min)
 */
class FactoryResetDevicePlugin : CommandPlugin<FactoryResetDeviceData> {

    override val commandName = "factoryResetDevice"
    override val commandClass = FactoryResetDeviceData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): FactoryResetDeviceData {
        return when (yamlContent) {
            null -> FactoryResetDeviceData()
            is Map<*, *> -> FactoryResetDeviceData(
                timeout = (yamlContent["timeout"] as? Number)?.toLong(),
            )
            else -> throw PluginValidationException(
                "factoryResetDevice",
                "expects a map with 'timeout' or no arguments, got: ${yamlContent::class.simpleName}"
            )
        }
    }

    override fun getDescription(commandData: FactoryResetDeviceData): String {
        val timeoutStr = commandData.timeout?.let { " with timeout $it ms" } ?: ""
        return "Factory Reset Device$timeoutStr"
    }

    override val androidHandler: PlatformHandler<FactoryResetDeviceData> = AndroidFactoryResetHandler()
    override val vegaHandler: PlatformHandler<FactoryResetDeviceData> = VegaFactoryResetHandler()
}
