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

package maestro.plugins.firetv.factoryresetdevice.vega_impl

import maestro.plugins.firetv.factoryresetdevice.FactoryResetDeviceData
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import org.slf4j.LoggerFactory

class VegaFactoryResetHandler : PlatformHandler<FactoryResetDeviceData> {

    private val logger = LoggerFactory.getLogger(VegaFactoryResetHandler::class.java)

    override fun execute(commandData: FactoryResetDeviceData, context: PluginExecutionContext): Boolean {
        val timeout = commandData.timeout ?: DEFAULT_TIMEOUT_MS
        val startTime = System.currentTimeMillis()

        logger.info("Factory resetting Vega device ${context.maestro.driver.name()} (timeout: $timeout ms)")

        // Vega docs (Enable Developer Mode): a factory reset disables Developer Mode and deregisters the device. The CLI
        // reaches a retail device only through Developer Mode, so it could not reconnect: wipe the device only when it
        // says Developer Mode is off, and refuse in every other case, an unreadable answer included.
        val vdcmOutput = context.maestro.driver.shell(DEVELOPER_MODE_CMD)
        val mode = developerMode(vdcmOutput)
        if (mode != "disable") {
            val state = if (mode != null) "in Developer Mode ($mode)" else
                "unless it reports Developer Mode off (vdcm answered: ${vdcmOutput.trim().ifEmpty { "nothing" }})"
            throw RuntimeException(
                "factoryResetDevice doesn't run on a Vega device $state: a factory reset disables Developer Mode and " +
                    "deregisters the device, so the CLI could not reconnect to it. Reset the device from " +
                    "Settings > My Fire TV > Reset to Factory Defaults, then enable Developer Mode again."
            )
        }

        context.maestro.driver.shell(FACTORY_RESET_CMD, false)

        context.pluginsdk.lifecycle.recover(timeout, expectsDeviceMissing = true, startTime = startTime)

        return true
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 600_000L
        // Prints `'com.amazon.devconf/system/security/developer_mode' = 'enable'` while Developer Mode is on.
        private const val DEVELOPER_MODE_CMD = "vdcm get com.amazon.devconf/system/security/developer_mode"
        private val DEVELOPER_MODE_VALUE = Regex("""=\s*'([^']*)'""")
        // The factory reset command of the Vega docs (Resolve Fire TV Stick Issues > The device needs factory reset).
        private const val FACTORY_RESET_CMD = "vfr reset --type shallow"

        /** The Developer Mode state `vdcm` reports (`enable`, `authenticating` or `disable`), or null if unreadable. */
        internal fun developerMode(vdcmOutput: String): String? =
            DEVELOPER_MODE_VALUE.find(vdcmOutput)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
    }
}
