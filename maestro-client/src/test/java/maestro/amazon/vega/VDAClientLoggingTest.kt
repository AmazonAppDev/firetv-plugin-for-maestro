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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VDAClientLoggingTest {

    private val logLines = "Nov 05 22:08:56.503407 vega-tv appmanager[936]: I something private\n".repeat(1000)

    @Test
    fun `device log lines are reported by size only`() {
        for (command in listOf("D=${VegaConstants.LOG_CAPTURE_PREFIX}; C=\$D/capture; s=\$(wc -c < \$C.txt)", "journalctl --no-pager -q", "loggingctl log -S now")) {
            val line = loggedOutput("stdout", logLines, command)!!
            assertEquals("stdout: ${logLines.length} characters of device log (not logged)", line)
        }
    }

    @Test
    fun `other output is logged up to 2000 characters`() {
        assertEquals("stdout: en-US", loggedOutput("stdout", "en-US", "vdcm get x"))
        val long = loggedOutput("stdout", "x".repeat(5000), "vlcm dump-state")!!
        assertTrue(long.startsWith("stdout (first 2000 of 5000 characters): "), long)
        assertEquals(2000, long.substringAfter("characters): ").length)
        assertNull(loggedOutput("stderr", "", "vlcm list"))
    }
}
