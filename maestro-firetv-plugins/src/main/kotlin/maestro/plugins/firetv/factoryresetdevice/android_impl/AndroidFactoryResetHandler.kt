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

package maestro.plugins.firetv.factoryresetdevice.android_impl

import maestro.plugins.firetv.factoryresetdevice.FactoryResetDeviceData
import maestro.plugins.firetv.utils.PluginUtils
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import org.slf4j.LoggerFactory

class AndroidFactoryResetHandler : PlatformHandler<FactoryResetDeviceData> {

    private val logger = LoggerFactory.getLogger(AndroidFactoryResetHandler::class.java)

    override fun execute(commandData: FactoryResetDeviceData, context: PluginExecutionContext): Boolean {
        val timeout = commandData.timeout ?: DEFAULT_TIMEOUT_MS
        val startTime = System.currentTimeMillis()

        logger.info("Factory resetting Android/FireOS device (timeout: $timeout ms)")

        // Only root may send the protected FACTORY_RESET broadcast, and retail Fire TV builds don't allow adb root:
        // fail now rather than wait the whole timeout for a reset that won't happen.
        val driver = context.maestro.driver
        if (!driver.rootDevice()) {
            throw RuntimeException(
                "factoryResetDevice needs adb root, and this device doesn't allow it (retail Fire TV builds don't). " +
                    "Reset the device from Settings > My Fire TV > Reset to Factory Defaults instead."
            )
        }

        driver.shell(FACTORY_RESET_CMD, false)

        // expectsDeviceMissing=true: we just triggered the reset, so wait for the device to drop before
        // recovering. recover() reconnects the session and enables `svc power stayon true`.
        context.pluginsdk.lifecycle.recover(timeout, expectsDeviceMissing = true, startTime = startTime)

        context.maestro.driver.rootDevice()

        verifyOOBE(context, PluginUtils.remainingOrThrow(timeout, startTime, "OOBE verification"))

        // Factory reset wipes installed packages, so every cached translation map is now stale.
        logger.info("Clearing localization cache after factory reset")
        context.pluginsdk.localization.clearCache()

        return true
    }

    private fun verifyOOBE(context: PluginExecutionContext, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var setupComplete: String? = null
        do {
            try {
                val result = context.maestro.driver.shell("settings get secure user_setup_complete", false).trim()
                if (result.isNotBlank()) {
                    setupComplete = result
                    break
                }
            } catch (e: Exception) {
                logger.debug("OOBE check not ready yet: ${e.message}")
            }
            Thread.sleep(POLL_INTERVAL_MS)
        } while (System.currentTimeMillis() < deadline)

        when (setupComplete) {
            "1" -> throw RuntimeException(
                "Factory reset did not clear setup state — user_setup_complete is still '1'"
            )
            null -> throw RuntimeException(
                "Factory reset verification inconclusive — could not read user_setup_complete"
            )
            "0", "null" -> logger.info(
                "Factory reset confirmed — user_setup_complete=$setupComplete (device is on OOBE)"
            )
            else -> throw RuntimeException(
                "Unexpected user_setup_complete value: '$setupComplete'"
            )
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 600_000L
        private const val POLL_INTERVAL_MS = 2_000L
        private const val FACTORY_RESET_CMD = "am broadcast -a android.intent.action.FACTORY_RESET android"
    }
}
