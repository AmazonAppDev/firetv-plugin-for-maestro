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

package maestro.plugins.firetv.pushfile

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory
import java.io.File

data class PushFileData(
    val sources: List<String>,
    val destination: String,
)

/**
 * Plugin command: pushFile
 *
 * Pushes one or more local files to the connected device.
 *
 * YAML usage:
 *   - pushFile:
 *       source: "./path/to/local/file.txt"
 *       destination: "/sdcard/Download/file.txt"
 *
 *   - pushFile:
 *       source:
 *         - "./file1.txt"
 *         - "./file2.txt"
 *       destination: "/sdcard/Download/"
 */
class PushFilePlugin : CommandPlugin<PushFileData> {

    private val logger = LoggerFactory.getLogger(PushFilePlugin::class.java)

    override val commandName = "pushFile"
    override val commandClass = PushFileData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): PushFileData {
        if (yamlContent !is Map<*, *>) {
            throw PluginValidationException(
                "pushFile",
                "expects a map with 'source' and 'destination', got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        val source = yamlContent["source"]
            ?: throw PluginValidationException("pushFile", "missing required field 'source'")
        val sources = when (source) {
            is String -> listOf(source)
            is List<*> -> {
                val strings = source.filterIsInstance<String>()
                if (strings.isEmpty()) {
                    throw PluginValidationException("pushFile", "'source' list must contain at least one file path")
                }
                strings
            }
            else -> throw PluginValidationException("pushFile", "'source' must be a string or list of strings")
        }
        val destination = yamlContent["destination"] as? String
            ?: throw PluginValidationException("pushFile", "missing required field 'destination'")
        return PushFileData(sources = sources, destination = destination)
    }

    override fun evaluateScripts(commandData: PushFileData, jsEngine: JsEngine): PushFileData {
        return commandData.copy(
            sources = commandData.sources.map { it.evaluateScripts(jsEngine) },
            destination = commandData.destination.evaluateScripts(jsEngine),
        )
    }

    override fun getDescription(commandData: PushFileData): String {
        return if (commandData.sources.size == 1) {
            "Push file ${commandData.sources[0]} → ${commandData.destination}"
        } else {
            "Push ${commandData.sources.size} files → ${commandData.destination}"
        }
    }

    override val androidHandler = object : PlatformHandler<PushFileData> {
        override fun execute(commandData: PushFileData, context: PluginExecutionContext): Boolean {
            val sourceFiles = commandData.sources.map { File(it) }

            sourceFiles.forEach { file ->
                if (!file.exists()) {
                    throw RuntimeException("pushFile: source file does not exist: ${file.absolutePath}")
                }
            }

            logger.info("Pushing ${sourceFiles.size} file(s) → ${commandData.destination}")
            context.maestro.driver.pushFile(sourceFiles, commandData.destination)

            sourceFiles.forEach { file ->
                val destPath = if (sourceFiles.size > 1 || commandData.destination.endsWith("/")) {
                    "${commandData.destination.trimEnd('/')}/${file.name}"
                } else {
                    commandData.destination
                }
                val check = context.maestro.driver.shell("ls \"$destPath\"").trim()
                if (check.isEmpty() || check.contains("No such file")) {
                    throw RuntimeException("pushFile: verification failed — ${file.name} not found at $destPath")
                }
            }

            logger.info("${sourceFiles.size} file(s) pushed and verified on device")
            return false
        }
    }

    override val vegaHandler: PlatformHandler<PushFileData> = androidHandler
}
