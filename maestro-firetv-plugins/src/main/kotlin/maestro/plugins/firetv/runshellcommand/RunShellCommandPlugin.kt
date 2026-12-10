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

package maestro.plugins.firetv.runshellcommand

import com.fasterxml.jackson.core.JsonLocation
import maestro.amazon.ShellRedaction
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.utils.MaestroTimer
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory

data class RunShellCommandData(
    val command: String,
    val outputKey: String? = null,
    val timeout: Long? = null,
    val expectResponse: Boolean = true,
)

class RunShellCommandPlugin : CommandPlugin<RunShellCommandData> {

    override val commandName = "runShellCommand"
    override val commandClass = RunShellCommandData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): RunShellCommandData {
        return when (yamlContent) {
            is Map<*, *> -> RunShellCommandData(
                command = yamlContent["command"] as? String
                    ?: throw PluginValidationException("runShellCommand", "Missing required 'command' parameter"),
                outputKey = yamlContent["outputKey"] as? String,
                timeout = (yamlContent["timeout"] as? Number)?.toLong(),
                expectResponse = yamlContent["expectResponse"] as? Boolean ?: true,
            )
            is String -> RunShellCommandData(command = yamlContent)
            else -> throw PluginValidationException(
                "runShellCommand",
                "expects a map with 'command' or a string command, got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
    }

    override fun getDescription(commandData: RunShellCommandData): String {
        val saveStr = commandData.outputKey?.let { " and save output to '$it'" } ?: ""
        val timeoutStr = commandData.timeout?.let { " with timeout $it ms" } ?: ""
        return "Run shell command: ${commandData.command}$saveStr$timeoutStr"
    }

    override fun evaluateScripts(commandData: RunShellCommandData, jsEngine: JsEngine): RunShellCommandData {
        return commandData.copy(
            command = commandData.command.evaluateScripts(jsEngine),
            outputKey = commandData.outputKey?.evaluateScripts(jsEngine),
        )
    }

    private val sharedHandler = object : PlatformHandler<RunShellCommandData> {
        private val logger = LoggerFactory.getLogger(RunShellCommandPlugin::class.java)

        override fun execute(commandData: RunShellCommandData, context: PluginExecutionContext): Boolean {
            logger.info("Running shell command: ${ShellRedaction.redact(commandData.command)}")

            val cmdOutput = if (commandData.timeout != null) {
                MaestroTimer.withTimeout(commandData.timeout) {
                    context.maestro.driver.shell(commandData.command, commandData.expectResponse)
                }
            } else {
                context.maestro.driver.shell(commandData.command, commandData.expectResponse)
            }

            cmdOutput?.let { nonNullOutput ->
                commandData.outputKey?.let { outputKey ->
                    context.jsEngine.putEnv(outputKey, nonNullOutput)
                }
            }

            return true
        }
    }

    override val androidHandler: PlatformHandler<RunShellCommandData> = sharedHandler
    override val vegaHandler: PlatformHandler<RunShellCommandData> = sharedHandler
}
