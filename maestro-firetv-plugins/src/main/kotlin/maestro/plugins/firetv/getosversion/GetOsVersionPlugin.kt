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

package maestro.plugins.firetv.getosversion

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class GetOsVersionData(
    val envVar: String = DEFAULT_ENV_VAR,
) {
    companion object {
        const val DEFAULT_ENV_VAR = "DEVICE_OS"
    }
}

/**
 * Plugin command: getOsVersion
 *
 * Reads the device's OS version via the driver's existing per-platform detection and stores it in a
 * flow variable (default DEVICE_OS), so later steps and device-aware constants can resolve by OS.
 * FireOSDriver checks `ro.build.version.fireos` then falls back to `ro.system.build.version.release`;
 * VegaDriver reports its detected Vega version.
 *
 * YAML usage:
 *   - getOsVersion
 *   - getOsVersion:
 *       envVar: DEVICE_OS
 */
class GetOsVersionPlugin : CommandPlugin<GetOsVersionData> {

    override val commandName = "getOsVersion"
    override val commandClass = GetOsVersionData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): GetOsVersionData {
        return when (yamlContent) {
            null -> GetOsVersionData()
            is Map<*, *> -> GetOsVersionData(
                envVar = yamlContent["envVar"] as? String ?: GetOsVersionData.DEFAULT_ENV_VAR,
            )
            else -> throw PluginValidationException(
                "getOsVersion",
                "expects nothing or a map with 'envVar', got: ${yamlContent::class.simpleName}"
            )
        }
    }

    override fun getDescription(commandData: GetOsVersionData): String =
        "Read device OS version into '${commandData.envVar}'"

    override fun evaluateScripts(commandData: GetOsVersionData, jsEngine: JsEngine): GetOsVersionData =
        commandData.copy(envVar = commandData.envVar.evaluateScripts(jsEngine))

    private val sharedHandler = object : PlatformHandler<GetOsVersionData> {
        private val logger = LoggerFactory.getLogger(GetOsVersionPlugin::class.java)

        override fun execute(commandData: GetOsVersionData, context: PluginExecutionContext): Boolean {
            val version = context.maestro.driver.osVersion?.trim().orEmpty()
            logger.info("Device OS version: '$version'")
            context.jsEngine.putEnv(commandData.envVar, version)
            return false
        }
    }

    override val androidHandler: PlatformHandler<GetOsVersionData> = sharedHandler
    override val vegaHandler: PlatformHandler<GetOsVersionData> = sharedHandler
}
