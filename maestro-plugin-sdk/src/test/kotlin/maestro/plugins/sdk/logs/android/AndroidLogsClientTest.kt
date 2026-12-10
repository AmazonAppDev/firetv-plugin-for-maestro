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

package maestro.plugins.sdk.logs.android

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.Driver
import maestro.Maestro
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AndroidLogsClientTest {

    /** A Fire OS shell whose `logcat -b main -g` prints [mainBuffer]; `logcat -G` prints [setOutput]. */
    private class Device(mainBuffer: String, setOutput: String = "") {
        val driver: Driver = mockk(relaxed = true) {
            every { shell("logcat -b main -g", any()) } returns "main: ring buffer is $mainBuffer, max entry is 5120 B\n"
            every { shell(match { it.startsWith("logcat -G") }, any()) } returns setOutput
        }
        val client = AndroidLogsClient(Maestro(driver))
    }

    @Test
    fun `getBufferSize reads the main buffer in every Fire OS format`() {
        // Fire OS 6 and 7 print "Kb"; Fire OS 8 and later print "KiB" and "MiB".
        assertThat(Device("256Kb (245Kb consumed)").client.getBufferSize()).isEqualTo(256)
        assertThat(Device("256 KiB (247 KiB consumed)").client.getBufferSize()).isEqualTo(256)
        assertThat(Device("16 MiB (3 MiB consumed)").client.getBufferSize()).isEqualTo(16 * 1024)
        assertThat(Device("262144b (250000b consumed)").client.getBufferSize()).isEqualTo(256)
    }

    @Test
    fun `getBufferSize throws on output it doesn't recognize`() {
        val driver: Driver = mockk(relaxed = true) {
            every { shell("logcat -b main -g", any()) } returns "logcat: unknown option\n"
        }

        assertThrows<RuntimeException> { AndroidLogsClient(Maestro(driver)).getBufferSize() }
    }

    @Test
    fun `setBufferSize sets the default buffers and reads the size back`() {
        val device = Device("16 MiB (0 B consumed)")

        device.client.setBufferSize(16 * 1024)

        verify { device.driver.shell("logcat -G 16384K 2>&1", any()) }
    }

    @Test
    fun `setBufferSize expects whole MB back from 1 MB up`() {
        Device("1 MiB (0 B consumed)").client.setBufferSize(1500)
    }

    @Test
    fun `setBufferSize throws with logcat's output when the size doesn't change`() {
        val device = Device("256 KiB (247 KiB consumed)", setOutput = "failed to set the 'main' log size\n")

        val error = assertThrows<RuntimeException> { device.client.setBufferSize(16 * 1024) }

        assertThat(error).hasMessageThat().contains("256 KB after setting 16384 KB: failed to set the 'main' log size")
    }

    @Test
    fun `setBufferSize rejects sizes outside 64 KB to 256 MB without touching the device`() {
        val device = Device("256 KiB (247 KiB consumed)")

        assertThrows<IllegalArgumentException> { device.client.setBufferSize(63) }
        assertThrows<IllegalArgumentException> { device.client.setBufferSize(256 * 1024 + 1) }
        verify(exactly = 0) { device.driver.shell(any(), any()) }
    }
}
