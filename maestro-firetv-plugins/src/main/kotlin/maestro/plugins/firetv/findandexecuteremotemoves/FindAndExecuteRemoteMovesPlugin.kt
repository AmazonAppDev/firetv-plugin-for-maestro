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

package maestro.plugins.firetv.findandexecuteremotemoves

import maestro.plugins.firetv.shared.resolveLocalizedQuery
import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class FindAndExecuteRemoteMovesData(
    val source: String? = null,
    val destination: String,
)

class FindAndExecuteRemoteMovesPlugin : CommandPlugin<FindAndExecuteRemoteMovesData> {

    override val commandName = "findAndExecuteRemoteMoves"
    override val commandClass = FindAndExecuteRemoteMovesData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): FindAndExecuteRemoteMovesData {
        val map = yamlContent as? Map<*, *>
            ?: throw PluginValidationException("findAndExecuteRemoteMoves", "Expected a map with destination")

        val destination = map["destination"] as? String
            ?: throw PluginValidationException("findAndExecuteRemoteMoves", "Missing required 'destination' parameter")
        if (destination.isBlank()) {
            throw PluginValidationException("findAndExecuteRemoteMoves", "'destination' cannot be blank")
        }

        return FindAndExecuteRemoteMovesData(
            source = map["source"] as? String,
            destination = destination,
        )
    }

    override fun evaluateScripts(commandData: FindAndExecuteRemoteMovesData, jsEngine: JsEngine): FindAndExecuteRemoteMovesData {
        val evaluated = commandData.copy(
            source = commandData.source?.evaluateScripts(jsEngine),
            destination = commandData.destination.evaluateScripts(jsEngine),
        )
        // Re-check post-JS-evaluation: parseCommand catches statically-blank
        // YAML at compile time, but a `${…}` expression can still resolve to "" at runtime.
        if (evaluated.destination.isBlank()) {
            throw PluginValidationException("findAndExecuteRemoteMoves", "'destination' cannot be blank")
        }
        return evaluated
    }

    override fun getDescription(commandData: FindAndExecuteRemoteMovesData): String {
        return "Find and execute remote moves${commandData.source?.let { " from $it" } ?: ""} to ${commandData.destination}"
    }

    override val defaultHandler = object : PlatformHandler<FindAndExecuteRemoteMovesData> {
        private val logger = LoggerFactory.getLogger(FindAndExecuteRemoteMovesPlugin::class.java)

        override fun execute(commandData: FindAndExecuteRemoteMovesData, context: PluginExecutionContext): Boolean {
            logger.warn("This Plugin is on the path of deprecation.")
            logger.info("Find and execute remote moves${commandData.source?.let { " from $it" } ?: ""} to ${commandData.destination}")

            // Translate source/destination to match the device's current locale
            val localization = context.pluginsdk.localization
            val resolvedSource = commandData.source?.takeIf { it.isNotBlank() }
                ?.let { resolveLocalizedQuery(localization, it) }
            val resolvedDestination = resolveLocalizedQuery(localization, commandData.destination)

            val uiNavigatorUtil = UINavigatorUtil()

            uiNavigatorUtil.buildGrid(context.maestro.driver, context.pluginsdk.ui)
            // Wrap the util call so lookup failures surface with the user's
            // original text — the resolved patterns can be opaque alternations.
            val moves = try {
                uiNavigatorUtil.calculateMoves(resolvedSource, resolvedDestination, false)
            } catch (e: RuntimeException) {
                throw RuntimeException(
                    "findAndExecuteRemoteMoves${commandData.source?.let { " from \"$it\"" } ?: ""} " +
                        "to \"${commandData.destination}\" failed: ${e.message}",
                    e,
                )
            }

            moves.forEach { keyCode ->
                context.maestro.driver.pressKey(keyCode)
            }

            return true
        }
    }
}
