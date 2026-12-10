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

package maestro.plugins.firetv.clearlogs

import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.firetv.shared.TimestampCursorStore
import maestro.plugins.firetv.shared.VegaLogCapture
import org.slf4j.LoggerFactory

data class ClearLogsData(
    val placeholder: Unit = Unit,  // No parameters — bare `- clearLogs` command
)

/**
 * Plugin command: clearLogs
 *
 * Records a timestamp cursor instead of deleting device logs.
 * Subsequent assertLogs calls will search only logs after this timestamp.
 * Device logs are preserved for post-mortem debugging. On a Vega device without journalctl (the
 * Developer Mode Shell of user builds) it also starts recording the log, which assertLogs then searches.
 *
 * YAML usage:
 *   - clearLogs
 */
class ClearLogsPlugin : CommandPlugin<ClearLogsData> {

    override val commandName = "clearLogs"
    override val commandClass = ClearLogsData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): ClearLogsData {
        return ClearLogsData()
    }

    override fun getDescription(commandData: ClearLogsData): String {
        return "Clear logs (timestamp cursor)"
    }

    // Android: get device timestamp in logcat -T format
    override val androidHandler = AndroidClearLogsHandler()

    // Vega: get device timestamp in journalctl -S format; record the log where journalctl is missing
    override val vegaHandler = VegaClearLogsHandler()
}

class AndroidClearLogsHandler : PlatformHandler<ClearLogsData> {
    private val logger = LoggerFactory.getLogger(AndroidClearLogsHandler::class.java)

    override fun execute(commandData: ClearLogsData, context: PluginExecutionContext): Boolean {
        // Get device timestamp in logcat -T compatible format: "MM-dd HH:mm:ss.000"
        val timestamp = context.maestro.driver.shell("date '+%m-%d %H:%M:%S.000'").trim()
        TimestampCursorStore.set(timestamp)
        logger.info("ClearLogs: recorded Android timestamp cursor: $timestamp")
        return false // No UI mutation
    }
}

class VegaClearLogsHandler : PlatformHandler<ClearLogsData> {
    private val logger = LoggerFactory.getLogger(VegaClearLogsHandler::class.java)

    override fun execute(commandData: ClearLogsData, context: PluginExecutionContext): Boolean {
        val driver = context.maestro.driver
        // Get device epoch seconds for journalctl -S @<epoch>
        val timestamp = driver.shell("date +%s").trim()
        TimestampCursorStore.set(timestamp)
        logger.info("ClearLogs: recorded Vega timestamp cursor: $timestamp")
        // Without journalctl, assertLogs can only search lines recorded from here on.
        if (!VegaLogCapture.hasJournalctl(driver)) {
            VegaLogCapture.start(driver, byClearLogs = true)
            logger.info("ClearLogs: journalctl is not available on this device; recording the log with loggingctl")
        }
        return false // No UI mutation
    }
}
