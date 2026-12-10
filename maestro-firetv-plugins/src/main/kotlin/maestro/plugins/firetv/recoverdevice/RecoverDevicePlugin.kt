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

package maestro.plugins.firetv.recoverdevice

import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class RecoverDeviceData(
    val expectsDeviceMissing: Boolean,
    val timeout: Long? = null,
)

/**
 * Plugin command: recoverDevice
 *
 * Re-establishes the Maestro driver session after the device was rebooted by something OTHER than
 * Maestro — a UI action (Settings > Restart), an OTA update, a factory reset, etc. The reboot severs
 * the driver's on-device instrumentation session; this command recovers it in place so the test can
 * continue asserting against the device.
 *
 * Unlike rebootDevice, this command does NOT trigger a reboot — it only recovers from one. Use it as
 * the step immediately after the action that reboots the device. It is safe to run whether the reboot
 * is still in progress (it waits) or has already completed (it reconnects the stale session).
 *
 * ## Return value (intentional override of the "true == UI mutation" contract)
 *
 * Both handlers return `true` even though recoverDevice does NOT mutate the UI — it only recovers a
 * stale driver session. This is a deliberate deviation from the CommandPlugin contract, made for
 * correctness: `true` resets Maestro's "last interaction" clock (Orchestra's
 * `timeMsOfLastInteraction`). 
 *
 * YAML usage (`expectsDeviceMissing` is REQUIRED):
 *   - recoverDevice:
 *       expectsDeviceMissing: false   (device expected to stay reachable — just reconnect the session)
 *   - recoverDevice:
 *       expectsDeviceMissing: true    (the triggering action rebooted the device — wait for it to drop)
 *       timeout: 300000               (optional custom timeout in ms; default 180s)
 */
class RecoverDevicePlugin : CommandPlugin<RecoverDeviceData> {

    private val logger = LoggerFactory.getLogger(RecoverDevicePlugin::class.java)

    override val commandName = "recoverDevice"
    override val commandClass = RecoverDeviceData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): RecoverDeviceData {
        val map = yamlContent as? Map<*, *>
            ?: throw PluginValidationException(
                "recoverDevice",
                "expects a map with required 'expectsDeviceMissing' (and optional 'timeout'), got: " +
                    (yamlContent?.let { it::class.simpleName } ?: "no arguments")
            )
        val expectsDeviceMissing = map["expectsDeviceMissing"] as? Boolean
            ?: throw PluginValidationException(
                "recoverDevice",
                "Missing required 'expectsDeviceMissing' (Boolean) parameter"
            )
        val timeout = (map["timeout"] as? Number)?.toLong()
        if (timeout != null && timeout <= 0) {
            throw PluginValidationException(
                "recoverDevice",
                "'timeout' must be a positive number (got: $timeout)"
            )
        }
        return RecoverDeviceData(expectsDeviceMissing = expectsDeviceMissing, timeout = timeout)
    }

    override fun getDescription(commandData: RecoverDeviceData): String {
        val timeoutStr = commandData.timeout?.let { " with timeout $it ms" } ?: ""
        return "Recover Device$timeoutStr"
    }

    override val defaultHandler: PlatformHandler<RecoverDeviceData> = object : PlatformHandler<RecoverDeviceData> {
        override fun execute(commandData: RecoverDeviceData, context: PluginExecutionContext): Boolean {
            val timeout = commandData.timeout ?: DEFAULT_RECOVER_TIMEOUT_MS
            logger.info(
                "Recovering driver session (timeout: $timeout ms, " +
                    "expectsDeviceMissing: ${commandData.expectsDeviceMissing})"
            )

            // expectsDeviceMissing is caller-controlled: true when the triggering action reboots the
            // device (recovery waits for the drop), false when the device is expected to stay reachable
            // (skip the disconnect wait).
            context.pluginsdk.lifecycle.recover(timeout, expectsDeviceMissing = commandData.expectsDeviceMissing)

            return true
        }
    }

    companion object {
        private const val DEFAULT_RECOVER_TIMEOUT_MS = 180_000L
    }
}
