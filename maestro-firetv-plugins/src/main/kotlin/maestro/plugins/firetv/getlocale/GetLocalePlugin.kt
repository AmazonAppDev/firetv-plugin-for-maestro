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

package maestro.plugins.firetv.getlocale

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class GetLocaleData(
    val envVar: String = DEFAULT_ENV_VAR,
) {
    companion object {
        const val DEFAULT_ENV_VAR = "DEVICE_LOCALE"
    }
}

/**
 * Plugin command: getLocale
 *
 * Reads the device's current system locale via the plugin SDK
 * (`pluginsdk.localization.getDeviceLocale()`, which handles FireOS and Vega) and stores it in a
 * flow variable (default DEVICE_LOCALE), so later steps and device-aware constants can resolve by locale.
 *
 * YAML usage:
 *   - getLocale
 *   - getLocale:
 *       envVar: DEVICE_LOCALE
 */
class GetLocalePlugin : CommandPlugin<GetLocaleData> {

    override val commandName = "getLocale"
    override val commandClass = GetLocaleData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): GetLocaleData {
        return when (yamlContent) {
            null -> GetLocaleData()
            is Map<*, *> -> GetLocaleData(
                envVar = yamlContent["envVar"] as? String ?: GetLocaleData.DEFAULT_ENV_VAR,
            )
            else -> throw PluginValidationException(
                "getLocale",
                "expects nothing or a map with 'envVar', got: ${yamlContent::class.simpleName}"
            )
        }
    }

    override fun getDescription(commandData: GetLocaleData): String =
        "Read device locale into '${commandData.envVar}'"

    override fun evaluateScripts(commandData: GetLocaleData, jsEngine: JsEngine): GetLocaleData =
        commandData.copy(envVar = commandData.envVar.evaluateScripts(jsEngine))

    private val sharedHandler = object : PlatformHandler<GetLocaleData> {
        private val logger = LoggerFactory.getLogger(GetLocalePlugin::class.java)

        override fun execute(commandData: GetLocaleData, context: PluginExecutionContext): Boolean {
            val locale = context.pluginsdk.localization.getDeviceLocale()
            logger.info("Device locale: '$locale'")
            context.jsEngine.putEnv(commandData.envVar, locale)
            return false
        }
    }

    override val androidHandler: PlatformHandler<GetLocaleData> = sharedHandler
    override val vegaHandler: PlatformHandler<GetLocaleData> = sharedHandler
}
