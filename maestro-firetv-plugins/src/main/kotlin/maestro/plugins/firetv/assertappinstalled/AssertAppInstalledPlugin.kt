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

package maestro.plugins.firetv.assertappinstalled

import maestro.plugins.firetv.assertappinstalled.android_impl.AndroidAssertAppInstalledHandler
import maestro.plugins.firetv.assertappinstalled.vega_impl.VegaAssertAppInstalledHandler
import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginValidationException

data class AssertAppInstalledData(
    val appId: String,
    val timeout: Long = DEFAULT_TIMEOUT_MS,
    val output: String? = null,
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L
    }
}

/**
 * Plugin command: assertAppInstalled
 *
 * Asserts that the given app/package is installed on the device. Works on both Android/FireOS
 * (`pm list packages`) and Vega (`vpm list packages`). Fails the flow when the app is not installed;
 * set `output` to capture the boolean result instead of branching on the assertion.
 *
 * YAML usage:
 *   - assertAppInstalled:
 *       appId: "com.amazon.tv.launcher"
 *       timeout: 5000
 *
 *   - assertAppInstalled: "com.example.tvapp"
 *
 *   - assertAppInstalled:
 *       appId: "com.example.maybe"
 *       optional: true
 *       output: APP_PRESENT
 */
class AssertAppInstalledPlugin : CommandPlugin<AssertAppInstalledData> {

    override val commandName = "assertAppInstalled"
    override val commandClass = AssertAppInstalledData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): AssertAppInstalledData {
        val data = when (yamlContent) {
            is Map<*, *> -> AssertAppInstalledData(
                appId = (yamlContent["appId"] ?: yamlContent["packageName"]) as? String
                    ?: throw PluginValidationException("assertAppInstalled", "Missing required 'appId' parameter"),
                timeout = (yamlContent["timeout"] as? Number)?.toLong() ?: AssertAppInstalledData.DEFAULT_TIMEOUT_MS,
                output = yamlContent["output"] as? String,
            )
            is String -> AssertAppInstalledData(appId = yamlContent)
            else -> throw PluginValidationException(
                "assertAppInstalled",
                "expects a map with 'appId' or a string, got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        if (data.appId.isBlank()) {
            throw PluginValidationException("assertAppInstalled", "'appId' cannot be blank")
        }
        return data
    }

    override fun getDescription(commandData: AssertAppInstalledData): String {
        return "Assert app ${commandData.appId} is installed"
    }

    override fun evaluateScripts(commandData: AssertAppInstalledData, jsEngine: JsEngine): AssertAppInstalledData {
        return commandData.copy(
            appId = commandData.appId.evaluateScripts(jsEngine),
            output = commandData.output?.evaluateScripts(jsEngine),
        )
    }

    override val androidHandler: PlatformHandler<AssertAppInstalledData> = AndroidAssertAppInstalledHandler()
    override val vegaHandler: PlatformHandler<AssertAppInstalledData> = VegaAssertAppInstalledHandler()
}
