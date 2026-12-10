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

package maestro.plugins.firetv.rebootdevice

import com.fasterxml.jackson.core.JsonLocation
import maestro.drivers.VegaDriver
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class RebootDeviceData(
    val timeout: Long? = null,
)

/**
 * Plugin command: rebootDevice
 *
 * Reboots the connected device and waits for it to come back online.
 *
 * YAML usage:
 *   - rebootDevice                (uses default 180s timeout)
 *   - rebootDevice:
 *       timeout: 300000            (custom timeout in ms)
 */
class RebootDevicePlugin : CommandPlugin<RebootDeviceData> {

    private val logger = LoggerFactory.getLogger(RebootDevicePlugin::class.java)

    override val commandName = "rebootDevice"
    override val commandClass = RebootDeviceData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): RebootDeviceData {
        return when (yamlContent) {
            null -> RebootDeviceData()
            is Map<*, *> -> RebootDeviceData(
                timeout = (yamlContent["timeout"] as? Number)?.toLong(),
            )
            else -> throw PluginValidationException(
                "rebootDevice",
                "expects a map with 'timeout' or no arguments, got: ${yamlContent::class.simpleName}"
            )
        }
    }

    override fun getDescription(commandData: RebootDeviceData): String {
        val timeoutStr = commandData.timeout?.let { " with timeout $it ms" } ?: ""
        return "Reboot Device$timeoutStr"
    }

    override val androidHandler: PlatformHandler<RebootDeviceData> = object : PlatformHandler<RebootDeviceData> {
        override fun execute(commandData: RebootDeviceData, context: PluginExecutionContext): Boolean {
            val timeout = commandData.timeout ?: DEFAULT_REBOOT_TIMEOUT_MS
            val startTime = System.currentTimeMillis()

            logger.info("Rebooting Android/FireOS device (timeout: $timeout ms)")

            // shell(cmd, false) = fire-and-forget; IOException expected as device disconnects
            context.maestro.driver.shell("reboot", false)

            // startTime captured before the reboot so the whole timeout budget spans reboot + recovery.
            // expectsDeviceMissing=true: we just triggered the reboot, so wait for the device to drop
            // before recovering. recover() reconnects the session and enables `svc power stayon true`.
            context.pluginsdk.lifecycle.recover(timeout, expectsDeviceMissing = true, startTime = startTime)

            context.maestro.driver.rootDevice()

            return true
        }
    }

    override val vegaHandler: PlatformHandler<RebootDeviceData> = object : PlatformHandler<RebootDeviceData> {
        override fun execute(commandData: RebootDeviceData, context: PluginExecutionContext): Boolean {
            val timeout = commandData.timeout ?: DEFAULT_REBOOT_TIMEOUT_MS
            val startTime = System.currentTimeMillis()

            logger.info("Rebooting Vega device (timeout: $timeout ms)")

            // The shell of Vega user builds has no reboot command; vda reboot goes through vdad and needs no root.
            when (val driver = context.maestro.driver) {
                is VegaDriver -> driver.reboot()
                else -> driver.shell("reboot", false)
            }

            // Vega has no adb-root concept, so there is nothing to re-root — recover() reconnects the
            // session after the reboot and that is all the recovery Vega needs.
            context.pluginsdk.lifecycle.recover(timeout, expectsDeviceMissing = true, startTime = startTime)

            return true
        }
    }

    companion object {
        private const val DEFAULT_REBOOT_TIMEOUT_MS = 180_000L
    }
}
