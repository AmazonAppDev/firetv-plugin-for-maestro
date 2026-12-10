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

package maestro.plugins.firetv.recoverdevice

import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.PluginValidationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecoverDeviceParseTest {

    private val plugin = RecoverDevicePlugin()

    private fun parse(yaml: Any?) = plugin.parseCommand(yaml, JsonLocation.NA)

    @Test
    fun `expectsDeviceMissing true or false is parsed, with an optional timeout`() {
        assertEquals(RecoverDeviceData(expectsDeviceMissing = true), parse(mapOf("expectsDeviceMissing" to true)))
        assertEquals(RecoverDeviceData(expectsDeviceMissing = false), parse(mapOf("expectsDeviceMissing" to false)))
        assertEquals(
            RecoverDeviceData(expectsDeviceMissing = true, timeout = 300_000),
            parse(mapOf("expectsDeviceMissing" to true, "timeout" to 300_000)),
        )
    }

    @Test
    fun `a missing expectsDeviceMissing, or no arguments as in the former driverReconnect, is a parse error`() {
        val missing = assertThrows<PluginValidationException> { parse(mapOf("timeout" to 1000)) }
        assertTrue(missing.message!!.contains("expectsDeviceMissing"), missing.message)

        val bare = assertThrows<PluginValidationException> { parse(null) }
        assertTrue(bare.message!!.contains("expectsDeviceMissing"), bare.message)
    }
}
