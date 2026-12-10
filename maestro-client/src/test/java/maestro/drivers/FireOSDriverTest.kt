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
import io.mockk.verify
import maestro.Point
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.amazon.AmazonKeyCode
import maestro.amazon.webcontent.WebContentConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/**
 * Unit tests for FireOSDriver.
 *
 * Tests verify:
 * 1. Key code mapping produces correct Android integer keycodes
 * 2. launchApp() handles activity, action, and default modes
 * 3. shell() handles success, errors, and disconnection scenarios
 * 4. pressKey() with long-press flag
 * 5. detectFireOSVersionOrNull() identifies FireOS vs non-FireOS devices
 * 6. The web content engine runs only while a configureWebContent profile is installed
 */
class FireOSDriverTest {

    private val mockDadb = mockk<Dadb>(relaxed = true)
    private val mockAndroidDriver = mockk<AndroidDriver>(relaxed = true)
    // an anchor the engine finds in the trees below, so a profiled read reaches the device for the browser sockets
    private val profile = WebContentConfig(anchors = listOf("com.amazon.tv.livetv:id/interactive_app_view"))

    private fun createDriver(version: String = "8.0") =
        FireOSDriver(mockAndroidDriver, mockDadb, version)

    // ==================== Key Code Mapping Tests ====================

