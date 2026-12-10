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

package maestro.plugins.firetv.navigateto

import com.fasterxml.jackson.core.JsonLocation
import io.mockk.every
import io.mockk.mockk
import maestro.js.JsEngine
import maestro.orchestra.ElementSelector
import maestro.plugins.PluginParseContext
import maestro.plugins.PluginValidationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NavigateToDirectionTest {

    private val plugin = NavigateToPlugin()
    private val context = PluginParseContext { raw -> ElementSelector(textRegex = (raw as Map<*, *>)["text"] as String) }

    private fun parse(direction: String) =
        plugin.parseCommand(mapOf("text" to "Settings", "direction" to direction), JsonLocation.NA, context)

    @Test
    fun `the four D-pad directions are accepted`() {
        for (direction in listOf("Remote Dpad Up", "Remote Dpad Down", "Remote Dpad Left", "Remote Dpad Right", "remote dpad down")) {
            assertEquals(direction, parse(direction).direction)
        }
    }

    @Test
    fun `other keys and misspelt names are rejected when the flow is parsed`() {
        for (direction in listOf("Remote Dpad Center", "Home", "Remote Media Play Pause", "Remote Dpad Dwn")) {
            val error = assertThrows<PluginValidationException>(direction) { parse(direction) }
            assertTrue(error.message!!.contains("Remote Dpad Down"), error.message)
        }
    }

    @Test
    fun `a script-supplied direction is checked once it is resolved`() {
        val deferred = parse("\${dir}")
        assertEquals("\${dir}", deferred.direction)

        val jsEngine = mockk<JsEngine>(relaxed = true)
        every { jsEngine.evaluateScript("dir", any(), any(), any()) } returns "Remote Dpad Right"
        assertEquals("Remote Dpad Right", plugin.evaluateScripts(deferred, jsEngine).direction)

        every { jsEngine.evaluateScript("dir", any(), any(), any()) } returns "Remote Dpad Center"
        assertThrows<PluginValidationException> { plugin.evaluateScripts(deferred, jsEngine) }
    }

    @Test
    fun `a direction that is not a string is rejected instead of being ignored`() {
        for (value in listOf<Any>(5, listOf("Remote Dpad Down"), true)) {
            val error = assertThrows<PluginValidationException>(value.toString()) {
                plugin.parseCommand(mapOf("text" to "Settings", "direction" to value), JsonLocation.NA, context)
            }
            assertTrue(error.message!!.contains("must be a string"), error.message)
        }
    }
}
