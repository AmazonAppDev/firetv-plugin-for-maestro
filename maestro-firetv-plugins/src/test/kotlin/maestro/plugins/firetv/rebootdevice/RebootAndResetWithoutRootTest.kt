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

package maestro.plugins.firetv.rebootdevice

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.Driver
import maestro.Maestro
import maestro.drivers.VegaDriver
import maestro.plugins.PluginExecutionContext
import maestro.plugins.firetv.factoryresetdevice.FactoryResetDeviceData
import maestro.plugins.firetv.factoryresetdevice.android_impl.AndroidFactoryResetHandler
import maestro.plugins.firetv.factoryresetdevice.vega_impl.VegaFactoryResetHandler
import maestro.plugins.sdk.PluginSDK
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** rebootDevice and factoryResetDevice on devices without root: Vega user builds and retail Fire OS. */
class RebootAndResetWithoutRootTest {

    private val sdk: PluginSDK = mockk(relaxed = true)

    private fun context(driver: Driver) = PluginExecutionContext(
        maestro = Maestro(driver),
        jsEngine = mockk(relaxed = true),
        config = null,
        httpClient = null,
        screenshotsDir = null,
        insights = mockk(relaxed = true),
        lookupTimeoutMs = 0L,
        pluginsdk = sdk,
        orchestration = mockk(relaxed = true),
    )

    @Test
    fun `rebootDevice reboots a Vega device through vda, not the device shell`() {
        val driver = mockk<VegaDriver>(relaxed = true)

        RebootDevicePlugin().vegaHandler.execute(RebootDeviceData(timeout = 60_000), context(driver))

        verify { driver.reboot() }
        verify(exactly = 0) { driver.shell(any(), any()) }
        verify { sdk.lifecycle.recover(60_000, true, any()) }
    }

    @Test
    fun `factoryResetDevice stops at once on a Fire OS device without adb root`() {
        val driver = mockk<Driver>(relaxed = true) {
            every { rootDevice() } returns false
            every { shell("id -u", any()) } returns "2000\n"
        }

        val error = assertThrows<RuntimeException> {
            AndroidFactoryResetHandler().execute(FactoryResetDeviceData(), context(driver))
        }

        assertThat(error).hasMessageThat().contains("needs adb root")
        verify(exactly = 0) { driver.shell(match { "FACTORY_RESET" in it }, any()) }
        verify(exactly = 0) { sdk.lifecycle.recover(any(), any(), any()) }
    }

    @Test
    fun `factoryResetDevice refuses on a Vega device in Developer Mode, which the reset would turn off`() {
        val driver = mockk<Driver>(relaxed = true) {
            every { shell("vdcm get com.amazon.devconf/system/security/developer_mode", any()) } returns
                "'com.amazon.devconf/system/security/developer_mode' = 'enable'\n"
        }

        val error = assertThrows<RuntimeException> {
            VegaFactoryResetHandler().execute(FactoryResetDeviceData(), context(driver))
        }

        assertThat(error).hasMessageThat().contains("disables Developer Mode")
        verify(exactly = 0) { driver.shell(match { it.startsWith("vfr ") || it.startsWith("ace ") }, any()) }
        verify(exactly = 0) { sdk.lifecycle.recover(any(), any(), any()) }
    }

    @Test
    fun `factoryResetDevice refuses on a Vega device whose Developer Mode state can't be read`() {
        val driver = mockk<Driver>(relaxed = true) {
            every { shell("vdcm get com.amazon.devconf/system/security/developer_mode", any()) } returns
                "Could not get value for 'com.amazon.devconf/system/security/developer_mode': Parameter value bad\n"
        }

        val error = assertThrows<RuntimeException> {
            VegaFactoryResetHandler().execute(FactoryResetDeviceData(), context(driver))
        }

        assertThat(error).hasMessageThat().contains("Parameter value bad")
        verify(exactly = 0) { driver.shell(match { it.startsWith("vfr ") || it.startsWith("ace ") }, any()) }
    }

    @Test
    fun `factoryResetDevice resets a Vega device that reports Developer Mode off, with the command of the Vega docs`() {
        val driver = mockk<Driver>(relaxed = true) {
            every { shell("vdcm get com.amazon.devconf/system/security/developer_mode", any()) } returns
                "'com.amazon.devconf/system/security/developer_mode' = 'disable'\n"
        }

        VegaFactoryResetHandler().execute(FactoryResetDeviceData(timeout = 60_000), context(driver))

        verify { driver.shell("vfr reset --type shallow", false) }
        verify { sdk.lifecycle.recover(60_000, true, any()) }
    }
}
