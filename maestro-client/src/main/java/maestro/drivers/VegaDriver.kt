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

import maestro.*
import maestro.amazon.AmazonKeyCode
import maestro.device.DeviceOrientation
import maestro.amazon.vega.JsonRPCClient
import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VegaConstants
import maestro.amazon.vega.methods.*
import okio.Sink
import org.slf4j.LoggerFactory
import java.io.File

/**
 * Vega Driver for Vega OS devices using VDA + JsonRPC.
 *
 * Thin delegation layer — all logic lives in modular operation classes
 * under maestro.amazon.vega.methods. This keeps VegaDriver focused on
 * implementing the Driver interface contract.
 *
 * Architecture:
 * - VDAClient: Device commands (shell, port forwarding, file transfer)
 * - JsonRPCClient: UI automation (tap, hierarchy via Automation Toolkit)
 * - VegaXmlParser: Normalizes Vega XML to FireOS format for test parity
 *
 * This class is `open` to support future Vega OS version-specific subclasses.
 *
 * @param deviceId Device identifier (serial for a local device, host:port for a remote one)
 * @param driverHostPort Optional port override for Automation Toolkit connection
 */
open class VegaDriver(
    private val deviceId: String,
    driverHostPort: Int? = null,
    private val vegaOsVersion: String? = null,
) : Driver {

    private val hostPort: Int = driverHostPort ?: VegaConstants.Ports.AUTOMATION_TOOLKIT_PORT
    private val vdaClient = VDAClient(deviceId)
    private val jsonRpc: JsonRPCClient = JsonRPCClient("http://localhost:$hostPort/jsonrpc") { deviceOps.restorePortForward() }

    // Modular operation handlers
    private val deviceOps: VegaDeviceOperations = VegaDeviceOperations(deviceId, vdaClient, jsonRpc, hostPort)
    private val appOps = VegaAppOperations(vdaClient, { deviceOps.ensureDriverInitialized() }, { ViewHierarchy(uiOps.contentDescriptor(false)) })
    private val inputOps = VegaInputOperations(vdaClient, jsonRpc, { deviceOps.isTouchscreen() }) { deviceOps.ensureDriverInitialized() }
    private val uiOps = VegaUIOperations(jsonRpc, { deviceOps.ensureDriverInitialized() }, this)
    private val keyboardOps = VegaKeyboardOperations(vdaClient, jsonRpc) { deviceOps.ensureDriverInitialized() }
    private val systemOps = VegaSystemOperations(vdaClient) { deviceOps.ensureDriverInitialized() }
    private val naOps = VegaNotApplicableOperations()

    // ── Fire TV device property ──
    override val osVersion: String? = vegaOsVersion

    // ── Device lifecycle ──
    override fun name() = deviceOps.name()
    override fun open() = deviceOps.open()
    override fun close() = deviceOps.close()
    override fun deviceInfo() = deviceOps.deviceInfo()
    override fun isShutdown() = deviceOps.isShutdown()
    override fun capabilities() = deviceOps.capabilities()

    // ── App lifecycle ──
    override fun launchApp(appId: String, launchArguments: Map<String, Any>) = appOps.launchApp(appId, launchArguments)
    override fun stopApp(appId: String) = appOps.stopApp(appId)
    override fun killApp(appId: String) = appOps.killApp(appId)
    override fun openLink(link: String, appId: String?, autoVerify: Boolean, browser: Boolean) = appOps.openLink(link, appId, autoVerify, browser)

    // ── Input ──
    override fun tap(point: Point) = inputOps.tap(point)
    override fun longPress(point: Point) = inputOps.longPress(point)
    override fun pressKey(code: KeyCode) = inputOps.pressKey(code)
    override fun inputText(text: String) = inputOps.inputText(text)
    override fun eraseText(charactersToErase: Int) = inputOps.eraseText(charactersToErase)
    override fun backPress() = inputOps.backPress()

    // ── UI ──
    override fun contentDescriptor(excludeKeyboardElements: Boolean) = uiOps.contentDescriptor(excludeKeyboardElements)
    override fun takeScreenshot(out: Sink, compressed: Boolean) = uiOps.takeScreenshot(out, compressed)
    override fun waitForAppToSettle(initialHierarchy: ViewHierarchy?, appId: String?, timeoutMs: Int?) = uiOps.waitForAppToSettle(initialHierarchy, appId, timeoutMs)
    override fun waitUntilScreenIsStatic(timeoutMs: Long) = uiOps.waitUntilScreenIsStatic(timeoutMs)

    // ── Keyboard ──
    override fun hideKeyboard() = keyboardOps.hideKeyboard()
    override fun isKeyboardVisible() = keyboardOps.isKeyboardVisible()
    override fun isUnicodeInputSupported() = keyboardOps.isUnicodeInputSupported()

    // ── Fire TV device primitives ──
    override fun shell(cmd: String, expectResponse: Boolean) = systemOps.executeShell(cmd, expectResponse)
    override fun pressKey(key: AmazonKeyCode, longPress: Boolean) = inputOps.pressKey(key, longPress)
    override fun pullFile(remotePath: String, localPath: String) = systemOps.pullFile(remotePath, localPath)
    override fun pushFile(files: List<File>, destPath: String) = systemOps.pushFile(files, destPath)
    override fun rootDevice() = systemOps.rootDevice()
    override fun reconnect(timeoutMs: Long) = deviceOps.reconnect(timeoutMs)
    // VDA wait commands take seconds; the Driver interface uses milliseconds.
    override fun waitForDisconnect(timeoutMs: Long) = vdaClient.waitForDisconnect(vdaWaitSeconds(timeoutMs))
    override fun waitForDevice(timeoutMs: Long) = vdaClient.waitForDevice(vdaWaitSeconds(timeoutMs))

    /** Reboots the device with `vda reboot`: the shell of Vega user builds has no reboot command. */
    fun reboot() = vdaClient.reboot()

    /**
     * Runs [command] in the device shell when this session closes (best effort); a later [key] replaces an earlier
     * one. The Fire TV plugin's clearLogs uses it to stop and delete the device log recording it started.
     */
    fun runOnClose(key: String, command: String) = deviceOps.runOnClose(key, command)

    // ── Not applicable on TV ──
    override fun clearAppState(appId: String) = naOps.clearAppState(appId)
    override fun clearKeychain() = naOps.clearKeychain()
    override fun setPermissions(appId: String, permissions: Map<String, String>) = naOps.setPermissions(appId, permissions)
    override fun isAirplaneModeEnabled() = naOps.isAirplaneModeEnabled()
    override fun setAirplaneMode(enabled: Boolean) = naOps.setAirplaneMode(enabled)
    override fun setLocation(latitude: Double, longitude: Double) = naOps.setLocation(latitude, longitude)
    override fun setProxy(host: String, port: Int) = naOps.setProxy(host, port)
    override fun resetProxy() = naOps.resetProxy()
    override fun addMedia(mediaFiles: List<File>) = naOps.addMedia(mediaFiles)
    override fun swipe(start: Point, end: Point, durationMs: Long) =
        if (deviceOps.isTouchscreen()) inputOps.swipe(start, end, durationMs) else naOps.swipe(start, end, durationMs)
    override fun swipe(swipeDirection: SwipeDirection, durationMs: Long) =
        if (deviceOps.isTouchscreen()) inputOps.swipe(swipeDirection, durationMs) else naOps.swipe(swipeDirection, durationMs)
    override fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long) =
        if (deviceOps.isTouchscreen()) inputOps.swipe(elementPoint, direction, durationMs) else naOps.swipe(elementPoint, direction, durationMs)
    override fun scrollVertical() =
        if (deviceOps.isTouchscreen()) inputOps.scrollVertical() else naOps.scrollVertical()
    override fun startScreenRecording(out: Sink) = naOps.startScreenRecording(out)

    // ── Orientation (no-op on TV) ──
    override fun setOrientation(orientation: DeviceOrientation) {
        LOGGER.debug("setOrientation called - no-op on Vega TV")
    }

    // ── Detection ──
    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaDriver::class.java)

        /**
         * A Driver wait budget in milliseconds as the whole seconds a VDA wait command takes: rounded up, so the
         * budget is never cut short, and at least one second, since a zero-second wait would time out at once.
         */
        internal fun vdaWaitSeconds(timeoutMs: Long): Long = if (timeoutMs <= 0) 1 else (timeoutMs - 1) / 1000 + 1

        /**
         * Detect if the device is a Vega device by checking /etc/os-release via VDA.
         * Returns Vega version string if detected, null otherwise.
         * Uses short timeout (3s) since this is called during device enumeration.
         *
         * @param vdaClient VDAClient connected to the device to probe
         */
        fun detectVegaVersionOrNull(vdaClient: VDAClient): String? {
            return runCatching {
                val osRelease = vdaClient.shell(VegaConstants.OS_RELEASE_CMD, timeout = 3L)

                if (osRelease.contains("NAME=\"OS\"") || osRelease.contains("BRANCH_CODE=\"TV Mainline\"")) {
                    osRelease.lines()
                        .find { it.startsWith("OS_VERSION=") }
                        ?.substringAfter("OS_VERSION=")
                        ?.trim('"')
                } else {
                    LOGGER.debug("Device does not appear to be Vega (missing Vega OS markers)")
                    null
                }
            }.getOrNull()
        }
    }
}
