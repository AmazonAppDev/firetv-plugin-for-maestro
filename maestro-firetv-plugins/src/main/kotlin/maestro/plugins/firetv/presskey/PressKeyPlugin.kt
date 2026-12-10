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

package maestro.plugins.firetv.presskey

import com.fasterxml.jackson.core.JsonLocation
import maestro.KeyCode
import maestro.amazon.AmazonKeyCode
import maestro.drivers.FireOSDriver
import maestro.drivers.VegaDriver
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class PressKeyData(
    val key: String,
    val longPress: Boolean = false,
    val waitForAppToSettle: Boolean = true,
)

/**
 * Plugin command: pressKey
 *
 * Delegates to driver.pressKey(code, longPress) which is implemented by:
 *   FireOSDriver: "input keyevent [--longpress] <code>" via ADB
 *   VegaDriver: inputd-cli button_press <code> [--holdDuration 3000]
 *
 * YAML usage:
 *   - pressKey: Home                          # short press
 *   - pressKey:
 *       key: Home
 *       longPress: true                        # long press
 *   - pressKey:
 *       key: Remote Dpad Center
 *       longPress: true
 *       waitForAppToSettle: false
 */
class PressKeyPlugin : CommandPlugin<PressKeyData> {

    override val commandName = "pressKey"
    override val commandClass = PressKeyData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): PressKeyData {
        val data = when (yamlContent) {
            is Map<*, *> -> PressKeyData(
                key = yamlContent["key"] as? String
                    ?: throw PluginValidationException("pressKey", "Missing required 'key' parameter"),
                longPress = yamlContent["longPress"] as? Boolean ?: false,
                waitForAppToSettle = yamlContent["waitForAppToSettle"] as? Boolean ?: true,
            )
            is String -> PressKeyData(key = yamlContent)
            else -> throw PluginValidationException(
                "pressKey",
                "expects a map with 'key' or a string key name, got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        // Accept a name valid in either enum. The device is not known at parse time, and the
        // non-Fire-TV path below resolves against the open-source KeyCode.
        if (AmazonKeyCode.getByName(data.key) == null && KeyCode.getByName(data.key) == null) {
            val validNames = (AmazonKeyCode.values().map { it.name } + KeyCode.values().map { it.name })
                .distinct()
                .joinToString()
            throw PluginValidationException(
                "pressKey",
                "Unknown key name: '${data.key}'. Valid names: $validNames"
            )
        }
        return data
    }

    override fun getDescription(commandData: PressKeyData): String {
        val pressType = if (commandData.longPress) "Long press" else "Press"
        return "$pressType ${commandData.key} key"
    }

    private val sharedHandler = object : PlatformHandler<PressKeyData> {
        private val logger = LoggerFactory.getLogger(PressKeyPlugin::class.java)

        override fun execute(commandData: PressKeyData, context: PluginExecutionContext): Boolean {
            val driver = context.maestro.driver
            val pressType = if (commandData.longPress) "Long pressing" else "Pressing"
            logger.info("$pressType key ${commandData.key}")

            // This plugin registers the `pressKey` command name, which shadows the open-source
            // built-in for every device in the session — including a plain Android phone reached via
            // switchSession. `pressKey(AmazonKeyCode, longPress)` is a Fire TV primitive whose Driver
            // default throws, and it is selected at compile time by the argument type, so the phone's
            // AndroidDriver never gets a chance to handle it. Route by what the driver implements:
            // FireOSDriver and VegaDriver override the Amazon overload, nothing else does.
            if (driver is FireOSDriver || driver is VegaDriver) {
                // parseCommand accepts a name present in EITHER enum, so this can still be null for a
                // KeyCode-only name — the key is valid, just not available on this platform.
                val amazonKey = AmazonKeyCode.getByName(commandData.key)
                    ?: throw PluginValidationException(
                        "pressKey",
                        "Key '${commandData.key}' is not available on ${driver::class.simpleName}"
                    )
                logger.info("Amazon key path on ${driver::class.simpleName}")
                driver.pressKey(amazonKey, commandData.longPress)
            } else {
                // Cannot be validated in parseCommand: the target device is unknown until execute,
                // and in a multi-device suite the same command runs against both.
                if (commandData.longPress) {
                    throw PluginValidationException(
                        "pressKey",
                        "longPress is not supported on ${driver::class.simpleName} — the open-source " +
                        "PressKeyCommand has no long-press variant. Use a Fire TV or Vega device, or " +
                        "drop longPress."
                    )
                }
                val stockKey = KeyCode.getByName(commandData.key)
                    ?: throw PluginValidationException(
                        "pressKey",
                        "Key '${commandData.key}' is not available on ${driver::class.simpleName}"
                    )
                logger.info("Built-in key path on ${driver::class.simpleName}")
                // driver.pressKey(KeyCode) rather than executeBuiltIn(PressKeyCommand): the built-in
                // routes through Maestro.pressKey
                
                driver.pressKey(stockKey)
            }

            if (commandData.waitForAppToSettle) {
                context.maestro.waitForAppToSettle()
            }

            return true
        }
    }

    override val androidHandler: PlatformHandler<PressKeyData> = sharedHandler
    override val vegaHandler: PlatformHandler<PressKeyData> = sharedHandler
}
