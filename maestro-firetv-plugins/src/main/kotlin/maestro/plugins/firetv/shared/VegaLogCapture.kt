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

package maestro.plugins.firetv.shared

import maestro.Driver
import maestro.amazon.vega.VegaConstants
import maestro.drivers.VegaDriver
import org.slf4j.LoggerFactory
import java.util.WeakHashMap

/**
 * Records the Vega device log for `clearLogs` and `assertLogs` on devices where `journalctl` can't read it.
 *
 * In the Developer Mode Shell of Vega user builds `journalctl` is a stub that points to `loggingctl`, and a one-shot
 * `loggingctl log` read returns only the newest ~13 KB of the log, whatever `--since` and `--until` say.
 * `loggingctl log -f -S now` (follow, from now; the Vega loggingctl docs list `now` for `--since`) streams every line
 * logged after it starts, so `clearLogs` starts it in the background on the device (`vega-log-capture.sh`) and
 * `assertLogs` reads what it has recorded, only the new bytes on each poll.
 *
 * A recording belongs to the CLI session that started it: this session remembers its PID per driver, searches only its
 * own recording (running or stopped), replaces any other, and stops it and deletes its files when the session closes
 * ([VegaDriver.runOnClose]). It also stops after an hour or at 16 MB, the next `clearLogs` replaces it, and a reboot
 * removes it. Its files are in a directory of the shell user's own in /tmp (mode 700, files 600): every command checks
 * that the directory belongs to the shell user and is not a symbolic link, and the sticky /tmp keeps others from
 * replacing it. One CLI session per TV is assumed: another session's `clearLogs` replaces this session's recording.
 */
internal object VegaLogCapture {

    private val logger = LoggerFactory.getLogger(VegaLogCapture::class.java)

    enum class State {
        /** A recording runs; [Status.pid] is its PID. */
        RUNNING,

        /**
         * A recording ran and stopped (its hour or 16 MB was up, or `loggingctl` exited); its lines are still there.
         * [Status.pid] is its PID, or null when its files carry none.
         */
        STOPPED,

        /** Nothing is recorded: none was started since the device booted, or its session deleted it. */
        NONE,

        /** The status command printed something else, such as a vda error; [Status.detail] holds it. */
        UNKNOWN,
    }

    /** [detail] holds the end of `loggingctl`'s error output, why the recording stopped, or unexpected output. */
    data class Status(val state: State, val pid: Int? = null, val detail: String = "")

    /** What [startCommand] printed: the recording's PID (null when it stopped at once) and `loggingctl`'s errors. */
    data class Start(val pid: Int?, val errors: String)

    /** A recording this session started: its PID, and whether `clearLogs` started it (or `assertLogs`, without one). */
    data class Owner(val pid: Int, val byClearLogs: Boolean)

    /** The recording's directory; its files are `capture.txt` (the log), `.err`, `.pid` (the recording) and `.lc`. */
    private const val DIR = VegaConstants.LOG_CAPTURE_PREFIX

    /** Ends every read's output: VDAClient trims output, and only this shows whether the bytes read ended a line. */
    internal const val READ_END = "maestro-read-end"

    /** Key for [VegaDriver.runOnClose]: the latest recording's cleanup replaces an earlier one. */
    private const val CLOSE_KEY = "maestro-log-capture"

    /** Prints `systemd <version> (...)` first when the device has the real `journalctl`. */
    private const val JOURNALCTL_VERSION_CMD = "journalctl --version 2>/dev/null"

    /** The recordings this CLI process started, per driver (one driver per device session). */
    private val owners = WeakHashMap<Driver, Owner>()

    internal val script: String = run {
        val name = "vega-log-capture.sh"
        val text = checkNotNull(VegaLogCapture::class.java.getResource(name)) { "$name is missing" }.readText()
        text.lineSequence()
            .filterNot { it.isBlank() || it.trimStart().startsWith("#") }
            .joinToString("\n")
            .also { check('\'' !in it) { "$name must not contain single quotes" } }
    }

    /** Sets D to the recording's directory and C to its files' prefix. */
    private fun files(dir: String) = "D=$dir; C=\$D/capture"

    /** True when D is a directory of the shell user's own, not a symbolic link. */
    private fun ownDir() = "[ -d \$D ] && [ ! -L \$D ] && [ -O \$D ]"

