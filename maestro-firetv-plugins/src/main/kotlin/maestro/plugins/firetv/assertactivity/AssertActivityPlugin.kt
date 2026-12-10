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

package maestro.plugins.firetv.assertactivity

import maestro.plugins.firetv.assertactivity.android_impl.AndroidAssertActivityHandler
import maestro.plugins.firetv.assertactivity.vega_impl.VegaAssertActivityHandler
import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginValidationException

data class AssertActivityData(
    val expected: String,
    val timeout: Long = DEFAULT_TIMEOUT_MS,
    val output: String? = null,
    val regex: Boolean = false,
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L
    }
}

/**
 * Plugin command: assertActivity
 *
 * Asserts the current foreground activity matches the expected value.
 *
 * YAML usage:
 *   - assertActivity:
 *       expected: "com.amazon.tv.launcher.ui.HomeActivity_vNext"
 *       timeout: 5000
 *
 *   - assertActivity:
 *       expected: "com.amazon.tv.launcher.ui.HomeActivity_vNext"
 *       optional: true
 *       output: ACTIVITY_RESULT
 *
 *   - assertActivity:
 *       expected: "com\\.amazon\\.tv\\.launcher\\..*"
 *       regex: true
 */
class AssertActivityPlugin : CommandPlugin<AssertActivityData> {

    override val commandName = "assertActivity"
    override val commandClass = AssertActivityData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): AssertActivityData {
        val data = when (yamlContent) {
            is Map<*, *> -> AssertActivityData(
                expected = yamlContent["expected"] as? String
                    ?: throw PluginValidationException("assertActivity", "Missing required 'expected' parameter"),
                timeout = (yamlContent["timeout"] as? Number)?.toLong() ?: AssertActivityData.DEFAULT_TIMEOUT_MS,
                output = yamlContent["output"] as? String,
                regex = yamlContent["regex"] as? Boolean ?: false,
            )
            is String -> AssertActivityData(expected = yamlContent)
            else -> throw PluginValidationException(
                "assertActivity",
                "expects a map with 'expected' or a string, got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        if (data.expected.isBlank()) {
            throw PluginValidationException("assertActivity", "'expected' cannot be blank")
        }
        return data
    }

    override fun getDescription(commandData: AssertActivityData): String {
        return "Assert activity ${commandData.expected}"
    }

    override fun evaluateScripts(commandData: AssertActivityData, jsEngine: JsEngine): AssertActivityData {
        return commandData.copy(
            expected = commandData.expected.evaluateScripts(jsEngine),
            output = commandData.output?.evaluateScripts(jsEngine),
        )
    }

    override val androidHandler: PlatformHandler<AssertActivityData> = AndroidAssertActivityHandler()
    override val vegaHandler: PlatformHandler<AssertActivityData> = VegaAssertActivityHandler()
}
