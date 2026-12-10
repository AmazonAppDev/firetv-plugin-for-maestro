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

package maestro.drivers

import dadb.AdbShellResponse
import dadb.Dadb
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class AndroidDriverLaunchTest {

    private val dadb = mockk<Dadb>()

    @Test
    fun `without llkd the driver is launched as before`() {
        assertEquals(
            "am instrument -w -m -e debug false -e class 'dev.mobile.maestro.MaestroDriverService#grpcServer' " +
                "-e port 7001 dev.mobile.maestro.test/androidx.test.runner.AndroidJUnitRunner &\n",
            instrumentationCommand(apiLevel = 30, port = 7001, waitForAm = false),
        )
    }

    @Test
    fun `with llkd the shell waits for the backgrounded am`() {
        assertEquals(
            "am instrument -w -m -e debug false -e class 'dev.mobile.maestro.MaestroDriverService#grpcServer' " +
                "-e port 7001 dev.mobile.maestro.test/androidx.test.runner.AndroidJUnitRunner & wait\n",
            instrumentationCommand(apiLevel = 30, port = 7001, waitForAm = true),
        )
    }

    @Test
    fun `protobuf output is requested only from API 26`() {
        assertFalse(instrumentationCommand(apiLevel = 25, port = 7001, waitForAm = false).contains(" -m "))
        assertTrue(instrumentationCommand(apiLevel = 26, port = 7001, waitForAm = false).contains(" -m "))
    }

    @Test
    fun `llkd is running when pidof finds it`() {
        every { dadb.shell("pidof llkd") } returns AdbShellResponse("443\n", "", 0)

        assertTrue(dadb.isLlkdRunning())
    }

    @Test
    fun `llkd is not running when pidof finds nothing`() {
        every { dadb.shell("pidof llkd") } returns AdbShellResponse("", "", 1)

        assertFalse(dadb.isLlkdRunning())
    }

    @Test
    fun `llkd counts as not running when the device cannot answer`() {
        every { dadb.shell("pidof llkd") } throws IOException("device offline")

        assertFalse(dadb.isLlkdRunning())
    }
}
