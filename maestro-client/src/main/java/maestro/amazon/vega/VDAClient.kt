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

package maestro.amazon.vega

import maestro.amazon.ShellRedaction

import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * VDA (Vega Device Adapter) client for device communication.
 *
 * Supports both local and remote Vega devices using VDA protocol.
 *
 * @param deviceId Device identifier (serial for a local device, host:port for a remote one)
 * @param method The vda executable
 */
class VDAClient(val deviceId: String, private val method: String = "vda") {

    private val logger = LoggerFactory.getLogger(VDAClient::class.java)

    init {
        logger.info("VDAClient initialized: deviceId=$deviceId, method=$method")
    }

    /** Exit code and output of a shell command run with [shellResult]. */
    data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
        val succeeded: Boolean get() = exitCode == 0

        /** stdout when there is any, otherwise stderr: what [shell] returns. */
        val output: String get() = stdout.ifEmpty { stderr }
    }

    /**
     * Execute a shell command on the Vega device.
     *
     * @param command The shell command to execute
     * @param timeout Timeout in seconds (default: 30)
     * @return The command output (stdout if available, otherwise stderr); the exit code is not checked, use
     *   [shellResult] where a failure must be told apart from output
     */
    fun shell(command: String, timeout: Long = VegaConstants.VDATimeouts.SHELL_COMMAND_SECONDS): String =
        shellResult(command, timeout).output

    /**
     * Executes a shell command on the Vega device and returns its exit code with its output.
     *
     * When vda can't reach the device, the command didn't run: a Vega TV's USB connection resets for a few seconds
     * late in every boot, after the CLI has reconnected. Then this waits up to
     * [VegaConstants.VDATimeouts.LOST_DEVICE_WAIT_SECONDS] for the device and runs the command once more.
     *
     * @throws VDAException if the command does not finish within [timeout] seconds
     */
    fun shellResult(command: String, timeout: Long = VegaConstants.VDATimeouts.SHELL_COMMAND_SECONDS): ShellResult {
        val result = runShell(command, timeout)
        if (result.succeeded || "device '$deviceId' not found" !in result.stderr + "\n" + result.stdout) return result
        logger.warn("vda can't reach $deviceId; waiting for it to run the command again")
        try {
            waitForDevice(VegaConstants.VDATimeouts.LOST_DEVICE_WAIT_SECONDS)
        } catch (e: VDAException) {
            return result
        }
        return runShell(command, timeout)
    }

    private fun runShell(command: String, timeout: Long): ShellResult {
        val args = listOf(method, "-s", deviceId, "shell", command)
        
        // log nothing for the send_text, and no secrets
        val sensitive = command.startsWith(VegaConstants.SEND_TEXT_CMD)
        val shown = if (sensitive) VegaConstants.SEND_TEXT_CMD else ShellRedaction.redact(command)
        if (!sensitive) logger.debug("Executing shell command: ${(args.dropLast(1) + shown).joinToString(" ")}")

        val process = ProcessBuilder(args)
            .redirectErrorStream(false)
            .start()

        // Drain streams concurrently to avoid pipe buffer deadlock.
        // If VDA output exceeds ~64KB (common for getPageSource), the child process
        // blocks on write and waitFor would timeout without concurrent draining.
        val stdoutFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.bufferedReader().readText().trim()
        }
        val stderrFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.errorStream.bufferedReader().readText().trim()
        }

        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            logger.warn("VDA command timed out after ${timeout}s: $shown")
            throw VDAException("Command timed out after ${timeout}s: $shown")
        }

        val stdout = stdoutFuture.get()
        val stderr = stderrFuture.get()

        logger.debug("Command exit code: ${process.exitValue()}")
        if (!sensitive) {
            loggedOutput("stdout", stdout, command)?.let { logger.debug(it) }
            loggedOutput("stderr", stderr, command)?.let { logger.debug(it) }
        }
        return ShellResult(process.exitValue(), stdout, stderr)
    }

    /**
     * Elevates the VDA daemon to root via "vda root".
     *
     * @return The command output (e.g. "vdad is already running as root")
     */
    fun root(timeout: Long = VegaConstants.VDATimeouts.SHELL_COMMAND_SECONDS): String {
        val args = listOf(method, "-s", deviceId, "root")
        logger.info("Elevating VDA daemon to root")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("vda root timed out after ${timeout}s")
        }
        val output = process.inputStream.bufferedReader().readText().trim()
        logger.info("vda root output: $output")
        return output
    }

    /**
     * Reboots the device with `vda reboot`, as the Vega docs (VDA tools) do. Unlike `reboot` in the device shell, this
     * needs no root: the shell of Vega user builds has no reboot command. Returns once vda has sent the request.
     */
    fun reboot(timeout: Long = VegaConstants.VDATimeouts.SHELL_COMMAND_SECONDS) {
        val args = listOf(method, "-s", deviceId, "reboot")
        logger.info("Rebooting $deviceId with vda reboot")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("vda reboot timed out after ${timeout}s")
        }
        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            val detail = if (output.isNotEmpty()) ": $output" else ""
            throw VDAException("vda reboot failed with exit code ${process.exitValue()}$detail")
        }
    }

    /**
     * Set up port forwarding from host to device.
     */
    fun portForward(hostPort: Int, devicePort: Int, timeout: Long = VegaConstants.VDATimeouts.PORT_FORWARD_SECONDS) {
        val args = listOf(method, "-s", deviceId, "forward", "tcp:$hostPort", "tcp:$devicePort")
        logger.info("Setting up port forwarding: host=$hostPort, device=$devicePort")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("Port forward command timed out after ${timeout}s")
        }

        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            throw VDAException("Port forward failed (exit code ${process.exitValue()}): $output")
        }
        logger.info("Port forwarding established successfully")
    }

    /**
     * Remove port forwarding.
     */
    fun removePortForward(hostPort: Int, timeout: Long = VegaConstants.VDATimeouts.PORT_FORWARD_REMOVE_SECONDS) {
        val args = listOf(method, "-s", deviceId, "forward", "--remove", "tcp:$hostPort")
        logger.info("Removing port forwarding for port $hostPort")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        process.waitFor(timeout, TimeUnit.SECONDS)
    }

    /**
     * Push a file from host to device.
     */
    fun push(localPath: String, remotePath: String, timeout: Long = VegaConstants.VDATimeouts.FILE_TRANSFER_SECONDS) {
        val args = listOf(method, "-s", deviceId, "push", localPath, remotePath)
        logger.info("Pushing file: $localPath -> $remotePath")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("Push command timed out after ${timeout}s")
        }

        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            throw VDAException("Push failed (exit code ${process.exitValue()}): $output")
        }
        logger.info("File pushed successfully")
    }

    /**
     * Pull a file from device to host.
     */
    fun pull(remotePath: String, localPath: String, timeout: Long = VegaConstants.VDATimeouts.FILE_TRANSFER_SECONDS) {
        val args = listOf(method, "-s", deviceId, "pull", remotePath, localPath)
        logger.info("Pulling file: $remotePath -> $localPath")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("Pull command timed out after ${timeout}s")
        }

        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            throw VDAException("Pull failed (exit code ${process.exitValue()}): $output")
        }
        logger.info("File pulled successfully")
    }

    /**
     * Pull a file from device to a local File object.
     */
    fun pullToFile(remotePath: String, outputFile: File): File {
        pull(remotePath, outputFile.absolutePath)
        return outputFile
    }

    /**
     * Check if VDA is available on the system.
     */
    fun isAvailable(): Boolean {
        return try {
            val process = ProcessBuilder(method, "version").redirectErrorStream(true).start()
            val completed = process.waitFor(5, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        } catch (e: IOException) {
            logger.warn("$method not available: ${e.message}")
            false
        }
    }

    /**
     * Blocks until the device is available.
     */
    fun waitForDevice(timeoutSeconds: Long = VegaConstants.VDATimeouts.WAIT_FOR_DEVICE_SECONDS) {
        executeWaitCommand("wait-for-device", timeoutSeconds)
    }

    /**
     * Blocks until the device disconnects.
     */
    fun waitForDisconnect(timeoutSeconds: Long = VegaConstants.VDATimeouts.WAIT_FOR_DISCONNECT_SECONDS) {
        executeWaitCommand("wait-for-disconnect", timeoutSeconds)
    }

    private fun executeWaitCommand(command: String, timeoutSeconds: Long) {
        val args = listOf(method, "-s", deviceId, command)
        logger.info("Executing: ${args.joinToString(" ")} (timeout=${timeoutSeconds}s)")

        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val completed = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            throw VDAException("$command timed out after ${timeoutSeconds}s")
        }

        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            throw VDAException("$command failed (exit code ${process.exitValue()}): $output")
        }
        logger.info("$command completed successfully")
    }

    /**
     * List all devices visible to VDA.
     */
    fun devices(timeout: Long = VegaConstants.VDATimeouts.DEVICE_LIST_SECONDS): Map<String, String> {
        val process = ProcessBuilder(method, "devices").redirectErrorStream(false).start()
        val completed = process.waitFor(timeout, TimeUnit.SECONDS)
        if (!completed) {
            process.destroyForcibly()
            return emptyMap()
        }

        val output = process.inputStream.bufferedReader().readText()
        val devices = mutableMapOf<String, String>()
        var foundHeader = false
        for (line in output.lines()) {
            if (line.contains("List of devices attached")) { foundHeader = true; continue }
            if (!foundHeader || line.isBlank()) continue
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 2) devices[parts[0]] = parts[1]
        }
        return devices
    }

}

/**
 * The debug line for a command's [output], or null when there is none. Device log lines (journalctl, loggingctl and the
 * Fire TV plugin's log recording) are reported by size only, so the CLI's log neither copies them nor grows by the
 * recording's size on every assertLogs poll; other output is cut at [MAX_LOGGED_OUTPUT] characters.
 */
internal fun loggedOutput(name: String, output: String, command: String): String? = when {
    output.isEmpty() -> null
    command.startsWith("journalctl") || command.contains("loggingctl") ||
        command.contains(VegaConstants.LOG_CAPTURE_PREFIX) -> "$name: ${output.length} characters of device log (not logged)"
    output.length > MAX_LOGGED_OUTPUT -> "$name (first $MAX_LOGGED_OUTPUT of ${output.length} characters): ${output.take(MAX_LOGGED_OUTPUT)}"
    else -> "$name: $output"
}

private const val MAX_LOGGED_OUTPUT = 2000

class VDAException(message: String, cause: Throwable? = null) : Exception(message, cause)
