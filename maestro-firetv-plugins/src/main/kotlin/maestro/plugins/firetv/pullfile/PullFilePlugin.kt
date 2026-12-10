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

package maestro.plugins.firetv.pullfile

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import org.slf4j.LoggerFactory
import java.io.File

data class PullFileData(
    val source: String,
    val destination: String,
)

/**
 * Plugin command: pullFile
 *
 * Pulls a file from the connected device to the local machine.
 *
 * YAML usage:
 *   - pullFile:
 *       source: "/sdcard/logs/crash.log"
 *       destination: "./artifacts/crash.log"
 */
class PullFilePlugin : CommandPlugin<PullFileData> {

    private val logger = LoggerFactory.getLogger(PullFilePlugin::class.java)

    override val commandName = "pullFile"
    override val commandClass = PullFileData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): PullFileData {
        if (yamlContent !is Map<*, *>) {
            throw PluginValidationException(
                "pullFile",
                "expects a map with 'source' and 'destination', got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        val source = yamlContent["source"] as? String
            ?: throw PluginValidationException("pullFile", "missing required field 'source' (device path)")
        val destination = yamlContent["destination"] as? String
            ?: throw PluginValidationException("pullFile", "missing required field 'destination' (local path)")
        return PullFileData(source = source, destination = destination)
    }

    override fun evaluateScripts(commandData: PullFileData, jsEngine: JsEngine): PullFileData {
        return commandData.copy(
            source = commandData.source.evaluateScripts(jsEngine),
            destination = commandData.destination.evaluateScripts(jsEngine),
        )
    }

    override fun getDescription(commandData: PullFileData): String {
        return "Pull file ${commandData.source} → ${commandData.destination}"
    }

    override val androidHandler = object : PlatformHandler<PullFileData> {
        override fun execute(commandData: PullFileData, context: PluginExecutionContext): Boolean {
            logger.info("Pulling ${commandData.source} → ${commandData.destination}")

            val check = context.maestro.driver.shell("ls \"${commandData.source}\"").trim()
            if (check.isEmpty() || check.contains("No such file")) {
                throw RuntimeException("pullFile: source file not found on device: ${commandData.source}")
            }

            val success = try {
                context.maestro.driver.pullFile(commandData.source, commandData.destination)
            } catch (e: Exception) {
                throw RuntimeException("pullFile: failed to pull ${commandData.source} from device: ${e.message}", e)
            }

            val pulled = File(commandData.destination)
            if (!success || pulled.length() == 0L) {
                throw RuntimeException("pullFile: file transfer failed or file is empty at ${commandData.destination}")
            }

            logger.info("File pulled and verified locally (${pulled.length()} bytes)")
            return false
        }
    }

    override val vegaHandler: PlatformHandler<PullFileData> = androidHandler
}
