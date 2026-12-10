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

package maestro.plugins

import com.fasterxml.jackson.core.JsonLocation
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import maestro.Driver
import maestro.Maestro
import maestro.MaestroException
import maestro.js.JsEngine
import maestro.orchestra.ElementSelector
import maestro.orchestra.MaestroConfig
import maestro.orchestra.PluginCommand
import maestro.utils.Insights
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Paths

/**
 * Tests for PluginManager.
 *
 * TestPlugin is registered via META-INF/services in test resources,
 * so PluginManager discovers it via ServiceLoader at initialization.
 */
class PluginManagerTest {

    private val testLocation = JsonLocation.NA

    // TestPlugin parses a plain string and never calls parseSelector, so a minimal
    // context satisfies the now-required parameter without needing the OSS parser.
    private val testParseContext = PluginParseContext { raw ->
        ElementSelector(textRegex = raw as? String)
    }

    // ── Discovery ──

    @Test
    fun `isPluginCommand returns true for registered plugin`() {
        assertThat(PluginManager.isPluginCommand("testCommand")).isTrue()
    }

    @Test
    fun `isPluginCommand returns false for unknown command`() {
        assertThat(PluginManager.isPluginCommand("unknownCommand")).isFalse()
    }

    @Test
    fun `availableCommands includes testCommand`() {
        assertThat(PluginManager.availableCommands()).contains("testCommand")
    }

    @Test
    fun `pluginCount returns at least 1`() {
        assertThat(PluginManager.pluginCount()).isAtLeast(1)
    }

    // ── Parsing: string form ──

    @Test
    fun `parsePluginCommand with string content returns PluginCommand`() {
        val result = PluginManager.parsePluginCommand("testCommand", "hello", testLocation, testParseContext)

        assertThat(result).isNotNull()
        assertThat(result!!.pluginName).isEqualTo("testCommand")
        assertThat(result.pluginDescription).isEqualTo("Test command: hello (count=1)")
        assertThat(result.optional).isFalse()
        assertThat(result.label).isNull()
    }

    @Test
    fun `parsePluginCommand returns null for unknown plugin`() {
        val result = PluginManager.parsePluginCommand("nonExistent", "data", testLocation, testParseContext)
        assertThat(result).isNull()
    }

    // ── Parsing: map form ──

    @Test
    fun `parsePluginCommand with map content parses correctly`() {
        val yamlContent = mapOf("value" to "world", "count" to 3)
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        assertThat(result).isNotNull()
        assertThat(result!!.pluginDescription).isEqualTo("Test command: world (count=3)")
    }

    // ── Framework metadata extraction ──

    @Test
    fun `parsePluginCommand extracts label from YAML map`() {
        val yamlContent = mapOf("value" to "test", "label" to "My Label")
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        assertThat(result).isNotNull()
        assertThat(result!!.label).isEqualTo("My Label")
    }

    @Test
    fun `parsePluginCommand extracts optional from YAML map`() {
        val yamlContent = mapOf("value" to "test", "optional" to true)
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        assertThat(result).isNotNull()
        assertThat(result!!.optional).isTrue()
    }

    @Test
    fun `parsePluginCommand strips label and optional before passing to plugin`() {
        val yamlContent = mapOf("value" to "stripped", "label" to "L", "optional" to true)
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        // Plugin receives only {value=stripped} — label/optional stripped
        // If plugin received label/optional, parseCommand would fail on unknown keys
        assertThat(result).isNotNull()
        assertThat(result!!.pluginDescription).isEqualTo("Test command: stripped (count=1)")
        assertThat(result.label).isEqualTo("L")
        assertThat(result.optional).isTrue()
    }

    @Test
    fun `parsePluginCommand defaults optional to false when not present`() {
        val yamlContent = mapOf("value" to "test")
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        assertThat(result!!.optional).isFalse()
    }

    @Test
    fun `parsePluginCommand defaults label to null when not present`() {
        val yamlContent = mapOf("value" to "test")
        val result = PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)

