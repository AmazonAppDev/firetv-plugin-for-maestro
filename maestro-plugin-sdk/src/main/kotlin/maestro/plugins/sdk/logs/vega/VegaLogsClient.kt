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

package maestro.plugins.sdk.logs.vega

import maestro.Maestro
import maestro.plugins.sdk.logs.LogsClientInterface
import org.slf4j.LoggerFactory

/**
 * Vega logs client — journald's runtime journal file size. VDA reports no exit codes, so every set checks that
 * journald restarted and reads the size back.
 */
class VegaLogsClient internal constructor(
    private val maestro: Maestro,
) : LogsClientInterface {

    private val logger = LoggerFactory.getLogger(VegaLogsClient::class.java)

    private companion object {
        // journald raises smaller files to 512 KB.
        const val MIN_VEGA_BUFFER_SIZE_KB = 512

        // The journal is in RAM, and journald keeps up to twice this size.
        const val MAX_VEGA_BUFFER_SIZE_KB = 32 * 1024

        const val JOURNALD_DROP_IN_DIR = "/run/systemd/journald.conf.d"

        // zz- sorts after the image's drop-ins, so this value wins.
        const val JOURNALD_DROP_IN = "$JOURNALD_DROP_IN_DIR/zz-maestro-log-buffer.conf"
        const val SMACK_DROP_IN_DIR = "/run/systemd/system/systemd-journald.service.d"
        const val SMACK_DROP_IN = "$SMACK_DROP_IN_DIR/zz-maestro-smack.conf"

        // No pager: it hangs on PTY-only shells.
        const val CAT_CONFIG = "SYSTEMD_PAGER=cat systemd-analyze cat-config systemd/journald.conf"

        // Modes are explicit because the shell's umask is 0. Of the labels that can open /dev/kmsg, only this one keeps
        // new journal files labelled System::Log.
        const val ADD_SMACK_LABEL = "mkdir -m 755 -p $SMACK_DROP_IN_DIR && " +
            "printf '[Service]\\nSmackProcessLabel=System::Privileged\\n' > $SMACK_DROP_IN && " +
            "chmod 644 $SMACK_DROP_IN && systemctl daemon-reload"

        // The running journald keeps the label; later restarts get the default one.
        const val REMOVE_SMACK_LABEL = "rm -f $SMACK_DROP_IN && systemctl daemon-reload"
        const val WRITE_SIZE_DROP_IN = "mkdir -m 755 -p $JOURNALD_DROP_IN_DIR && " +
            "printf '[Journal]\\nRuntimeMaxFileSize=%dK\\n' > $JOURNALD_DROP_IN && chmod 644 $JOURNALD_DROP_IN"
        const val REMOVE_SIZE_DROP_IN = "rm -f $JOURNALD_DROP_IN"

        // journald reads its config only at startup; the rotate applies the new size at once.
        const val RESTART_JOURNALD = "systemctl restart systemd-journald && journalctl --rotate"
        const val JOURNALD_PID = "systemctl show -p MainPID --value systemd-journald"
        const val UID_CMD = "id -u"

        val RUNTIME_MAX_FILE_SIZE_REGEX = """^\s*RuntimeMaxFileSize\s*=\s*(\d+)\s*([KMG]?)"""
            .toRegex(setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
        val READ_KMSG_REGEX = """^\s*ReadKMsg\s*=\s*(\S+)"""
            .toRegex(setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
    }

    override fun setBufferSize(sizeKb: Int) {
        require(sizeKb in MIN_VEGA_BUFFER_SIZE_KB..MAX_VEGA_BUFFER_SIZE_KB) {
            "Log buffer size must be $MIN_VEGA_BUFFER_SIZE_KB to $MAX_VEGA_BUFFER_SIZE_KB KB on Vega, got $sizeKb"
        }

        val config = maestro.driver.shell(CAT_CONFIG)
        val previousKb = configuredSizeKb(config)
        if (previousKb == sizeKb) {
            logger.info("Log buffer size is already $sizeKb KB")
            return
        }
        // The drop-ins under /run/systemd and systemctl need root, which the Developer Mode Shell of user builds lacks.
        val uid = maestro.driver.shell(UID_CMD).trim()
        if (uid != "0") {
            throw UnsupportedOperationException(
                "Setting the log buffer size on Vega needs a root shell, and this one runs as uid $uid: it can't " +
                    "write journald's config under /run/systemd or restart journald"
            )
        }

        // A restarted journald can't open /dev/kmsg under its default SMACK label; this label keeps kernel logs.
        val needsLabel = readsKernelMessages(config)
        var pid: String? = null
        val output = try {
            if (needsLabel) maestro.driver.shell(ADD_SMACK_LABEL)
            maestro.driver.shell(WRITE_SIZE_DROP_IN.format(sizeKb))
            pid = journaldPid()
            maestro.driver.shell(RESTART_JOURNALD).trim()
        } catch (e: Exception) {
            // Only when journald provably didn't restart. Best effort: the connection may be gone.
            runCatching { if (pid == null || journaldPid() == pid) restoreSizeDropIn(config, previousKb) }
            throw e
        } finally {
            // Also when a step throws, so no later journald restart picks up the label.
            if (needsLabel) maestro.driver.shell(REMOVE_SMACK_LABEL)
        }

        val detail = if (output.isNotEmpty()) ": $output" else ""
        if (journaldPid() == pid) {
            restoreSizeDropIn(config, previousKb)
            throw RuntimeException("journald didn't restart after setting $sizeKb KB$detail")
        }
        val actualKb = getBufferSize()
        if (actualKb != sizeKb) {
            throw RuntimeException("Log buffer size is $actualKb KB after setting $sizeKb KB$detail")
        }
        logger.info("Log buffer size set to $sizeKb KB")
    }

    override fun getBufferSize(): Int = configuredSizeKb(maestro.driver.shell(CAT_CONFIG))
        ?: throw RuntimeException(
            "journald's config sets no RuntimeMaxFileSize; this image uses journald's computed default"
        )

    private fun journaldPid(): String = maestro.driver.shell(JOURNALD_PID).trim()

    // journald still runs the earlier config; restoring the drop-in stops a retry skipping the restart.
    private fun restoreSizeDropIn(config: String, previousKb: Int?) {
        maestro.driver.shell(
            if (JOURNALD_DROP_IN in config) WRITE_SIZE_DROP_IN.format(previousKb) else REMOVE_SIZE_DROP_IN
        )
    }

    // The last value wins, as in journald.
    private fun configuredSizeKb(config: String): Int? {
        val (value, unit) = RUNTIME_MAX_FILE_SIZE_REGEX.findAll(config).lastOrNull()?.destructured ?: return null
        return when (unit.uppercase()) {
            "G" -> value.toInt() * 1024 * 1024
            "M" -> value.toInt() * 1024
            "K" -> value.toInt()
            else -> value.toInt() / 1024
        }
    }

    // ReadKMsg defaults to yes.
    private fun readsKernelMessages(config: String): Boolean {
        val value = READ_KMSG_REGEX.findAll(config).lastOrNull()?.groupValues?.get(1)
        return value == null || value.lowercase() !in setOf("no", "false", "0", "off")
    }
}
