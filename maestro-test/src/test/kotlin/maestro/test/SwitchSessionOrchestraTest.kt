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

package maestro.test

import com.google.common.truth.Truth.assertThat
import maestro.Maestro
import maestro.MaestroException
import maestro.orchestra.BackPressCommand
import maestro.orchestra.ElementSelector
import maestro.orchestra.CopyTextFromCommand
import maestro.orchestra.MaestroCommand
import maestro.orchestra.Orchestra
import maestro.orchestra.SessionController
import maestro.orchestra.SwitchSessionCommand
import maestro.js.GraalJsEngine
import maestro.js.JsEngine
import maestro.test.drivers.FakeDriver
import maestro.test.drivers.FakeLayoutElement
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

// Covers Orchestra's switchSessionCommand handler: the single-device guard, the
// failed-switch guard, and that after a successful switch subsequent commands run
// against the newly active session.
class SwitchSessionOrchestraTest {

    private fun openDriver(): FakeDriver {
        val driver = FakeDriver()
        driver.setLayout(FakeLayoutElement())
        driver.open()
        return driver
    }

    private fun orchestra(maestro: Maestro) = Orchestra(
        maestro,
        lookupTimeoutMs = 0L,
        optionalLookupTimeoutMs = 0L,
    )

    private fun switchTo(deviceId: String) = MaestroCommand(SwitchSessionCommand(deviceId = deviceId))
    private fun backPress() = MaestroCommand(BackPressCommand())

    @Test
    fun `switchTo without a session controller fails with a single-device error`() {
        Maestro(openDriver()).use { maestro ->
            // maestro.sessionController is null (single-device mode)
            val error = assertThrows<MaestroException.InvalidCommand> {
                runBlocking { orchestra(maestro).runFlow(listOf(switchTo("device-a"))) }
            }
            assertThat(error.message).contains("single-device")
        }
    }

    @Test
    fun `switchTo fails when the controller cannot switch`() {
        Maestro(openDriver()).use { maestro ->
            maestro.sessionController = object : SessionController {
                override fun activeSession(): Maestro = maestro
                override fun switchTo(deviceId: String): Boolean = false
            }

            val error = assertThrows<MaestroException.InvalidCommand> {
                runBlocking { orchestra(maestro).runFlow(listOf(switchTo("unreachable"))) }
            }
            assertThat(error.message).contains("unreachable")
        }
    }

    @Test
    fun `after a successful switch, subsequent commands run on the new session`() {
        val primaryDriver = openDriver()
        val secondaryDriver = openDriver()

        Maestro(primaryDriver).use { primary ->
            Maestro(secondaryDriver).use { secondary ->
                primary.sessionController = object : SessionController {
                    override fun activeSession(): Maestro = secondary
                    override fun switchTo(deviceId: String): Boolean = true
                }

                runBlocking {
                    orchestra(primary).runFlow(listOf(switchTo("device-b"), backPress()))
                }

                // backPress must land on the switched-to (secondary) device, not the primary
                secondaryDriver.assertHasEvent(FakeDriver.Event.BackPress)
                primaryDriver.assertNoEvent(FakeDriver.Event.BackPress)
            }
        }
    }

    @Test
    fun `switchTo rebinds the JS engine platform to the active session`() {
        val primaryDriver = openDriver()
        val secondaryDriver = openDriver()
        val setPlatformCalls = mutableListOf<String>()

        Maestro(primaryDriver).use { primary ->
            Maestro(secondaryDriver).use { secondary ->
                primary.sessionController = object : SessionController {
                    override fun activeSession(): Maestro = secondary
                    override fun switchTo(deviceId: String): Boolean = true
                }

                val orchestra = Orchestra(
                    primary,
                    lookupTimeoutMs = 0L,
                    optionalLookupTimeoutMs = 0L,
                    jsEngineFactory = {
                        val real = GraalJsEngine(platform = "android")
                        object : JsEngine by real {
                            override fun setPlatform(platform: String) {
                                setPlatformCalls.add(platform)
                                real.setPlatform(platform)
                            }
                        }
                    },
                )

                runBlocking { orchestra.runFlow(listOf(switchTo("device-b"))) }

                // Orchestra rebinds the JS engine platform to the newly active session on
                // switch (both FakeDrivers report ios). Proves the setPlatform wiring runs.
                assertThat(setPlatformCalls).containsExactly("ios")
            }
        }
    }

    @Test
    fun `a slow switch leaves the first lookup on the new device its full timeout`() {
        val primaryDriver = openDriver()
        val secondaryDriver = FakeDriver()
        val switchedAt = java.util.concurrent.atomic.AtomicLong(Long.MAX_VALUE)
        // The target appears 400 ms after the switch: within the 1.5 s lookup timeout, but only if that timeout is
        // counted from the switch rather than from the flow start before the 1.6 s switch.
        secondaryDriver.setLayout(
            FakeLayoutElement(
                children = mutableListOf(
                    FakeLayoutElement(
                        bounds = FakeLayoutElement.Bounds(0, 0, 100, 100),
                        mutatingText = { if (System.currentTimeMillis() >= switchedAt.get() + 400) "Target" else "Loading" },
                    ),
                ),
            ),
        )
        secondaryDriver.open()

        Maestro(primaryDriver).use { primary ->
            Maestro(secondaryDriver).use { secondary ->
                primary.sessionController = object : SessionController {
                    override fun activeSession(): Maestro = secondary
                    override fun switchTo(deviceId: String): Boolean {
                        Thread.sleep(1_600)
                        switchedAt.set(System.currentTimeMillis())
                        return true
                    }
                }
                val orchestra = Orchestra(primary, lookupTimeoutMs = 1_500L, optionalLookupTimeoutMs = 0L)
                val copyTarget = MaestroCommand(CopyTextFromCommand(selector = ElementSelector(textRegex = "Target")))

                runBlocking { orchestra.runFlow(listOf(switchTo("device-b"), copyTarget)) }
            }
        }
    }
}
