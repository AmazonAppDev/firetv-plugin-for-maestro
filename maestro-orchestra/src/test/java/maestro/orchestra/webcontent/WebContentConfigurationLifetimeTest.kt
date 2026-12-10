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

package maestro.orchestra.webcontent

import com.google.common.truth.Truth.assertThat
import dadb.Dadb
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import maestro.DeviceInfo
import maestro.Maestro
import maestro.device.Platform
import maestro.drivers.AndroidDriver
import maestro.drivers.FireOSDriver
import maestro.orchestra.Orchestra
import maestro.orchestra.SessionController
import maestro.orchestra.yaml.YamlCommandReader
import org.junit.jupiter.api.Test
import java.nio.file.Paths

/**
 * Real flows through Orchestra against FireOSDrivers, recording the DevTools flag each one forwards to its wrapped
 * AndroidDriver. In a flow with the `devtools` header, `true` means no profile is installed (upstream's DevTools runs)
 * and `false` means one is. [TestWebContentPlugin] stands in for `configureWebContent`.
 */
class WebContentConfigurationLifetimeTest {

    /** A FireOSDriver over a mocked AndroidDriver; [forwarded] receives every DevTools flag pushed to the AndroidDriver. */
    private class Device {
        val forwarded = mutableListOf<Boolean>()
        val maestro: Maestro = Maestro(FireOSDriver(mockk<AndroidDriver>(relaxed = true) {
            every { deviceInfo() } returns DeviceInfo(Platform.ANDROID, 1920, 1080, 1920, 1080)
            every { setAndroidChromeDevToolsEnabled(capture(forwarded)) } returns Unit
        }, mockk<Dadb>(relaxed = true), "14"))
    }

    /** Runs [flows] on [maestro], each through its own Orchestra unless one [orchestra] is given for all of them. */
    private fun run(maestro: Maestro, vararg flows: String, orchestra: Orchestra? = null) = runBlocking {
        for (name in flows) {
            val commands = YamlCommandReader.readCommands(Paths.get("src/test/resources/webcontent/$name.yaml"))
            assertThat((orchestra ?: Orchestra(maestro)).runFlow(commands)).isTrue()
        }
    }

    @Test
    fun `a profile lasts through the env subflow and onFlowComplete, and the next flow starts without it`() {
        val device = Device()

        run(device.maestro, "configure_then_env_subflow", "configure_default")

        assertThat(device.forwarded).containsExactly(
            // flow 1: reset (nothing requested yet), header, main list | install | env subflow, onFlowComplete
            false, true, true, false, false, false,
            // flow 2: reset hands back flow 1's header value, header, main list | default on a clear driver, onFlowComplete
            true, true, true, true, true,
        ).inOrder()
    }

    @Test
    fun `one Orchestra running two flow files clears the profile between them as well`() {
        val device = Device()

        run(device.maestro, "configure_then_env_subflow", "configure_default", orchestra = Orchestra(device.maestro))

        // the same values as with one Orchestra per flow: the second file does not start with the first file's profile
        assertThat(device.forwarded).containsExactly(false, true, true, false, false, false, true, true, true, true, true).inOrder()
    }

    @Test
    fun `without the header a profile is installed and removed with the flag off throughout`() {
        val device = Device()

        run(device.maestro, "configure_without_header")

        // reset, header absent (false pushed), main list | install | default
        assertThat(device.forwarded).containsExactly(false, false, false, false, false).inOrder()
    }

    @Test
    fun `a secondary device is cleared at its first switchTo of the flow and keeps its profile afterwards`() {
        val primary = Device()
        val secondary = Device()
        val sessions = mapOf("primary" to primary.maestro, "secondary" to secondary.maestro)
        var active = primary.maestro
        val controller = object : SessionController {
            override fun activeSession(): Maestro = active
            override fun switchTo(deviceId: String): Boolean {
                active = sessions.getValue(deviceId)
                return true
            }
        }
        primary.maestro.sessionController = controller
        secondary.maestro.sessionController = controller

        run(primary.maestro, "configure_on_two_devices")

        // primary: reset, header, main list | install | (switches back do not clear it)
        assertThat(primary.forwarded).containsExactly(false, true, true, false).inOrder()
        // secondary: cleared at the first switchTo | install | (the second switchTo does not clear it)
        assertThat(secondary.forwarded).containsExactly(false, false).inOrder()
    }
}
