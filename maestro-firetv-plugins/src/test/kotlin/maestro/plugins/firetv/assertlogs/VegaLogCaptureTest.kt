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

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.DeviceInfo
import maestro.Maestro
import maestro.MaestroException
import maestro.TreeNode
import maestro.device.Platform
import maestro.drivers.VegaDriver
import maestro.plugins.PluginExecutionContext
import maestro.plugins.firetv.assertlogs.vega_impl.VegaAssertLogsHandler
import maestro.plugins.firetv.clearlogs.ClearLogsData
import maestro.plugins.firetv.clearlogs.VegaClearLogsHandler
import maestro.plugins.firetv.shared.TimestampCursorStore
import maestro.plugins.firetv.shared.VegaLogCapture
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * clearLogs and assertLogs on Vega devices with and without journalctl. The device outputs are the ones a Vega OS 2.0
 * user build prints in the Developer Mode Shell; like VDAClient, the fake trims every output.
 */
class VegaLogCaptureTest {

    /**
     * A Vega shell with one recording slot. Every journalctl command prints [journalctl]. The recording's PID file names
     * [pid] while it runs and [stoppedPid] after it stopped; [log] is what it has recorded; [statusOutput], when set,
     * replaces the status command's output. [commands] records every call.
     */
    private class Device(private val journalctl: String, var startOutput: String? = null) {
        val commands = mutableListOf<String>()
        var pid: Int? = null
        var stoppedPid: Int? = null
        var statusOutput: String? = null
        val log = StringBuilder()
        private var nextPid = 4000

        val driver: VegaDriver = mockk(relaxed = true) {
            every { deviceInfo() } returns DeviceInfo(Platform.VEGA, 1920, 1080, 1920, 1080)
            every { contentDescriptor(any()) } returns TreeNode()
            every { shell(any(), any()) } answers { answer(firstArg()).trim() }
        }

        private fun answer(cmd: String): String {
            commands += cmd
            return when {
                cmd == "date +%s" -> "1793830000"
                cmd.startsWith("journalctl") -> journalctl
                cmd == VegaLogCapture.statusCommand() -> statusOutput ?: when {
                    pid != null -> "running pid=$pid"
                    stoppedPid != null -> "stopped pid=$stoppedPid\nstopped after an hour"
                    else -> "none"
                }
                cmd == VegaLogCapture.startCommand() -> startOutput
                    ?: run { pid = ++nextPid; stoppedPid = null; log.clear(); "pid=$pid\nerrors=" }
                isRead(cmd) -> {
                    val offset = Regex("-gt (\\d+)").find(cmd)!!.groupValues[1].toInt()
                    "size=${log.length}\n" + (if (log.length > offset) log.substring(offset) else "") + VegaLogCapture.READ_END
                }
                else -> ""
            }
        }

        fun isRead(cmd: String) = cmd.contains("echo ${VegaLogCapture.READ_END}")

        fun reads() = commands.filter { isRead(it) }

        fun starts() = commands.count { it == VegaLogCapture.startCommand() }

        /** The recording stops by itself: its hour is up. */
        fun stop() {
            stoppedPid = pid
            pid = null
        }

        fun context() = PluginExecutionContext(
            maestro = Maestro(driver),
            jsEngine = mockk(relaxed = true),
            config = null,
            httpClient = null,
            screenshotsDir = null,
            insights = mockk(relaxed = true),
            lookupTimeoutMs = 0L,
            pluginsdk = mockk(relaxed = true),
            orchestration = mockk(relaxed = true),
        )
    }

    private companion object {
        /** What /bin/journalctl prints in the Developer Mode Shell, whatever its arguments. */
        const val JOURNALCTL_STUB = "\nWARNING: journalctl is not supported in developer mode shell. Please use " +
            "loggingctl instead.\n\nExample: 'loggingctl log -f' is equivalent to 'journalctl -f'.\n\n" +
            "See https://developer.amazon.com/docs/vega/latest/loggingctl.html for more details.\n\n" +
            "LoggingCTL 'log' commands\n\nLog viewing commands - query runtime logs generated on device\n\n" +
            "Usage: loggingctl log [OPTIONS]\n"
        const val JOURNALCTL = "systemd 250 (250.5+)\n+PAM +AUDIT +SELINUX -APPARMOR +IMA +SMACK +SECCOMP\n"

        /** loggingctl's default (short_concise) format. */
        fun line(message: String) =
            "Nov 05 22:08:56.503407 vega-tv daemon.info appmanager[936]: 1153 I $message\n"

        fun search(pattern: String, expectedMatches: Int = 1) =
            AssertLogsData(pattern = pattern, timeout = 0, expectedMatches = expectedMatches)
    }

    @Test
    fun `journalctl counts only when it prints a systemd version`() {
        assertThat(VegaLogCapture.isJournalctl(JOURNALCTL)).isTrue()
        assertThat(VegaLogCapture.isJournalctl(JOURNALCTL_STUB)).isFalse()
        assertThat(VegaLogCapture.isJournalctl("")).isFalse()
    }

