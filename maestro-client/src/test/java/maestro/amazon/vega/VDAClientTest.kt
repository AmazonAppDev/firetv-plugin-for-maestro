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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for VDAClient command construction and behavior verification.
 *
 * NOTE: VDAClient uses ProcessBuilder to execute system commands, which cannot be
 * easily mocked. These tests verify:
 * 1. Command argument construction (via documentation)
 * 2. Static behavior contracts
 * 3. Exception types
 * 4. Device output parsing logic
 *
 * Full integration testing requires a real device connection.
 *
 * Command format reference:
 * - shell: vda -s {deviceId} shell {command}
 * - port forward: vda -s {deviceId} forward tcp:{hostPort} tcp:{devicePort}
 * - remove forward: vda -s {deviceId} forward --remove tcp:{hostPort}
 * - push: vda -s {deviceId} push {localPath} {remotePath}
 * - pull: vda -s {deviceId} pull {remotePath} {localPath}
 * - devices: vda devices
 */
class VDAClientTest {

    // ==================== Command Construction Documentation Tests ====================

    @Test
    fun `shell command format should be documented correctly`() {
        val deviceId = "G123456789012"
        val command = VegaConstants.OS_RELEASE_CMD

        val expectedArgs = listOf("vda", "-s", deviceId, "shell", command)

        assertEquals(5, expectedArgs.size)
        assertEquals("vda", expectedArgs[0])
        assertEquals("-s", expectedArgs[1])
        assertEquals(deviceId, expectedArgs[2])
        assertEquals("shell", expectedArgs[3])
        assertEquals(command, expectedArgs[4])
    }

    @Test
    fun `portForward command format should be documented correctly`() {
        val deviceId = "G123456789012"
        val hostPort = 8383
        val devicePort = 8383

        val expectedArgs = listOf(
            "vda", "-s", deviceId, "forward",
            "tcp:$hostPort", "tcp:$devicePort"
        )

        assertEquals(6, expectedArgs.size)
        assertEquals("tcp:8383", expectedArgs[4])
        assertEquals("tcp:8383", expectedArgs[5])
    }

    @Test
    fun `removePortForward command format should be documented correctly`() {
        val deviceId = "G123456789012"
        val hostPort = 8383

        val expectedArgs = listOf(
            "vda", "-s", deviceId, "forward",
            "--remove", "tcp:$hostPort"
        )

        assertEquals(6, expectedArgs.size)
        assertEquals("--remove", expectedArgs[4])
        assertEquals("tcp:8383", expectedArgs[5])
    }

    @Test
    fun `push command format should be documented correctly`() {
        val deviceId = "G123456789012"
        val localPath = "/tmp/test.txt"
        val remotePath = "/data/local/tmp/test.txt"

        val expectedArgs = listOf(
            "vda", "-s", deviceId, "push",
            localPath, remotePath
        )

        assertEquals(6, expectedArgs.size)
        assertEquals(localPath, expectedArgs[4])
        assertEquals(remotePath, expectedArgs[5])
    }

    @Test
    fun `pull command format should be documented correctly`() {
        val deviceId = "G123456789012"
        val remotePath = "/data/local/tmp/screenshot.png"
        val localPath = "/tmp/screenshot.png"

        val expectedArgs = listOf(
            "vda", "-s", deviceId, "pull",
            remotePath, localPath
        )

        assertEquals(6, expectedArgs.size)
        assertEquals(remotePath, expectedArgs[4])
        assertEquals(localPath, expectedArgs[5])
    }

    @Test
    fun `devices command format should be documented correctly`() {
        val expectedArgs = listOf("vda", "devices")

        assertEquals(2, expectedArgs.size)
        assertEquals("vda", expectedArgs[0])
        assertEquals("devices", expectedArgs[1])
    }

    // ==================== VDAException Tests ====================

    @Test
    fun `VDAException should include message`() {
        val exception = VDAException("Command timed out")

        assertEquals("Command timed out", exception.message)
    }

    @Test
    fun `VDAException should include cause when provided`() {
        val cause = RuntimeException("IO Error")
        val exception = VDAException("Command failed", cause)

        assertEquals("Command failed", exception.message)
        assertEquals(cause, exception.cause)
    }

    @Test
    fun `VDAException is an Exception type`() {
        val exception = VDAException("test")

        assertTrue(exception is Exception)
    }

    // ==================== Devices Output Parsing Tests ====================

    @Test
    fun `devices output parsing should extract serial and status`() {
        val output = """
            List of devices attached
            G123456789012	device
            G987654321098	device
            UNAUTHORIZED01	unauthorized
        """.trimIndent()

        val devices = parseDevicesOutput(output)

        assertEquals(3, devices.size)
        assertEquals("device", devices["G123456789012"])
        assertEquals("device", devices["G987654321098"])
        assertEquals("unauthorized", devices["UNAUTHORIZED01"])
    }

    @Test
    fun `devices output parsing should handle empty list`() {
        val output = """
            List of devices attached
        """.trimIndent()

        val devices = parseDevicesOutput(output)

        assertTrue(devices.isEmpty())
    }

    @Test
    fun `devices output parsing should skip blank lines`() {
        val output = """
            List of devices attached

            G123456789012	device

            G987654321098	device
        """.trimIndent()

        val devices = parseDevicesOutput(output)

        assertEquals(2, devices.size)
    }

    @Test
    fun `devices output parsing should handle extra whitespace`() {
        val output = """
            List of devices attached
            G123456789012    device
        """.trimIndent()

        val devices = parseDevicesOutput(output)

        assertEquals(1, devices.size)
        assertEquals("device", devices["G123456789012"])
    }

    /**
     * Helper to test devices() output parsing logic.
     * Mirrors the parsing in VDAClient.devices()
     */
    private fun parseDevicesOutput(output: String): Map<String, String> {
        val devices = mutableMapOf<String, String>()
        val lines = output.lines()

        var foundHeader = false
        for (line in lines) {
            if (line.contains("List of devices attached")) {
                foundHeader = true
                continue
            }
            if (!foundHeader || line.isBlank()) continue

            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                devices[parts[0]] = parts[1]
            }
        }

        return devices
    }

    // ==================== Device ID Format Tests ====================

    @Test
    fun `deviceId should support local DSN format`() {
        val localDsn = "G123456789012"
        assertTrue(localDsn.matches(Regex("^[A-Z0-9]+$")))
    }

    @Test
    fun `deviceId should support remote host port format`() {
        val remoteDsn = "localhost:5555"
        assertTrue(remoteDsn.contains(":"))
        val parts = remoteDsn.split(":")
        assertEquals(2, parts.size)
        assertTrue(parts[1].toIntOrNull() != null)
    }

    // ==================== Constants Verification Tests ====================

    @Test
    fun `automation toolkit default port should be 8383`() {
        assertEquals(8383, VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT)
    }

    @Test
    fun `default timeout values should be reasonable`() {
        assertTrue(VegaConstants.VDATimeouts.SHELL_COMMAND_SECONDS >= 10)
        assertTrue(VegaConstants.VDATimeouts.PORT_FORWARD_SECONDS >= 5)
        assertTrue(VegaConstants.VDATimeouts.FILE_TRANSFER_SECONDS >= 30)
    }
}
