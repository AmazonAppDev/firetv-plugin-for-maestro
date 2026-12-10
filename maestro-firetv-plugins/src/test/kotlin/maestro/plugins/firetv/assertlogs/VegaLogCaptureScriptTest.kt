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
import maestro.plugins.firetv.shared.VegaLogCapture
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Runs the recording's real shell commands and script with bash on the build host, with a fake `loggingctl` that
 * prints a line every 50 ms in its default format, in a temporary directory. Needs bash, setsid, nohup and /proc
 * (Linux); skipped elsewhere.
 */
class VegaLogCaptureScriptTest {

    @TempDir
    lateinit var dir: Path

    /** The recording's directory, as /tmp/maestro-log-capture on the device. */
    private lateinit var capture: String
    private lateinit var fakeBin: File
    private val pids = mutableListOf<Int>()

    @BeforeEach
    fun setUp() {
        assumeTrue(File("/proc/self/cmdline").exists(), "needs /proc")
        assumeTrue(run("command -v bash setsid nohup seq", path = System.getenv("PATH")).lines().size >= 4, "needs bash, setsid, nohup, seq")
        capture = dir.resolve("maestro-log-capture").toString()
        fakeBin = dir.resolve("bin").toFile().apply { mkdirs() }
        fakeLoggingctl("i=0\nwhile :; do echo \"Nov 06 00:00:00.000000 tv daemon.info fake[1]: line \$i\"; i=\$((i+1)); sleep 0.05; done")
    }

    /** Replaces the fake `loggingctl` with a shell script whose body is [body]. */
    private fun fakeLoggingctl(body: String) {
        File(fakeBin, "loggingctl").apply {
            writeText("#!/bin/sh\n$body\n")
            setExecutable(true)
        }
    }

    @AfterEach
    fun tearDown() {
        // An assumption in setUp failed (no /proc, as on macOS) before anything was started: nothing to clean up.
        if (!::fakeBin.isInitialized) return
        for (pid in pids) run("kill -- -$pid 2>/dev/null; true", path = System.getenv("PATH"))
        // A fake loggingctl left over by a failed test; pkill -f runs without a shell, so it can't match its caller.
        ProcessBuilder("pkill", "-f", fakeBin.path).start().waitFor(5, TimeUnit.SECONDS)
    }

