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

package maestro.plugins.firetv.assertlogs

import com.fasterxml.jackson.core.JsonLocation
import maestro.MaestroException
import maestro.js.JsEngine
import maestro.orchestra.util.Env.evaluateScripts
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.utils.MaestroTimer
import maestro.plugins.firetv.assertlogs.android_impl.AndroidAssertLogsHandler
import maestro.plugins.firetv.assertlogs.vega_impl.VegaAssertLogsHandler
import maestro.plugins.firetv.shared.LogMatchUtils
import maestro.plugins.firetv.shared.TimestampCursorStore
import org.slf4j.LoggerFactory

data class AssertLogsData(
    val pattern: String,
    val timeout: Long = DEFAULT_TIMEOUT_MS,
    val useRegex: Boolean = false,
    val expectedMatches: Int = 1,
    val searchAll: Boolean = false,
    val streamOptions: String = "",
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
    }
}

/**
 * Plugin command: assertLogs
 *
 * Searches device logs for a pattern, scoped to logs since the last clearLogs call.
 * Uses timestamp cursor instead of destructive log clearing.
 *
 * YAML usage:
 *   - assertLogs:
 *       pattern: "MediaCodecLogger.*bitrateInKbps"
 *       timeout: 20000
 *       useRegex: true
 *
 *   # With logcat tag filtering:
 *   - assertLogs:
 *       pattern: "ScanObservable"
 *       streamOptions: "ScanObservable:I *:S"
 *
 *   # Search full log (ignore cursor):
 *   - assertLogs:
 *       pattern: "some pattern"
 *       searchAll: true
 */
class AssertLogsPlugin : CommandPlugin<AssertLogsData> {

    override val commandName = "assertLogs"
    override val commandClass = AssertLogsData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): AssertLogsData {
        val data = when (yamlContent) {
            is Map<*, *> -> AssertLogsData(
                pattern = yamlContent["pattern"] as? String
                    ?: throw PluginValidationException("assertLogs", "Missing required 'pattern' parameter"),
                timeout = (yamlContent["timeout"] as? Number)?.toLong() ?: AssertLogsData.DEFAULT_TIMEOUT_MS,
                useRegex = yamlContent["useRegex"] as? Boolean ?: false,
                expectedMatches = (yamlContent["expectedMatches"] as? Number)?.toInt() ?: 1,
                searchAll = yamlContent["searchAll"] as? Boolean ?: false,
                streamOptions = yamlContent["streamOptions"] as? String ?: "",
            )
            else -> throw PluginValidationException(
                "assertLogs",
                "expects a map with 'pattern', got: ${yamlContent?.let { it::class.simpleName } ?: "null"}"
            )
        }
        // Validate at parse time
        if (data.pattern.isEmpty()) {
            throw PluginValidationException("assertLogs", "'pattern' cannot be empty")
        }
        if (data.expectedMatches <= 0) {
            throw PluginValidationException("assertLogs", "'expectedMatches' must be greater than 0")
        }
        return data
    }

    override fun getDescription(commandData: AssertLogsData): String {
        return buildString {
            append("Assert logs: '${commandData.pattern}'")
            if (commandData.expectedMatches > 1) append(" (${commandData.expectedMatches}x)")
            if (commandData.streamOptions.isNotEmpty()) append(" [${commandData.streamOptions}]")
        }
    }

    override fun evaluateScripts(commandData: AssertLogsData, jsEngine: JsEngine): AssertLogsData {
        return commandData.copy(
            pattern = commandData.pattern.evaluateScripts(jsEngine),
            streamOptions = commandData.streamOptions.evaluateScripts(jsEngine),
        )
    }

    override val androidHandler: PlatformHandler<AssertLogsData> = AndroidAssertLogsHandler()
    override val vegaHandler: PlatformHandler<AssertLogsData> = VegaAssertLogsHandler()
}

/**
 * Shared retry-loop, match-count, and error-throwing logic for assertLogs.
 * Subclasses implement buildCommand() for platform-specific log retrieval, or logSource() when reading the log takes
 * more than one command.
 */
abstract class BaseAssertLogsHandler : PlatformHandler<AssertLogsData> {

    private val logger = LoggerFactory.getLogger(this::class.java)

    protected abstract val platformName: String

    protected abstract fun buildCommand(commandData: AssertLogsData, cursor: String?): String

    /**
     * The log text to search, read again on every poll, and a [note] added to the failure message to say what was
     * searched (null: the log since `clearLogs`, read the usual way).
     */
    protected class LogSource(val note: String? = null, val read: () -> String)

    /** Runs [buildCommand]'s command on every poll; a platform overrides this when one command is not enough. */
    protected open fun logSource(commandData: AssertLogsData, cursor: String?, context: PluginExecutionContext): LogSource {
        val command = buildCommand(commandData, cursor)
        logger.info("AssertLogs $platformName: searching with command: $command")
        return LogSource { context.maestro.driver.shell(command) }
    }

    override fun execute(commandData: AssertLogsData, context: PluginExecutionContext): Boolean {
        val cursor = if (commandData.searchAll) null else TimestampCursorStore.get()
        val source = logSource(commandData, cursor, context)

        val compiledRegex = if (commandData.useRegex) commandData.pattern.toRegex() else null
        var lastMatchCount = 0

        fun logsContainPattern(): Boolean {
            val logText = source.read()
            lastMatchCount = LogMatchUtils.countMatches(logText, commandData.pattern, compiledRegex)
            logger.debug("AssertLogs: found $lastMatchCount/${commandData.expectedMatches} matches")
            return lastMatchCount >= commandData.expectedMatches
        }

        // Check once right away: retryUntilTrue sleeps before every attempt, including its first.
        val result = runCatching { logsContainPattern() }.getOrDefault(false) ||
            MaestroTimer.retryUntilTrue(commandData.timeout, 1000) { logsContainPattern() }

        if (result) {
            logger.info("AssertLogs: pattern '${commandData.pattern}' found ($lastMatchCount matches)")
            return false
        }

        val message = "Log pattern '${commandData.pattern}' not found. Expected ${commandData.expectedMatches} matches, " +
            "found $lastMatchCount within ${commandData.timeout}ms" + (source.note?.let { ". $it" } ?: "")
        throw MaestroException.AssertionFailure(message, context.maestro.viewHierarchy().root, message)
    }
}