    /**
     * True when [pid] (a shell expression) is the PID of a running recording: a number, not the shell that checks,
     * a bash whose command line names the recording (a PID can be reused once it has ended).
     */
    private fun live(pid: String) =
        "case \"$pid\" in ''|*[!0-9]*) false;; *) [ \"$pid\" != \"\$\$\" ] && " +
            "[ \"\$(cat /proc/$pid/comm 2>/dev/null)\" = bash ] && grep -q maestro-log-capture /proc/$pid/cmdline 2>/dev/null;; esac"

    /** True when [pid] (a shell expression) is the PID of a running loggingctl. */
    private fun liveLoggingctl(pid: String) =
        "case \"$pid\" in ''|*[!0-9]*) false;; *) [ \"\$(cat /proc/$pid/comm 2>/dev/null)\" = loggingctl ];; esac"

    /** Stops the recording that the files name: its process group, and its loggingctl if that outlived the group. */
    private fun stopRecording() =
        "pg=\$(cat \$C.pid 2>/dev/null); ${live("\$pg")} && kill -- -\$pg 2>/dev/null; " +
            "l=\$(cat \$C.lc 2>/dev/null); ${liveLoggingctl("\$l")} && kill \$l 2>/dev/null"

    /**
     * Creates the recording's directory (or checks that the existing one is the shell user's own), stops whatever
     * recording runs, deletes its files, starts [script] in a new session so it outlives this shell, waits up to 3 s
     * for its PID file, and prints `pid=<pid>` (empty when the recording didn't start) and
     * `errors=<end of loggingctl's error output>`. A recording that didn't start leaves nothing behind.
     */
    internal fun startCommand(dir: String = DIR): String =
        "umask 077; ${files(dir)}; mkdir -m 700 \$D 2>/dev/null; if ${ownDir()}; then chmod 700 \$D; " +
            "${stopRecording()}; rm -f \$C.txt \$C.err \$C.pid \$C.lc; " +
            "nohup setsid bash -c 'C=$dir/capture\n$script' > /dev/null 2>&1 < /dev/null & " +
            "for i in \$(seq 30); do [ -s \$C.pid ] && break; sleep 0.1; done; " +
            "pg=\$(cat \$C.pid 2>/dev/null); e=\$(tail -n 3 \$C.err 2>/dev/null | tr \"\\n\" \" \"); " +
            "if ${live("\$pg")}; then echo \"pid=\$pg\"; echo \"errors=\$e\"; " +
            "else echo pid=; echo \"errors=\$e\"; ${stopRecording()}; rm -f \$C.txt \$C.err \$C.pid \$C.lc; " +
            "rmdir \$D 2>/dev/null; fi; " +
            "else echo pid=; echo \"errors=\$D is not a directory of the shell user (another user created it?)\"; fi"

    /**
     * Stops the recording [pid] if it still runs and deletes its files and directory, unless another recording
     * replaced it.
     */
    internal fun stopCommand(pid: Int, dir: String = DIR): String =
        "${files(dir)}; if ${ownDir()}; then p=\$(cat \$C.pid 2>/dev/null); " +
            "if [ \"\$p\" = \"$pid\" ]; then ${stopRecording()}; rm -f \$C.txt \$C.err \$C.pid \$C.lc; fi; " +
            "rmdir \$D 2>/dev/null; fi; true"

    /**
     * Prints `running pid=<pid>`; `stopped pid=<pid>` (or `stopped` when no PID file is left) and the end of the
     * error file; or `none`, also when the directory isn't the shell user's own.
     */
    internal fun statusCommand(dir: String = DIR): String =
        "${files(dir)}; if ${ownDir()}; then pg=\$(cat \$C.pid 2>/dev/null); " +
            "if ${live("\$pg")}; then echo \"running pid=\$pg\"; " +
            "elif [ -n \"\$pg\" ]; then echo \"stopped pid=\$pg\"; tail -n 3 \$C.err 2>/dev/null; " +
            "elif [ -f \$C.txt ]; then echo stopped; tail -n 3 \$C.err 2>/dev/null; else echo none; fi; " +
            "else echo none; fi"

    /**
     * Prints `size=<bytes recorded>`, the bytes from [offset] on exactly as recorded, and [READ_END]; nothing of the
     * kind when the directory isn't the shell user's own.
     */
    internal fun readCommand(offset: Long, dir: String = DIR): String =
        "${files(dir)}; if ${ownDir()}; then s=\$(wc -c 2>/dev/null < \$C.txt || echo 0); echo \"size=\$s\"; " +
            "[ \"\$s\" -gt $offset ] && tail -c +${offset + 1} \$C.txt 2>/dev/null | head -c \$((s - $offset)); " +
            "echo $READ_END; else echo no recording; fi"

