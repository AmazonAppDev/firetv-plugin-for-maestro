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

package maestro.plugins.firetv.configurewebcontent

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.webcontent.WebContentConfigParser

/** The parsed command: the path of the profile file, checked when the flow is parsed, or `null` for `configureWebContent: default`. */
data class ConfigureWebContentData(val profilePath: String? = null)

/**
 * Flow command `configureWebContent`: installs a web content profile on the Fire TV driver, or removes the installed
 * one with `configureWebContent: default`.
 *
 * A profile is a YAML file (its path is relative to the working directory; its keys are documented on
 * [WebContentConfigParser]) that tells the driver how to read the pages of the browser running on the device into
 * the view hierarchy: which DevTools sockets to scan, which pages to read, which extractor script to evaluate in
 * them, and how the extracted elements are placed among the native nodes. While a profile is installed the driver
 * augments every hierarchy with the pages, whether or not the flow carries the `androidWebViewHierarchy: devtools`
 * header; without a profile that header gives Maestro's standard DevTools behaviour. A profile lasts until
 * `configureWebContent: default` or the end of the flow; `runFlow` subflows share it.
 */
class ConfigureWebContentPlugin : CommandPlugin<ConfigureWebContentData> {

    override val commandName = "configureWebContent"
    override val commandClass = ConfigureWebContentData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): ConfigureWebContentData {
        val value = yamlContent as? String
            ?: throw PluginValidationException(
                commandName,
                "expects 'default' or a profile file path, got ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        if (value == "default") return ConfigureWebContentData()
        // A literal path is checked while the flow is parsed; a path with a ${...} reference only at execution.
        if (!value.contains("\${")) WebContentConfigParser.prevalidate(value)
        return ConfigureWebContentData(profilePath = value)
    }

    override fun evaluateScripts(commandData: ConfigureWebContentData, jsEngine: JsEngine): ConfigureWebContentData {
        val path = commandData.profilePath?.evaluateScripts(jsEngine)
        return commandData.copy(profilePath = path?.takeIf { it != "default" })
    }

    override fun getDescription(commandData: ConfigureWebContentData): String =
        "Configure web content: ${commandData.profilePath ?: "default"}"

    override val androidHandler = object : PlatformHandler<ConfigureWebContentData> {
        override fun execute(commandData: ConfigureWebContentData, context: PluginExecutionContext): Boolean {
            context.pluginsdk.webContent.configure(commandData.profilePath)
            return false
        }
    }
}
