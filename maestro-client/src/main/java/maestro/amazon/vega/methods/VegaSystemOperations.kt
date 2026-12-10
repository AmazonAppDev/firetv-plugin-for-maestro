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

package maestro.amazon.vega.methods

import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VDAException
import org.slf4j.LoggerFactory
import java.io.File

/**
 * System operations (Driver-layer only): shell execution and file pull.
 * Command-layer operations (findInLogs, rebootDevice, factoryResetDevice,
 * waitForDeviceOnline, clearLogs, checkIfTVDatabasePresent) belong in the plugin layer.
 */
class VegaSystemOperations(
    private val vdaClient: VDAClient,
    private val ensureOpen: () -> Unit,
) {

    /**
     * Executes a shell command on the device via VDA.
     * Mirrors FireOSDriver's executeShell() pattern.
     *
     * @param cmd The shell command to execute
     * @param expectResponse Currently unused for Vega (VDA always returns output),
     *        but kept for Driver interface compatibility with FireOSDriver
     * @return The command output string
     */
    fun executeShell(cmd: String, expectResponse: Boolean): String {
        ensureOpen()
        return vdaClient.shell(cmd)
    }

    /**
     * Pulls a file from the device to a local path via VDA.
     *
     * @param remotePath The file path on the device
     * @param localPath The destination path on the host
     * @return true if the file was successfully pulled
     */
    fun pullFile(remotePath: String, localPath: String): Boolean {
        ensureOpen()
        return try {
            vdaClient.pull(remotePath, localPath)
            File(localPath).exists()
        } catch (e: VDAException) {
            LOGGER.error("Failed to pull file from $remotePath: ${e.message}")
            false
        }
    }

    /**
     * Pushes files to the device via VDA.
     *
     * @param files List of local files to push
     * @param destPath Destination path on the device
     */
    fun pushFile(files: List<File>, destPath: String) {
        ensureOpen()
        LOGGER.info("[Start] Pushing ${files.size} file(s) to $destPath")
        files.forEach { file ->
            val dest = if (files.size > 1 || destPath.endsWith("/")) {
                "${destPath.trimEnd('/')}/${file.name}"
            } else {
                destPath
            }
            LOGGER.info("Pushing ${file.name} -> $dest")
            try {
                vdaClient.push(file.absolutePath, dest)
            } catch (e: VDAException) {
                throw RuntimeException("Failed to push file '${file.name}' to '$dest': ${e.message}", e)
            }
        }
        LOGGER.info("[Done] Pushing file(s) to device")
    }

    /**
     * Elevates the VDA daemon to root, then verifies.
     *
     * Calls "vda root" first (like adb root on FireOS), then checks
     * uid via shell("id -u"). On debug builds, vda root returns
     * "vdad is already running as root" and uid is already 0.
     */
    fun rootDevice(): Boolean {
        LOGGER.info("Elevating VDA daemon to root")
        vdaClient.root()
        val uid = executeShell("id -u", true).trim()
        if (uid == "0") {
            LOGGER.info("Root confirmed (uid=0)")
            return true
        }
        LOGGER.warn("Root verification failed — uid=$uid, expected 0")
        return false
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaSystemOperations::class.java)
    }
}
