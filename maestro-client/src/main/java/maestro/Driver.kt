/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *  Modifications Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro

import maestro.device.DeviceOrientation
import okio.Sink
import java.io.File

interface Driver {

    fun name(): String

    fun open()

    fun close()

    fun deviceInfo(): DeviceInfo

    fun launchApp(
        appId: String,
        launchArguments: Map<String, Any>,
    )

    fun stopApp(appId: String)

    fun killApp(appId: String)

    fun clearAppState(appId: String)

    fun clearKeychain()

    fun tap(point: Point)

    fun longPress(point: Point)

    fun pressKey(code: KeyCode)

    fun contentDescriptor(excludeKeyboardElements: Boolean = false): TreeNode

    fun scrollVertical()

    fun isKeyboardVisible(): Boolean

    fun swipe(start: Point, end: Point, durationMs: Long)

    fun swipe(swipeDirection: SwipeDirection, durationMs: Long)

    fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long)

    fun backPress()

    fun inputText(text: String)

    fun openLink(link: String, appId: String?, autoVerify: Boolean, browser: Boolean)

    fun hideKeyboard()

    fun takeScreenshot(out: Sink, compressed: Boolean)

    fun startScreenRecording(out: Sink): ScreenRecording

    fun setLocation(latitude: Double, longitude: Double)

    fun setOrientation(orientation: DeviceOrientation)

    fun eraseText(charactersToErase: Int)

    fun setProxy(host: String, port: Int)

    fun resetProxy()

    fun isShutdown(): Boolean

    fun isUnicodeInputSupported(): Boolean

    fun waitUntilScreenIsStatic(timeoutMs: Long): Boolean

    fun waitForAppToSettle(initialHierarchy: ViewHierarchy?, appId: String?, timeoutMs: Int? = null): ViewHierarchy?

    fun capabilities(): List<Capability>

    fun setPermissions(appId: String, permissions: Map<String, String>)

    fun addMedia(mediaFiles: List<File>)

    fun isAirplaneModeEnabled(): Boolean

    fun setAirplaneMode(enabled: Boolean)

    fun setAndroidChromeDevToolsEnabled(enabled: Boolean) = Unit

    fun queryOnDeviceElements(query: OnDeviceElementQuery): List<TreeNode> {
        return listOf()
    }

    // ── Fire TV device primitives ──
    // Default implementations throw UnsupportedOperationException for non-Fire TV platforms (configureWebContent
    // ignores a removal). FireOSDriver and VegaDriver override these with real implementations.

    fun shell(cmd: String, expectResponse: Boolean = true): String =
        throw UnsupportedOperationException("shell() is not supported on this platform")

    fun pressKey(key: maestro.amazon.AmazonKeyCode, longPress: Boolean = false): Unit =
        throw UnsupportedOperationException("pressKey(AmazonKeyCode) is not supported on this platform")

    /** Installs [config] as the web content profile, or removes the installed one with `null`; a removal is always accepted. */
    fun configureWebContent(config: maestro.amazon.webcontent.WebContentConfig?) {
        if (config != null) throw UnsupportedOperationException("Web content profiles are not supported on ${name()}")
    }

    fun pullFile(remotePath: String, localPath: String): Boolean =
        throw UnsupportedOperationException("pullFile() is not supported on this platform")

    fun pushFile(files: List<File>, destPath: String): Unit =
        throw UnsupportedOperationException("pushFile() is not supported on this platform")

    fun installApp(appFile: File): Boolean =
        throw UnsupportedOperationException("installApp() is not supported on this platform")

    fun rootDevice(): Boolean =
        throw UnsupportedOperationException("rootDevice() is not supported on this platform")

    /**
     * Re-establishes the driver session after a disruptive operation (reboot, factory reset).
     * FireOSDriver: calls open() (reinstalls APKs unconditionally — no guard).
     * VegaDriver: removes stale port forward, re-establishes, waits for AT.
     *
     * @param timeoutMs Budget hint — platforms have their own internal ceilings
     *                  (FireOS: ~15s via SERVER_LAUNCH_TIMEOUT_MS, Vega: 90s via AT polling).
     */
    fun reconnect(timeoutMs: Long = 30_000L): Unit =
        throw UnsupportedOperationException("reconnect() is not supported on this platform")

    /**
     * Blocks until the device disconnects from the host transport (e.g. after a reboot or factory
     * reset). Used to confirm a disruptive operation has taken effect before waiting for the device
     * to come back.
     *
     * @param timeoutMs Budget hint — platforms have their own internal ceilings.
     */
    fun waitForDisconnect(timeoutMs: Long): Unit =
        throw UnsupportedOperationException("waitForDisconnect() is not supported on this platform")

    /**
     * Blocks until the device is back and reachable on the host transport (e.g. after a reboot or
     * factory reset).
     *
     * @param timeoutMs Budget hint — platforms have their own internal ceilings.
     */
    fun waitForDevice(timeoutMs: Long): Unit =
        throw UnsupportedOperationException("waitForDevice() is not supported on this platform")

    // Fire TV device property — returns the OS version string for Fire TV devices, null for others.
    val osVersion: String?
        get() = null

}
