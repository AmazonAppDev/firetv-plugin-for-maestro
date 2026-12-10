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

package maestro.plugins.firetv.assertlogs.vega_impl

import maestro.plugins.PluginExecutionContext
import maestro.plugins.firetv.assertlogs.AssertLogsData
import maestro.plugins.firetv.assertlogs.BaseAssertLogsHandler
import maestro.plugins.firetv.shared.VegaLogCapture
import org.slf4j.LoggerFactory

/**
 * Vega implementation. Where the device has journalctl, it searches the journal with -S @<epoch> (since)
 * timestamp scoping; one-shot loggingctl reads stop after the newest ~13 KB, so they are not used. In the
 * Developer Mode Shell of user builds journalctl is only a stub that points to loggingctl, so it searches what
 * [VegaLogCapture] has recorded since clearLogs, reading only the new bytes on each poll.
 *
 * streamOptions (logcat tag filters like "ScanObservable:I *:S") are NOT applicable on Vega. The equivalent
 * would be -t/-p flags, but the syntax is incompatible. If streamOptions is provided, a warning is logged.
 */
class VegaAssertLogsHandler : BaseAssertLogsHandler() {

    private val logger = LoggerFactory.getLogger(VegaAssertLogsHandler::class.java)

    override val platformName = "Vega"

    override fun logSource(commandData: AssertLogsData, cursor: String?, context: PluginExecutionContext): LogSource {
        if (commandData.streamOptions.isNotEmpty()) {
            logger.warn(
                "streamOptions '${commandData.streamOptions}' ignored on Vega — " +
                "logcat-style tag filters (e.g., 'Tag:I *:S') are Android-specific and not supported on Vega. " +
                "The full log will be searched instead. To filter by tag on Vega, use 'useRegex: true' with a " +
                "pattern that includes the tag name (e.g., pattern: 'ScanObservable.*your_message')."
            )
        }

        val driver = context.maestro.driver
        if (VegaLogCapture.hasJournalctl(driver)) return super.logSource(commandData, cursor, context)

        val owner = VegaLogCapture.owner(driver)
        val status = VegaLogCapture.status(driver)
        val startedBy = if (owner?.byClearLogs == false) "the first assertLogs of this session" else "clearLogs"
        var note = when {
            owner != null && status.pid == owner.pid && status.state == VegaLogCapture.State.RUNNING ->
                if (owner.byClearLogs) {
                    "This Vega device has no journalctl, so assertLogs searched the device log recorded since clearLogs"
                } else {
                    "This Vega device has no journalctl and clearLogs didn't run in this session, so assertLogs " +
                        "searched the device log recorded since its first call; run clearLogs before the steps you " +
                        "assert on"
                }
            owner != null && status.pid == owner.pid && status.state == VegaLogCapture.State.STOPPED ->
                "The device log recording that $startedBy started had stopped" +
                    (if (status.detail.isNotEmpty()) " (${status.detail})" else "") +
                    ", so assertLogs searched only what it recorded; run clearLogs closer to the steps you assert on"
            owner != null && status.state == VegaLogCapture.State.UNKNOWN ->
                "assertLogs could not check the device log recording that $startedBy started (the device answered: " +
                    "${status.detail}), so it searched what the recording holds"
            else -> {
                VegaLogCapture.start(driver, byClearLogs = false)
                if (owner != null) {
                    "The device log recording that $startedBy started had ended (the device restarted or another " +
                        "session replaced it), so assertLogs started a new one and searched only the lines logged " +
                        "since then; run clearLogs again after rebootDevice"
                } else {
                    "This Vega device has no journalctl and no clearLogs recording was running for this session, so " +
                        "assertLogs started one and searched only the lines logged since then; run clearLogs before " +
                        "the steps you assert on"
                }
            }
        }
        if (commandData.searchAll) note += "; searchAll can't reach earlier lines on this device"
        logger.info("AssertLogs Vega: $note")

        val reader = VegaLogCapture.Reader(driver)
        return LogSource(note) { reader.read() }
    }

    override fun buildCommand(commandData: AssertLogsData, cursor: String?): String {
        val parts = mutableListOf("journalctl", "--no-pager", "-q")

        cursor?.let {
            parts.add("-S")
            parts.add("@$it")
        }

        return parts.joinToString(" ")
    }
}
