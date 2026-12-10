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

package maestro.cli.session

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import maestro.Maestro
import maestro.device.Platform
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.ScheduledFuture

class MaestroSessionProviderTest {

    private val primaryMaestro = mockk<Maestro>(relaxed = true)

    private fun newProvider() = MaestroSessionProvider(
        primaryMaestro = primaryMaestro,
        primaryDeviceId = "primary-id",
        teamId = null,
        isHeadless = false,
        screenSize = null,
        reinstallDriver = true,
        executionPlan = null,
    )

    private fun sessionFor(maestro: Maestro) = MaestroSessionManager.SecondarySession(
        maestro = maestro,
        sessionId = "sid-${System.identityHashCode(maestro)}",
        platform = Platform.ANDROID,
        heartbeatFuture = mockk<ScheduledFuture<*>>(relaxed = true),
        device = null,
    )

    // stub createSecondarySession for a specific deviceId (4th positional arg)
    private fun stubCreate(deviceId: String, maestro: Maestro) {
        every {
            MaestroSessionManager.createSecondarySession(
                any(), any(), any(), deviceId, any(), any(), any(), any(), any(), any(), any(),
            )
        } returns sessionFor(maestro)
    }

    private fun verifyCreateCount(deviceId: String, times: Int) {
        verify(exactly = times) {
            MaestroSessionManager.createSecondarySession(
                any(), any(), any(), deviceId, any(), any(), any(), any(), any(), any(), any(),
            )
        }
    }

    @BeforeEach
    fun setUp() = mockkObject(MaestroSessionManager)

    @AfterEach
    fun tearDown() = unmockkObject(MaestroSessionManager)

    // ---------- construction ----------

    @Test
    fun `registers itself on the primary maestro at construction`() {
        val provider = newProvider()
        verify { primaryMaestro.sessionController = provider }
    }

    @Test
    fun `active session starts as the primary`() {
        assertThat(newProvider().activeSession()).isSameInstanceAs(primaryMaestro)
    }

    // ---------- switch to primary ----------

    @Test
    fun `switching to the primary id restores the primary without creating a session`() {
        val provider = newProvider()

        val switched = provider.switchTo("primary-id")

        assertThat(switched).isTrue()
        assertThat(provider.activeSession()).isSameInstanceAs(primaryMaestro)
        verify(exactly = 0) {
            MaestroSessionManager.createSecondarySession(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    // ---------- switch to a new secondary ----------

    @Test
    fun `switching to a new device creates a secondary and makes it active`() {
        val secondary = mockk<Maestro>(relaxed = true)
        stubCreate("device-b", secondary)

        val provider = newProvider()
        val switched = provider.switchTo("device-b")

        assertThat(switched).isTrue()
        assertThat(provider.activeSession()).isSameInstanceAs(secondary)
    }

    @Test
    fun `a newly created secondary is registered with the session controller`() {
        val secondary = mockk<Maestro>(relaxed = true)
        stubCreate("device-b", secondary)

        val provider = newProvider()
        provider.switchTo("device-b")

        // swap-path fix: the secondary must know its controller so a later switchTo resolves
        verify { secondary.sessionController = provider }
    }

    // ---------- reuse cached secondary ----------

    @Test
    fun `switching back to a cached secondary reuses it without recreating`() {
        val secondary = mockk<Maestro>(relaxed = true)
        stubCreate("device-b", secondary)

        val provider = newProvider()
        provider.switchTo("device-b")   // create
        provider.switchTo("primary-id") // away
        provider.switchTo("device-b")   // reuse

        assertThat(provider.activeSession()).isSameInstanceAs(secondary)
        verifyCreateCount("device-b", 1)
    }

    // ---------- multiple distinct secondaries ----------

    @Test
    fun `distinct devices get distinct sessions, each created once`() {
        val secondaryB = mockk<Maestro>(relaxed = true)
        val secondaryC = mockk<Maestro>(relaxed = true)
        stubCreate("device-b", secondaryB)
        stubCreate("device-c", secondaryC)

        val provider = newProvider()
        provider.switchTo("device-b")
        provider.switchTo("device-c")
        provider.switchTo("device-b") // reuse B
        provider.switchTo("primary-id")

        assertThat(provider.activeSession()).isSameInstanceAs(primaryMaestro)
        verifyCreateCount("device-b", 1)
        verifyCreateCount("device-c", 1)
    }

    // ---------- negative: creation failure throws through ----------

    @Test
    fun `switchTo propagates the real cause when session creation fails`() {
        every {
            MaestroSessionManager.createSecondarySession(
                any(), any(), any(), "bad-device", any(), any(), any(), any(), any(), any(), any(),
            )
        } throws IllegalStateException("No device found with id 'bad-device'")

        val provider = newProvider()

        val error = assertThrows<IllegalStateException> { provider.switchTo("bad-device") }
        assertThat(error).hasMessageThat().contains("bad-device")
        // active session is unchanged after a failed switch
        assertThat(provider.activeSession()).isSameInstanceAs(primaryMaestro)
    }
}
