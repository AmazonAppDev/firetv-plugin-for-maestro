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
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * A shell command that vda couldn't deliver because it lost the device (a Vega TV's USB connection resets late in a
 * boot) waits for the device and runs once more. A fake vda script stands in for the real one.
 */
class VDAClientLostDeviceTest {

    @TempDir
    lateinit var dir: Path

    private lateinit var vda: File

    @BeforeEach
    fun setUp() {
        assumeTrue(File("/bin/sh").exists(), "needs /bin/sh")
        vda = dir.resolve("vda").toFile()
    }

    /**
     * The fake vda logs each call to calls.txt. `shell` fails with vda's "not found" error until the file back
     * exists; `wait-for-device` creates it when [deviceReturns], else fails.
     */
    private fun fakeVda(deviceReturns: Boolean, startsLost: Boolean = true, otherError: Boolean = false) {
        val d = dir.toString()
        if (!startsLost) File(d, "back").createNewFile()
        vda.writeText(
            """
            |#!/bin/sh
            |echo "${'$'}3" >> $d/calls.txt
            |case "${'$'}3" in
            |  shell)
            |    ${if (otherError) "echo \"sh: nope: not found\" >&2; exit 127" else ":"}
            |    if [ -f $d/back ]; then echo "ran: ${'$'}4"; exit 0; fi
            |    echo "vda: device '${'$'}2' not found" >&2; exit 1;;
            |  wait-for-device)
            |    ${if (deviceReturns) "touch $d/back; exit 0" else "echo \"error: timeout\" >&2; exit 1"};;
            |esac
            """.trimMargin() + "\n"
        )
        vda.setExecutable(true)
    }

    private fun calls() = File(dir.toString(), "calls.txt").readLines()

    @Test
    fun `a command vda couldn't deliver runs again once the device is back`() {
        fakeVda(deviceReturns = true)

        val result = VDAClient("G0V0MA0123456789", vda.path).shellResult("cat /proc/uptime")

        assertEquals(VDAClient.ShellResult(0, "ran: cat /proc/uptime", ""), result)
        assertEquals(listOf("shell", "wait-for-device", "shell"), calls())
    }

    @Test
    fun `when the device doesn't come back the first answer is returned`() {
        fakeVda(deviceReturns = false)

        val result = VDAClient("G0V0MA0123456789", vda.path).shellResult("cat /proc/uptime")

        assertEquals(1, result.exitCode)
        assertEquals("vda: device 'G0V0MA0123456789' not found", result.stderr)
        assertEquals(listOf("shell", "wait-for-device"), calls())
    }

    @Test
    fun `other failures and successes run once`() {
        fakeVda(deviceReturns = true, startsLost = false)
        assertEquals("ran: true", VDAClient("G0V0MA0123456789", vda.path).shell("true"))

        fakeVda(deviceReturns = true, startsLost = false, otherError = true)
        assertEquals(127, VDAClient("G0V0MA0123456789", vda.path).shellResult("nope").exitCode)

        assertEquals(listOf("shell", "shell"), calls())
    }
}