        assertThat(result!!.label).isNull()
    }

    // ── Error handling ──

    @Test
    fun `parsePluginCommand with null content throws from plugin`() {
        assertThrows<IllegalArgumentException> {
            PluginManager.parsePluginCommand("testCommand", null, testLocation, testParseContext)
        }
    }

    @Test
    fun `parsePluginCommand with missing required field throws from plugin`() {
        val yamlContent = mapOf("count" to 5) // missing "value"
        assertThrows<IllegalArgumentException> {
            PluginManager.parsePluginCommand("testCommand", yamlContent, testLocation, testParseContext)
        }
    }

    // ── Execution ──

    @Test
    fun `executePluginCommand dispatches to android handler`() {
        val command = PluginManager.parsePluginCommand("testCommand", "hello", testLocation, testParseContext)!!
        val context = createMockContext("AndroidDriver")

        val result = PluginManager.executePluginCommand(command, context)
        assertThat(result).isFalse() // TestPlugin handlers return false
    }

    @Test
    fun `executePluginCommand dispatches to vega handler`() {
        val command = PluginManager.parsePluginCommand("testCommand", "hello", testLocation, testParseContext)!!
        val context = createMockContext("VegaDriver")

        val result = PluginManager.executePluginCommand(command, context)
        assertThat(result).isFalse()
    }

    @Test
    fun `executePluginCommand throws for unknown plugin name`() {
        val command = PluginCommand(
            pluginName = "nonExistent",
            commandData = "data",
            pluginDescription = "test",
        )
        val context = createMockContext("AndroidDriver")

        assertThrows<IllegalStateException> {
            PluginManager.executePluginCommand(command, context)
        }
    }

    @Test
    fun `executePluginCommand throws for unsupported platform`() {
        val command = PluginManager.parsePluginCommand("testCommand", "hello", testLocation, testParseContext)!!
        val context = createMockContext("WebDriver") // unsupported

        assertThrows<UnsupportedOperationException> {
            PluginManager.executePluginCommand(command, context)
        }
    }

    @Test
    fun `executePluginCommand tells the flow author where a command without a handler runs`() {
        val command = PluginManager.parsePluginCommand("testCommand", "hello", testLocation, testParseContext)!!
        val context = createMockContext("IOSDriver") // TestPlugin has no iOS handler

        val error = assertThrows<UnsupportedOperationException> {
            PluginManager.executePluginCommand(command, context)
        }
        assertThat(error).hasMessageThat().isEqualTo("testCommand is not supported on iOS; it runs on Fire OS / Android, Vega.")
    }

    // ── Handler errors (Orchestra applies optional: true only to a MaestroException) ──

    @Test
    fun `executePluginCommand reports a handler runtime error as a MaestroException`() {
        val command = PluginManager.parsePluginCommand("testCommand", "throw-state", testLocation, testParseContext)!!
        val context = createMockContext("AndroidDriver")

        val error = assertThrows<MaestroException.InvalidCommand> {
            PluginManager.executePluginCommand(command, context)
        }
        assertThat(error).hasMessageThat().isEqualTo("testCommand failed: handler state error")
        assertThat(error).hasCauseThat().isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `executePluginCommand reports a handler IO error as a MaestroException`() {
        val command = PluginManager.parsePluginCommand("testCommand", "throw-io", testLocation, testParseContext)!!
        val context = createMockContext("AndroidDriver")

        val error = assertThrows<MaestroException.InvalidCommand> {
            PluginManager.executePluginCommand(command, context)
        }
        assertThat(error).hasCauseThat().isInstanceOf(java.io.IOException::class.java)
    }

    @Test
    fun `executePluginCommand passes a MaestroException through unchanged`() {
        val command = PluginManager.parsePluginCommand("testCommand", "throw-maestro", testLocation, testParseContext)!!
        val context = createMockContext("AndroidDriver")

        val error = assertThrows<MaestroException.DriverTimeout> {
            PluginManager.executePluginCommand(command, context)
        }
        assertThat(error).hasMessageThat().isEqualTo("driver timed out")
    }

    @Test
    fun `executePluginCommand lets cancellation through so a cancelled flow is not reported as a failure`() {
        val command = PluginManager.parsePluginCommand("testCommand", "throw-cancel", testLocation, testParseContext)!!
        val context = createMockContext("AndroidDriver")

        assertThrows<java.util.concurrent.CancellationException> {
            PluginManager.executePluginCommand(command, context)
        }
    }

    // ── evaluateScripts default ──

    @Test
    fun `evaluateScripts default returns data unchanged`() {
        // Call through CommandPlugin<Any> typed reference to exercise DefaultImpls
        @Suppress("UNCHECKED_CAST")
        val plugin: CommandPlugin<Any> = TestPlugin() as CommandPlugin<Any>
        val data = TestCommandData(value = "original", count = 42)
        val jsEngine = mockk<JsEngine>(relaxed = true)

        val result = plugin.evaluateScripts(data, jsEngine)
        assertThat(result).isEqualTo(data)
    }

    // ── Discovery / Logger coverage ──

    @Test
    fun `plugin discovery logs and registers correctly`() {
        // This exercises the lazy init block with LOGGER.info calls
        // pluginCount triggers lazy init → ServiceLoader → LOGGER.info per plugin + summary
        val count = PluginManager.pluginCount()
        assertThat(count).isGreaterThan(0)

        // Verify the discovered plugin is functional
        val commands = PluginManager.availableCommands()
        assertThat(commands).isNotEmpty()
        assertThat(commands).contains("testCommand")
    }

    // ── Helper ──

    private fun createMockContext(driverClassName: String): PluginExecutionContext {
        // Use named stub classes so PlatformType.resolve matches by simpleName
        val driver: Driver = when (driverClassName) {
            "AndroidDriver" -> AndroidDriver()
            "FireOSDriver" -> FireOSDriver()
            "VegaDriver" -> VegaDriver()
            "IOSDriver" -> IOSDriver()
            else -> mockk(relaxed = true) // unknown simpleName — will fail resolve
        }

        val maestro = mockk<Maestro>(relaxed = true)
        every { maestro.driver } returns driver

        return PluginExecutionContext(
            maestro = maestro,
            jsEngine = mockk(relaxed = true),
            config = null,
            httpClient = null,
            screenshotsDir = null,
            insights = mockk(relaxed = true),
            lookupTimeoutMs = 5000,
            pluginsdk = mockk(relaxed = true),
            orchestration = mockk(relaxed = true),
        )
    }
}