    @Test
    fun `the recording follows the log from now, privately, in its own session, without single quotes`() {
        assertThat(VegaLogCapture.script).doesNotContain("#")
        assertThat(VegaLogCapture.script).doesNotContain("'")
        assertThat(VegaLogCapture.script).contains("loggingctl log -f -S now >> \$C.txt")
        assertThat(VegaLogCapture.startCommand()).startsWith("umask 077; D=/tmp/maestro-log-capture; C=\$D/capture; mkdir -m 700 \$D")
        assertThat(VegaLogCapture.startCommand()).contains("nohup setsid bash -c 'C=/tmp/maestro-log-capture/capture\n")
        for (command in listOf(
            VegaLogCapture.startCommand(), VegaLogCapture.stopCommand(1), VegaLogCapture.statusCommand(), VegaLogCapture.readCommand(0),
        )) {
            assertThat(command).contains("[ -d \$D ] && [ ! -L \$D ] && [ -O \$D ]")
        }
    }

    @Test
    fun `start and status output is read by key, also after VDAClient trimmed an empty first line`() {
        assertThat(VegaLogCapture.parseStart("pid=1234\nerrors=")).isEqualTo(VegaLogCapture.Start(1234, ""))
        // An empty PID line followed by errors, trimmed: the error line must not be taken for a PID.
        assertThat(VegaLogCapture.parseStart("pid=\nerrors=4096 x".trim())).isEqualTo(VegaLogCapture.Start(null, "4096 x"))
        assertThat(VegaLogCapture.parseStatus("running pid=77")).isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.RUNNING, 77))
        assertThat(VegaLogCapture.parseStatus("running pid=")).isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.RUNNING, null))
        assertThat(VegaLogCapture.parseStatus("stopped pid=12\nstopped at 16 MB"))
            .isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.STOPPED, 12, "stopped at 16 MB"))
        assertThat(VegaLogCapture.parseStatus("stopped").pid).isNull()
        assertThat(VegaLogCapture.parseStatus("none").state).isEqualTo(VegaLogCapture.State.NONE)
        assertThat(VegaLogCapture.parseStatus("error: device offline"))
            .isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.UNKNOWN, detail = "error: device offline"))
    }

    @Test
    fun `clearLogs starts a recording owned by the session, which stops and deletes it at close`() {
        val device = Device(JOURNALCTL_STUB)

        VegaClearLogsHandler().execute(ClearLogsData(), device.context())

        assertThat(device.commands).contains(VegaLogCapture.startCommand())
        assertThat(VegaLogCapture.owner(device.driver)).isEqualTo(VegaLogCapture.Owner(device.pid!!, byClearLogs = true))
        assertThat(TimestampCursorStore.get()).isEqualTo("1793830000")
        verify { device.driver.runOnClose("maestro-log-capture", VegaLogCapture.stopCommand(device.pid!!)) }
    }

    @Test
    fun `clearLogs records nothing on a device with journalctl`() {
        val device = Device(JOURNALCTL)

        VegaClearLogsHandler().execute(ClearLogsData(), device.context())

        assertThat(device.commands).doesNotContain(VegaLogCapture.startCommand())
    }

    @Test
    fun `clearLogs fails with loggingctl's error when the recording doesn't start`() {
        val device = Device(JOURNALCTL_STUB, startOutput = "pid=\nerrors=Insufficient permissions")

        val error = assertThrows<RuntimeException> { VegaClearLogsHandler().execute(ClearLogsData(), device.context()) }

        assertThat(error).hasMessageThat().contains("Insufficient permissions")
    }

    @Test
    fun `clearLogs quotes the device's answer when the start command didn't run`() {
        val device = Device(JOURNALCTL_STUB, startOutput = "error: closed")

        val error = assertThrows<RuntimeException> { VegaClearLogsHandler().execute(ClearLogsData(), device.context()) }

        assertThat(error).hasMessageThat().endsWith(": error: closed")
    }

    @Test
    fun `assertLogs finds lines in its own recording and counts each line once`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.log.append(line("Terminating package with id marker123")).append(line("Killing pkgId 'marker123'"))

        VegaAssertLogsHandler().execute(search("marker123", expectedMatches = 2), device.context())
        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("marker123", expectedMatches = 3), device.context())
        }

        assertThat(error).hasMessageThat().contains("found 2")
        assertThat(device.reads()).isNotEmpty()
    }

    @Test
    fun `each poll reads only the bytes recorded since the previous one`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.log.append(line("first"))
        val reader = VegaLogCapture.Reader(device.driver)

        assertThat(reader.read()).contains("first")
        val firstSize = device.log.length
        device.log.append(line("second"))
        val all = reader.read()

        assertThat(all).isEqualTo(device.log.toString())
        assertThat(device.reads().last()).contains("-gt $firstSize ]")
        assertThat(device.reads().last()).contains("tail -c +${firstSize + 1} ")
    }

    @Test
    fun `a line split across two reads is whole again`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        val marker = line("Killing pkgId 'marker123'")
        device.log.append(line("first")).append(marker, 0, marker.length - 10) // read while loggingctl writes the line
        val reader = VegaLogCapture.Reader(device.driver)

        assertThat(reader.read()).doesNotContain("marker123'")
        device.log.append(marker, marker.length - 10, marker.length).append(line("third"))

        assertThat(reader.read()).isEqualTo(device.log.toString())
    }

    @Test
    fun `a read cut short adds nothing and is read again`() {
        var output = "size=40\nNov 05 22:08:56.503407 vega-tv daemon.info"
        val driver = mockk<VegaDriver>(relaxed = true) { every { shell(any(), any()) } answers { output } }
        val reader = VegaLogCapture.Reader(driver)

        assertThat(reader.read()).isEmpty()
        output = "size=6\nwhole\n" + VegaLogCapture.READ_END
        assertThat(reader.read()).isEqualTo("whole\n")
        verify(exactly = 2) { driver.shell(VegaLogCapture.readCommand(0), any()) }
    }

    @Test
    fun `output that is not a recording read, such as a vda error, is never searched`() {
        val driver = mockk<VegaDriver>(relaxed = true) {
            every { shell(any(), any()) } returns "error: device unauthorized. Is Developer Mode on?"
        }

        assertThat(VegaLogCapture.Reader(driver).read()).isEmpty()
    }

    @Test
    fun `assertLogs never matches the text of the journalctl stub`() {
        // The stub's text contains "loggingctl"; before the recording, that made such patterns pass.
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.log.append(line("something else"))

        assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("loggingctl"), device.context())
        }
        assertThat(device.commands.filter { it.startsWith("journalctl") }).containsExactly(
            "journalctl --version 2>/dev/null", "journalctl --version 2>/dev/null",
        )
    }

    @Test
    fun `without a recording of its own assertLogs replaces another session's and its failure says what it searched`() {
        val device = Device(JOURNALCTL_STUB)
        device.pid = 999 // left running by another CLI run

        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("marker123"), device.context())
        }

        assertThat(device.starts()).isEqualTo(1)
        assertThat(device.pid).isNotEqualTo(999)
        assertThat(error).hasMessageThat().contains("no clearLogs recording was running for this session")
    }

    @Test
    fun `a recording that assertLogs started is reused, and the failure doesn't credit clearLogs`() {
        val device = Device(JOURNALCTL_STUB)
        assertThrows<MaestroException.AssertionFailure> { VegaAssertLogsHandler().execute(search("marker123"), device.context()) }
        device.log.append(line("Killing pkgId 'marker123'"))

        VegaAssertLogsHandler().execute(search("marker123"), device.context())
        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("other"), device.context())
        }

        assertThat(device.starts()).isEqualTo(1)
        assertThat(error).hasMessageThat().contains("clearLogs didn't run in this session")
    }

    @Test
    fun `a running recording without a readable PID is never taken for the session's own`() {
        val device = Device(JOURNALCTL_STUB)
        device.statusOutput = "running pid="

        assertThrows<MaestroException.AssertionFailure> { VegaAssertLogsHandler().execute(search("marker123"), device.context()) }

        assertThat(device.starts()).isEqualTo(1)
    }

    @Test
    fun `a stopped recording of its own is searched, not restarted`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.log.append(line("Killing pkgId 'marker123'"))
        device.stop()

        VegaAssertLogsHandler().execute(search("marker123"), device.context())
        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("other"), device.context())
        }

        assertThat(device.starts()).isEqualTo(1)
        assertThat(device.reads()).isNotEmpty()
        assertThat(error).hasMessageThat().contains("had stopped (stopped after an hour)")
    }

    @Test
    fun `a stopped recording of another session is replaced`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.pid = null
        device.stoppedPid = 4242

        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("marker123"), device.context())
        }

        assertThat(device.starts()).isEqualTo(2)
        assertThat(error).hasMessageThat().contains("had ended")
    }

    @Test
    fun `a status the device didn't answer keeps the session's recording and searches it`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.log.append(line("Killing pkgId 'marker123'"))
        device.statusOutput = "error: closed"

        VegaAssertLogsHandler().execute(search("marker123"), device.context())

        assertThat(device.starts()).isEqualTo(1)
        assertThat(device.commands.count { it == VegaLogCapture.statusCommand() }).isEqualTo(2) // asked once more
    }

    @Test
    fun `after a reboot ended the session's recording, assertLogs says to run clearLogs again`() {
        val device = Device(JOURNALCTL_STUB)
        VegaClearLogsHandler().execute(ClearLogsData(), device.context())
        device.pid = null // /tmp emptied by the reboot

        val error = assertThrows<MaestroException.AssertionFailure> {
            VegaAssertLogsHandler().execute(search("marker123"), device.context())
        }

        assertThat(error).hasMessageThat().contains("run clearLogs again after rebootDevice")
    }

    @Test
    fun `assertLogs searches the journal from the cursor on a device with journalctl`() {
        val device = Device(JOURNALCTL + line("marker123"))
        TimestampCursorStore.set("1793830000")

        VegaAssertLogsHandler().execute(search("marker123"), device.context())

        assertThat(device.commands).contains("journalctl --no-pager -q -S @1793830000")
        assertThat(device.reads()).isEmpty()
    }
}
