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

package maestro.plugins.sdk.webcontent

import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import maestro.Driver
import maestro.Maestro
import maestro.amazon.webcontent.WebContentConfig
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class WebContentClientTest {

    @TempDir
    lateinit var dir: Path

    /** A driver reporting [osVersion] and [productName]; [installed] records every configuration handed to it. */
    private class Device(osVersion: String, productName: String) {
        val installed = mutableListOf<WebContentConfig?>()
        val driver: Driver = mockk(relaxed = true) {
            every { this@mockk.osVersion } returns osVersion
            every { shell("getprop ro.product.name", any()) } returns "$productName\n"
            every { configureWebContent(captureNullable(installed)) } just Runs
        }
        val client = WebContentClient(Maestro(driver))
    }

    @Test
    fun `configure resolves the profile for the driver's device and null removes it`() {
        val path = dir.resolve("profile.yaml").toFile()
            .apply { writeText("fireOs:\n  \"14\":\n    device:\n      \"devicea.*\":\n        sockets:\n          extra: [device-socket]\n") }
            .path

        // the version entry has device keys: the product name is read once and its entry is installed
        val deviceA = Device("14", "devicea_eu")
        deviceA.client.configure(path)
        assertThat(deviceA.installed.single()!!.extraSockets).containsExactly("device-socket")
        verify(exactly = 1) { deviceA.driver.shell("getprop ro.product.name", any()) }

        // Fire OS 8 has no entry: the common keys are installed and the name is not read
        val fos8 = Device("8.0", "deviceb_eu")
        fos8.client.configure(path)
        assertThat(fos8.installed.single()!!.extraSockets).isEmpty()
        verify(exactly = 0) { fos8.driver.shell(any(), any()) }

        fos8.client.configure(null)
        assertThat(fos8.installed).hasSize(2)
        assertThat(fos8.installed.last()).isNull()
    }
}
