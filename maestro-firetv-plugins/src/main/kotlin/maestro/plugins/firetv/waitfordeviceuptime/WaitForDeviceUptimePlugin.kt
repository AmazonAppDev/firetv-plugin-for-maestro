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

package maestro.plugins.firetv.waitfordeviceuptime

import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException

data class WaitForDeviceUptimeData(
    val uptimeThreshold: Long,
)

/**
 * Plugin command: waitForDeviceUptime
 *
 * Blocks until the device has been up for at least [WaitForDeviceUptimeData.uptimeThreshold]
 * seconds — a settle gate so a flow doesn't interact with a device that is still booting. Polling
 * lives in the Plugin SDK lifecycle client (context.pluginsdk.lifecycle.waitForDeviceUptime); this
 * plugin is a thin YAML front-end.
 *
 * YAML usage:
 *   - waitForDeviceUptime:
 *       uptimeThreshold: 90        (required — minimum device uptime in seconds)
 */
class WaitForDeviceUptimePlugin : CommandPlugin<WaitForDeviceUptimeData> {

    override val commandName = "waitForDeviceUptime"
    override val commandClass = WaitForDeviceUptimeData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): WaitForDeviceUptimeData {
        if (yamlContent !is Map<*, *>) {
            throw PluginValidationException(
                "waitForDeviceUptime",
                "expects a map with 'uptimeThreshold', got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }

        val uptimeThreshold = (yamlContent["uptimeThreshold"] as? Number)?.toLong()
            ?: throw PluginValidationException("waitForDeviceUptime", "Missing required 'uptimeThreshold' parameter")
        if (uptimeThreshold <= 0) {
            throw PluginValidationException("waitForDeviceUptime", "'uptimeThreshold' must be a positive number")
        }

        return WaitForDeviceUptimeData(uptimeThreshold = uptimeThreshold)
    }

    override fun getDescription(commandData: WaitForDeviceUptimeData): String {
        return "Wait for device uptime: waiting until device online for ${commandData.uptimeThreshold} seconds"
    }

    private val uptimeHandler = object : PlatformHandler<WaitForDeviceUptimeData> {
        override fun execute(commandData: WaitForDeviceUptimeData, context: PluginExecutionContext): Boolean {
            context.pluginsdk.lifecycle.waitForDeviceUptime(commandData.uptimeThreshold)
            return false
        }
    }

    override val androidHandler: PlatformHandler<WaitForDeviceUptimeData> = uptimeHandler
    override val vegaHandler: PlatformHandler<WaitForDeviceUptimeData> = uptimeHandler
}