    /** Whether the device has a working `journalctl`; the Developer Mode Shell stub doesn't print a systemd version. */
    fun hasJournalctl(driver: Driver): Boolean = isJournalctl(driver.shell(JOURNALCTL_VERSION_CMD))

    internal fun isJournalctl(versionOutput: String): Boolean =
        versionOutput.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.startsWith("systemd ") == true

    /**
     * Starts a new recording in place of any other, owned by this session ([byClearLogs]: started by `clearLogs`);
     * throws when it doesn't start (`loggingctl` missing or refused, or the shell command failed).
     */
    fun start(driver: Driver, byClearLogs: Boolean) {
        val output = driver.shell(startCommand())
        val start = parseStart(output)
        val pid = start.pid ?: throw RuntimeException(
            "Could not start recording the device log with loggingctl log -f -S now: " +
                start.errors.ifEmpty { output.trim().take(MAX_DETAIL).ifEmpty { "no output" } }
        )
        synchronized(owners) { owners[driver] = Owner(pid, byClearLogs) }
        (driver as? VegaDriver)?.runOnClose(CLOSE_KEY, stopCommand(pid))
        logger.info("Recording the device log (pid $pid)")
    }

    /** The recording this session started on [driver], or null. */
    fun owner(driver: Driver): Owner? = synchronized(owners) { owners[driver] }

    /** The recording's state; output that isn't a status (a vda error, for example) is asked for once more. */
    fun status(driver: Driver): Status =
        parseStatus(driver.shell(statusCommand())).takeIf { it.state != State.UNKNOWN }
            ?: parseStatus(driver.shell(statusCommand()))

    /** Field lines are found by key: VDAClient trims the output, which can drop an empty first line. */
    internal fun parseStart(output: String): Start {
        val lines = output.replace("\r", "").lines()
        fun field(key: String) = lines.firstOrNull { it.startsWith("$key=") }?.substringAfter("=")?.trim().orEmpty()
        return Start(pid = field("pid").toIntOrNull()?.takeIf { it > 0 }, errors = field("errors"))
    }

    internal fun parseStatus(output: String): Status {
        val lines = output.replace("\r", "").trim().lines()
        val first = lines.first().trim()
        val rest = lines.drop(1).joinToString(" ") { it.trim() }.trim()
        fun pid() = first.substringAfter("pid=", "").trim().toIntOrNull()?.takeIf { it > 0 }
        return when {
            first.startsWith("running pid=") -> Status(State.RUNNING, pid())
            first == "stopped" || first.startsWith("stopped pid=") -> Status(State.STOPPED, pid(), rest)
            first == "none" -> Status(State.NONE)
            else -> Status(State.UNKNOWN, detail = output.trim().take(MAX_DETAIL).ifEmpty { "no output" })
        }
    }

    /** Longest unexpected device output quoted in a message. */
    private const val MAX_DETAIL = 300

    /**
     * Reads the recording incrementally: each [read] fetches only the bytes added since the previous one and appends
     * them as they are. A read can end inside a line that `loggingctl` is still writing; joined exactly, the line is
     * whole again after the next read (VDAClient decodes each read on its own, so a character split between two reads
     * would become U+FFFD; the recording grows a line at a time, so a read rarely ends inside one).
     */
    class Reader(private val driver: Driver) {
        private var offset = 0L
        private val text = StringBuilder()

        /**
         * Everything recorded so far. Output that is not a whole recording read (a vda error, or output cut short) adds
         * nothing and is read again on the next call.
         */
        fun read(): String {
            val output = driver.shell(readCommand(offset)).replace("\r", "")
            val size = SIZE.find(output.substringBefore('\n').trim())?.groupValues?.get(1)?.toLongOrNull()
            val rest = output.substringAfter('\n', "")
            if (size == null || !rest.endsWith(READ_END)) return text.toString()
            if (size < offset) {
                // The recording was replaced: start over with the new one on the next read.
                offset = 0
                text.clear()
                return text.toString()
            }
            text.append(rest, 0, rest.length - READ_END.length)
            offset = size
            return text.toString()
        }

        private companion object {
            val SIZE = Regex("^size=(\\d+)$")
        }
    }
}
