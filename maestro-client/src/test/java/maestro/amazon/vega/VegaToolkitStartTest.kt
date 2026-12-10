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

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import maestro.MaestroDriverStartupException
import maestro.amazon.vega.methods.VegaDeviceOperations
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows

class VegaToolkitStartTest {

    private val ok = VDAClient.ShellResult(0, "", "")
    private val denied = VDAClient.ShellResult(1, "", "touch: cannot touch '${VegaConstants.AT_ENABLE_FILE}': Read-only file system")
    // What a Vega TV without root prints for systemctl, over two lines
    private val notBooted = VDAClient.ShellResult(
        1, "", "System has not been booted with systemd as init system (PID 1). Can't operate.\nFailed to connect to bus: Host is down",
    )

    private class Device(
        val touch: VDAClient.ShellResult,
        val systemd: VDAClient.ShellResult,
        val reachableAfter: Int?,
    ) {
        val shellCommands = mutableListOf<String>()
        val vda = mockk<VDAClient>(relaxed = true)
        val rpc = mockk<JsonRPCClient>()
        private var checks = 0

        init {
            val command = slot<String>()
            every { vda.shellResult(capture(command), any()) } answers {
                shellCommands += command.captured
                if (command.captured == VegaConstants.AT_ENABLE_CMD) touch else systemd
            }
            every { rpc.isAccessible() } answers { reachableAfter != null && ++checks > reachableAfter }
        }

        val ops = VegaDeviceOperations("G0V0MA0123456789", vda, rpc)
    }

    @Test
    fun `the toolkit is enabled with the touch the Vega docs use`() {
        val device = Device(ok, notBooted, reachableAfter = 2)

        assertDoesNotThrow { device.ops.ensureAutomationToolkitRunning(maxAttempts = 45, intervalMs = 1) }

        assertEquals(listOf("touch /tmp/automation-toolkit.enable"), device.shellCommands)
    }

    @Test
    fun `systemd is only the fallback when the enable file can't be created`() {
        val device = Device(denied, ok, reachableAfter = 1)

        assertDoesNotThrow { device.ops.ensureAutomationToolkitRunning(maxAttempts = 45, intervalMs = 1) }

        assertEquals(listOf(VegaConstants.AT_ENABLE_CMD, VegaConstants.AT_START_CMD), device.shellCommands)
    }

    @Test
    fun `when nothing can enable the toolkit the session stops after the grace period and says why`() {
        val device = Device(denied, notBooted, reachableAfter = null)

        val error = assertThrows<MaestroDriverStartupException> { device.ops.ensureAutomationToolkitRunning(maxAttempts = 45, intervalMs = 1) }

        assertTrue(error.message.contains("could not enable it"), error.message)
        assertTrue(error.message.contains("Read-only file system"), error.message)
        assertTrue(error.message.contains("Can't operate.; Failed to connect to bus: Host is down"), error.message)
        assertTrue(error.message.contains("Developer Mode"), error.message)
        assertTrue('\n' !in error.message, error.message)
        verify(exactly = 1 + VegaConstants.Timing.SERVICE_START_FAILED_GRACE_ATTEMPTS) { device.rpc.isAccessible() }
    }

    @Test
    fun `when the enable file is there but nothing answers, systemd is tried once and the error says to restart the TV`() {
        val device = Device(ok, ok, reachableAfter = null)

        val error = assertThrows<MaestroDriverStartupException> { device.ops.ensureAutomationToolkitRunning(maxAttempts = 7, intervalMs = 1) }

        assertEquals(listOf(VegaConstants.AT_ENABLE_CMD, VegaConstants.AT_START_CMD), device.shellCommands)
        assertTrue(error.message.contains("did not start within"), error.message)
        assertTrue(error.message.contains("Restart the TV"), error.message)
        verify(exactly = 1 + 7) { device.rpc.isAccessible() }
    }

    @Test
    fun `a running toolkit is left alone, and a session does not stop it`() {
        val device = Device(ok, ok, reachableAfter = 0)

        device.ops.ensureAutomationToolkitRunning(maxAttempts = 45, intervalMs = 1)
        device.ops.close()

        assertEquals(emptyList<String>(), device.shellCommands)
        verify(exactly = 0) { device.vda.shell(any(), any()) }
    }

    @Test
    fun `commands registered for the session run once when it closes, the latest per key`() {
        val device = Device(ok, ok, reachableAfter = 0)
        device.ops.runOnClose("recording", "stop 1")
        device.ops.runOnClose("recording", "stop 2")

        device.ops.close()
        device.ops.close()

        assertEquals(listOf("stop 2"), device.shellCommands)
    }

    @Test
    fun `a lost port forward is set up again only while the session is open, at most once every few seconds`() {
        val device = Device(ok, ok, reachableAfter = 0)

        assertEquals(false, device.ops.restorePortForward()) // not open yet: open() sets the forward up itself
        device.ops.open()
        assertEquals(true, device.ops.restorePortForward())
        assertEquals(false, device.ops.restorePortForward())
        device.ops.close()
        Thread.sleep(2_100) // past the restore interval: only the closed session stops it now
        assertEquals(false, device.ops.restorePortForward())

        verify(exactly = 2) { device.vda.portForward(any(), VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT, any()) }
    }

    @Test
    fun `a forward that can't be set up while the TV reconnects is tried again once the TV is back`() {
        val device = Device(ok, ok, reachableAfter = 0)
        device.ops.open()
        var forwards = 0
        every { device.vda.portForward(any(), any(), any()) } answers {
            if (++forwards == 1) throw VDAException("Port forward failed (exit code 1): vda: error: device not found")
        }

        assertEquals(true, device.ops.restorePortForward())

        verify { device.vda.waitForDevice(any()) }
        assertEquals(2, forwards)
    }

    @Test
    fun `a cleanup command that fails doesn't keep the session from removing its port forward`() {
        val device = Device(ok, ok, reachableAfter = 0)
        every { device.vda.shellResult("stop", any()) } throws java.io.IOException("Cannot run program \"vda\"")
        device.ops.runOnClose("recording", "stop")

        assertDoesNotThrow { device.ops.close() }

        verify { device.vda.removePortForward(any()) }
    }
}