    private fun run(command: String, path: String = "${fakeBin.path}:${System.getenv("PATH")}"): String {
        val process = ProcessBuilder("bash", "-c", command).redirectErrorStream(true)
            .also { it.environment()["PATH"] = path }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(20, TimeUnit.SECONDS)) { "timed out: $command" }
        return output.trim() // as VDAClient does
    }

    private fun startRecording(path: String? = null): VegaLogCapture.Start =
        VegaLogCapture.parseStart(if (path == null) run(VegaLogCapture.startCommand(capture)) else run(VegaLogCapture.startCommand(capture), path))
            .also { start -> start.pid?.let { pids += it } }

    /** The bytes a read returned, without its size line and end marker. */
    private fun content(read: String) = read.substringAfter('\n').removeSuffix(VegaLogCapture.READ_END)

    private fun alive(pid: Int) = run("kill -0 $pid 2>/dev/null && echo yes || echo no", path = System.getenv("PATH")) == "yes"

    @Test
    fun `a recording starts, outlives the starting shell, records, and is read incrementally`() {
        val pid = startRecording().pid!!
        Thread.sleep(500)

        assertThat(alive(pid)).isTrue()
        assertThat(VegaLogCapture.parseStatus(run(VegaLogCapture.statusCommand(capture))))
            .isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.RUNNING, pid))
        val first = run(VegaLogCapture.readCommand(0, capture))
        val size = first.substringBefore('\n').removePrefix("size=").toLong()
        assertThat(size).isGreaterThan(0L)
        assertThat(first).endsWith(VegaLogCapture.READ_END)
        assertThat(content(first)).startsWith("Nov 06 00:00:00.000000 tv daemon.info fake[1]: line 0\n")
        assertThat(content(first).length.toLong()).isEqualTo(size)
        Thread.sleep(300)
        val next = run(VegaLogCapture.readCommand(size, capture))
        assertThat(content(next)).doesNotContain("line 0\n")
        assertThat(content(first) + content(next)).isEqualTo(File("$capture/capture.txt").readText().take((content(first) + content(next)).length))
        assertThat(next.substringBefore('\n').removePrefix("size=").toLong()).isGreaterThan(size)
    }

    @Test
    fun `the next start stops the previous recording, and the session's stop command deletes everything`() {
        val firstPid = startRecording().pid!!
        val secondPid = startRecording().pid!!

        assertThat(secondPid).isNotEqualTo(firstPid)
        assertThat(alive(firstPid)).isFalse()

        // The first recording's stop command must not touch the second one.
        run(VegaLogCapture.stopCommand(firstPid, capture))
        assertThat(alive(secondPid)).isTrue()
        assertThat(File("$capture/capture.txt").exists()).isTrue()

        run(VegaLogCapture.stopCommand(secondPid, capture))
        Thread.sleep(300)
        assertThat(alive(secondPid)).isFalse()
        assertThat(File(capture).exists()).isFalse()
        assertThat(VegaLogCapture.parseStatus(run(VegaLogCapture.statusCommand(capture))).state)
            .isEqualTo(VegaLogCapture.State.NONE)
    }

    @Test
    fun `without loggingctl the start reports no PID and the shell's error, and leaves nothing behind`() {
        val start = startRecording(path = "/usr/bin:/bin")

        assertThat(start.pid).isNull()
        assertThat(start.errors).contains("loggingctl")
        assertThat(File(capture).exists()).isFalse()
    }

    @Test
    fun `a loggingctl that exits at once fails the start with its error`() {
        fakeLoggingctl("echo \"Insufficient permissions\" >&2\nexit 1")

        val start = startRecording()

        assertThat(start.pid).isNull()
        assertThat(start.errors).contains("Insufficient permissions")
        assertThat(File(capture).exists()).isFalse()
    }

    @Test
    fun `a recording that stopped keeps its PID, so its session can tell it is its own`() {
        fakeLoggingctl("echo \"Nov 06 00:00:00.000000 tv daemon.info fake[1]: only line\"\nsleep 1.5")
        val pid = startRecording().pid!!
        Thread.sleep(3_500)

        assertThat(alive(pid)).isFalse()
        assertThat(VegaLogCapture.parseStatus(run(VegaLogCapture.statusCommand(capture))))
            .isEqualTo(VegaLogCapture.Status(VegaLogCapture.State.STOPPED, pid))
        assertThat(content(run(VegaLogCapture.readCommand(0, capture)))).contains("only line")
        run(VegaLogCapture.stopCommand(pid, capture))
        assertThat(File(capture).exists()).isFalse()
    }

    @Test
    fun `the session's stop command also ends a loggingctl whose recording shell died alone`() {
        val pid = startRecording().pid!!
        val loggingctl = File("$capture/capture.lc").readText().trim().toInt()
        run("kill -9 $pid", path = System.getenv("PATH"))
        Thread.sleep(300)
        assertThat(alive(loggingctl)).isTrue()

        run(VegaLogCapture.stopCommand(pid, capture))
        Thread.sleep(300)

        assertThat(alive(loggingctl)).isFalse()
        assertThat(File(capture).exists()).isFalse()
    }

    @Test
    fun `the recording is in a directory only its owner can enter`() {
        startRecording()
        Thread.sleep(300)

        assertThat(run("stat -c %a $capture", path = System.getenv("PATH"))).isEqualTo("700")
        assertThat(run("stat -c %a $capture/capture.txt", path = System.getenv("PATH"))).isEqualTo("600")
    }

    @Test
    fun `a symbolic link in the directory's place is refused and nothing is written through it`() {
        val elsewhere = dir.resolve("elsewhere").toFile().apply { mkdirs() }
        java.nio.file.Files.createSymbolicLink(File(capture).toPath(), elsewhere.toPath())

        val start = startRecording()

        assertThat(start.pid).isNull()
        assertThat(start.errors).contains("is not a directory of the shell user")
        assertThat(elsewhere.list()!!.toList()).isEmpty()
        run(VegaLogCapture.stopCommand(1, capture))
        assertThat(elsewhere.exists()).isTrue()
    }
}