    @Test
    fun `pressKey ENTER should send keycode 66`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.ENTER)

        verify { mockDadb.shell("input keyevent 66") }
    }

    @Test
    fun `pressKey BACK should send keycode 4`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.BACK)

        verify { mockDadb.shell("input keyevent 4") }
    }

    @Test
    fun `pressKey HOME should send keycode 3`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.HOME)

        verify { mockDadb.shell("input keyevent 3") }
    }

    @Test
    fun `pressKey REMOTE_UP should send keycode 19`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.REMOTE_UP)

        verify { mockDadb.shell("input keyevent 19") }
    }

    @Test
    fun `pressKey REMOTE_CENTER should send keycode 23`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.REMOTE_CENTER)

        verify { mockDadb.shell("input keyevent 23") }
    }

    @Test
    fun `pressKey TAB should send keycode 61`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.TAB)

        verify { mockDadb.shell("input keyevent 61") }
    }

    @Test
    fun `pressKey POWER should send keycode 26`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.POWER)

        verify { mockDadb.shell("input keyevent 26") }
    }

    // ==================== Long Press Tests ====================

    @Test
    fun `pressKey with longPress=true should use --longpress flag`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.REMOTE_CENTER, longPress = true)

        verify { mockDadb.shell("input keyevent --longpress 23") }
    }

    @Test
    fun `pressKey with longPress=false should send regular keyevent`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.pressKey(AmazonKeyCode.REMOTE_CENTER, longPress = false)

        verify { mockDadb.shell("input keyevent 23") }
    }

    // ==================== Shell Tests ====================

    @Test
    fun `shell should return output on success`() {
        val driver = createDriver()
        every { mockDadb.shell("echo hello") } returns AdbShellResponse("hello\n", "", 0)

        val result = driver.shell("echo hello")

        assertEquals("hello\n", result)
    }

    @Test
    fun `shell should throw IOException on non-zero exit code`() {
        val driver = createDriver()
        every { mockDadb.shell("bad command") } returns AdbShellResponse("", "error msg", 1)

        assertThrows<IOException> {
            driver.shell("bad command")
        }
    }

    @Test
    fun `shell with expectResponse=false should not throw on disconnection`() {
        val driver = createDriver()
        every { mockDadb.shell("reboot") } throws IOException("connection reset")

        // Should not throw — disconnection is expected for reboot
        val result = driver.shell("reboot", expectResponse = false)

        assertEquals("", result)
    }

    @Test
    fun `shell with expectResponse=true should throw on disconnection`() {
        val driver = createDriver()
        every { mockDadb.shell("some command") } throws IOException("connection reset")

        assertThrows<IOException> {
            driver.shell("some command", expectResponse = true)
        }
    }

    // ==================== LaunchApp Tests ====================

    @Test
    fun `launchApp with activity argument should use am start -n`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.launchApp("com.example.app", mapOf("activity" to ".MainActivity"))

        verify { mockDadb.shell("am start -n com.example.app/.MainActivity") }
    }

    @Test
    fun `launchApp with action argument should use am start -a`() {
        val driver = createDriver()
        every { mockDadb.shell(any()) } returns AdbShellResponse("", "", 0)

        driver.launchApp("com.example.app", mapOf("action" to "android.intent.action.VIEW"))

        verify { mockDadb.shell("am start -a android.intent.action.VIEW") }
    }

    @Test
    fun `launchApp without activity or action should delegate to androidDriver`() {
        val driver = createDriver()

        driver.launchApp("com.example.app", emptyMap())

        verify { mockAndroidDriver.launchApp("com.example.app", emptyMap()) }
    }

    // ==================== Detection Tests ====================

    @Test
    fun `detectFireOSVersionOrNull should return version for FireOS device`() {
        every { mockDadb.shell("getprop ro.build.version.fireos") } returns
            AdbShellResponse("8.0\n", "", 0)

        val result = FireOSDriver.detectFireOSVersionOrNull(mockDadb)

        assertEquals("8.0", result)
    }

    @Test
    fun `detectFireOSVersionOrNull should fallback to manufacturer check`() {
        every { mockDadb.shell("getprop ro.build.version.fireos") } returns
            AdbShellResponse("\n", "", 0)
        every { mockDadb.shell("getprop ro.product.manufacturer") } returns
            AdbShellResponse("Amazon\n", "", 0)
        every { mockDadb.shell("getprop ro.system.build.version.release") } returns
            AdbShellResponse("14\n", "", 0)

        val result = FireOSDriver.detectFireOSVersionOrNull(mockDadb)

        assertEquals("14", result)
    }

    @Test
    fun `detectFireOSVersionOrNull should return null for non-Amazon device`() {
        every { mockDadb.shell("getprop ro.build.version.fireos") } returns
            AdbShellResponse("\n", "", 0)
        every { mockDadb.shell("getprop ro.product.manufacturer") } returns
            AdbShellResponse("Google\n", "", 0)

        val result = FireOSDriver.detectFireOSVersionOrNull(mockDadb)

        assertNull(result)
    }

    @Test
    fun `detectFireOSVersionOrNull should return null on exception`() {
        every { mockDadb.shell(any()) } throws IOException("device disconnected")

        val result = FireOSDriver.detectFireOSVersionOrNull(mockDadb)

        assertNull(result)
    }

    // ==================== osVersion Property ====================

    @Test
    fun `osVersion should return the version passed at construction`() {
        val driver = createDriver("7.3.2.1")

        assertEquals("7.3.2.1", driver.osVersion)
    }

    // ==================== Web content (DevTools) ====================

    @Test
    fun `DevTools flag reaches AndroidDriver without a profile and is withheld while one is installed`() {
        val driver = createDriver()

        driver.setAndroidChromeDevToolsEnabled(true)
        verify(exactly = 1) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(true) }

        driver.configureWebContent(profile)
        driver.setAndroidChromeDevToolsEnabled(true)
        verify(exactly = 2) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(false) }
        verify(exactly = 1) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(true) }

        driver.configureWebContent(null)
        verify(exactly = 2) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(true) }
    }

    @Test
    fun `removing a profile hands back the flag the flow asked for, false when it never asked`() {
        val driver = createDriver()

        driver.configureWebContent(profile)
        driver.configureWebContent(null)

        verify(exactly = 0) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(true) }
        verify(exactly = 2) { mockAndroidDriver.setAndroidChromeDevToolsEnabled(false) }
    }

    @Test
    fun `contentDescriptor runs the engine only while a profile is installed, header or not`() {
        val driver = createDriver()
        // a tree with the profile's anchor gives the engine a reason to look for browser sockets on the device
        val tree = TreeNode(
            attributes = mutableMapOf("text" to "plain"),
            children = listOf(TreeNode(attributes = mutableMapOf("resource-id" to "com.amazon.tv.livetv:id/interactive_app_view"))),
        )
        every { mockAndroidDriver.contentDescriptor(true) } returns tree

        assertSame(tree, driver.contentDescriptor(true))
        verify(exactly = 0) { mockDadb.shell("cat /proc/net/unix") }

        driver.configureWebContent(profile)
        assertSame(tree, driver.contentDescriptor(true))
        verify(exactly = 1) { mockDadb.shell("cat /proc/net/unix") }

        driver.configureWebContent(null)
        assertSame(tree, driver.contentDescriptor(true))
        verify(exactly = 1) { mockDadb.shell("cat /proc/net/unix") }
    }

    @Test
    fun `a read the engine cannot complete returns the native tree`() {
        val driver = createDriver()
        val tree = TreeNode(attributes = mutableMapOf("resource-id" to "com.amazon.tv.livetv:id/interactive_app_view"))
        every { mockAndroidDriver.contentDescriptor(true) } returns tree
        every { mockDadb.shell("cat /proc/net/unix") } returns AdbShellResponse("", "Permission denied", 1)

        driver.configureWebContent(profile)

        assertSame(tree, driver.contentDescriptor(true))
        verify(exactly = 1) { mockDadb.shell("cat /proc/net/unix") }
    }

    @Test
    fun `waitForAppToSettle delegates to AndroidDriver unless a profile is installed`() {
        val driver = createDriver()
        every { mockAndroidDriver.contentDescriptor(any()) } returns TreeNode(attributes = mutableMapOf("text" to "plain"))

        driver.waitForAppToSettle(null, "com.amazon.tv.livetv", 500)
        verify(exactly = 1) { mockAndroidDriver.waitForAppToSettle(null, "com.amazon.tv.livetv", 500) }

        // with a profile both forms, appId or not, poll this driver's trees
        driver.configureWebContent(profile)
        val settled = driver.waitForAppToSettle(null, "com.amazon.tv.livetv", null)
        verify(exactly = 0) { mockAndroidDriver.waitForAppToSettle(null, "com.amazon.tv.livetv", null) }
        assertEquals("plain", settled!!.root.attributes["text"])
    }

    // ==================== Tap and long press ====================

    private fun touchscreen(present: Boolean) {
        every { mockDadb.shell("pm has-feature android.hardware.touchscreen") } returns
            AdbShellResponse(if (present) "true\n" else "false\n", "", if (present) 0 else 1)
    }

    /** One focusable "OK" button at [200,200][400,300], focused when [focused] is true. */
    private fun screenWithButton(focused: Boolean) {
        val button = TreeNode(
            attributes = mutableMapOf("bounds" to "[200,200][400,300]", "focusable" to "true", "text" to "OK"),
            focused = focused,
        )
        every { mockAndroidDriver.waitForAppToSettle(null, null, null) } returns
            ViewHierarchy(TreeNode(attributes = mutableMapOf("bounds" to "[0,0][1920,1080]"), children = listOf(button)))
    }

    @Test
    fun `tap on a device with a touchscreen injects a touch, as AndroidDriver does`() {
        val driver = createDriver()
        touchscreen(present = true)

        driver.tap(Point(300, 250))

        verify(exactly = 1) { mockAndroidDriver.tap(Point(300, 250)) }
        verify(exactly = 0) { mockDadb.shell(match { it.startsWith("input keyevent") }) }
    }

    @Test
    fun `tap on a TV presses CENTER on the focused element instead of injecting a touch`() {
        val driver = createDriver()
        touchscreen(present = false)
        every { mockDadb.shell(match { it.startsWith("input keyevent") }) } returns AdbShellResponse("", "", 0)
        screenWithButton(focused = true)

        driver.tap(Point(300, 250))

        verify(exactly = 0) { mockAndroidDriver.tap(any()) }
        verify(exactly = 1) { mockDadb.shell("input keyevent 23") }
    }

    @Test
    fun `long press on a TV long-presses CENTER on the focused element`() {
        val driver = createDriver()
        touchscreen(present = false)
        every { mockDadb.shell(match { it.startsWith("input keyevent") }) } returns AdbShellResponse("", "", 0)
        screenWithButton(focused = true)

        driver.longPress(Point(300, 250))

        verify(exactly = 0) { mockAndroidDriver.longPress(any()) }
        verify(exactly = 1) { mockDadb.shell("input keyevent --longpress 23") }
    }

    @Test
    fun `tap on a TV where nothing is focusable fails without pressing CENTER`() {
        val driver = createDriver()
        touchscreen(present = false)
        screenWithButton(focused = true)

        val error = assertThrows<maestro.MaestroException.AssertionFailure> { driver.tap(Point(1800, 1000)) }

        assertTrue(error.message.contains("no element that can take focus"))
        verify(exactly = 0) { mockDadb.shell("input keyevent 23") }
        verify(exactly = 0) { mockAndroidDriver.tap(any()) }
    }

    @Test
    fun `the touchscreen is checked once per session`() {
        val driver = createDriver()
        touchscreen(present = true)

        driver.tap(Point(1, 1))
        driver.tap(Point(2, 2))

        verify(exactly = 1) { mockDadb.shell("pm has-feature android.hardware.touchscreen") }
    }
}
