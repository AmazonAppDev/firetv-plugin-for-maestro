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

package maestro.amazon.vega.methods

import maestro.KeyCode
import maestro.MaestroException
import maestro.Point
import maestro.SwipeDirection
import maestro.amazon.AmazonKeyCode
import maestro.amazon.vega.JsonRPCClient
import maestro.amazon.vega.JsonRPCException
import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VegaConstants
import maestro.amazon.vega.VegaDisplayUtils
import maestro.amazon.vega.VegaShellUtils
import maestro.amazon.vega.sleepInterruptibly
import org.slf4j.LoggerFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Input operations: tap, longPress, pressKey, pressKey(longPress), inputText, eraseText, backPress.
 */
class VegaInputOperations(
    private val vdaClient: VDAClient,
    private val jsonRpc: JsonRPCClient,
    private val isTouchscreen: () -> Boolean,
    private val ensureOpen: () -> Unit
) {

    // Cached landscape display size (width, height) for the rotation transform; read once on first use.
    private var displaySizeCache: Pair<Int, Int>? = null

    fun tap(point: Point) {
        ensureOpen()
        LOGGER.info("Tapping at (${point.x}, ${point.y})")
        if (isTouchscreen()) {
            val (rx, ry) = rotate(point)
            jsonRpc.call(
                VegaConstants.CLICK_COORDINATE_METHOD,
                mapOf("x" to rx, "y" to ry)
            )
            return
        }
        val focusableId = focusElementAt(point)
        jsonRpc.call("setFocus", mapOf("id" to focusableId))
        vdaClient.shell("${VegaConstants.BUTTON_PRESS_CMD} ${VegaConstants.KeyCodes.DPAD_CENTER}")
    }

    fun longPress(point: Point) {
        ensureOpen()
        LOGGER.info("Long pressing at (${point.x}, ${point.y})")
        if (isTouchscreen()) {
            val (rx, ry) = rotate(point)
            // A zero-length swipe holds for exactly `interval` microseconds = a coordinate long-press.
            jsonRpc.call(
                VegaConstants.SWIPE_COORDINATE_METHOD,
                mapOf(
                    "x1" to rx, "y1" to ry, "x2" to rx, "y2" to ry,
                    "interval" to VegaConstants.Input.LONG_PRESS_DURATION_MS * 1000,
                    "version" to VegaConstants.COORDINATE_TOUCH_VERSION,
                )
            )
            return
        }
        val focusableId = focusElementAt(point)
        jsonRpc.call("setFocus", mapOf("id" to focusableId))
        vdaClient.shell(
            "${VegaConstants.BUTTON_PRESS_CMD} ${VegaConstants.KeyCodes.DPAD_CENTER} --holdDuration ${VegaConstants.Input.LONG_PRESS_DURATION_MS}"
        )
    }

    /**
     * Coordinate swipe via the Automation Toolkit. Touchscreen devices only — the driver routes
     * D-pad TVs to the not-applicable path. Both endpoints are rotated into the panel's raw coordinate
     * space before injection.
     */
    fun swipe(start: Point, end: Point, durationMs: Long) {
        ensureOpen()
        LOGGER.info("Swiping (${start.x},${start.y}) -> (${end.x},${end.y}) over ${durationMs}ms")
        val (rx1, ry1) = rotate(start)
        val (rx2, ry2) = rotate(end)
        // AT sleeps `interval` µs after every interpolated point, so spread the duration across them.
        val points = ceil(hypot((rx2 - rx1).toDouble(), (ry2 - ry1).toDouble()) / VegaConstants.SWIPE_STEP_PX).toLong() + 1
        jsonRpc.call(
            VegaConstants.SWIPE_COORDINATE_METHOD,
            mapOf(
                "x1" to rx1, "y1" to ry1, "x2" to rx2, "y2" to ry2,
                "interval" to durationMs * 1000 / points,
                "version" to VegaConstants.COORDINATE_TOUCH_VERSION,
            )
        )
    }

    /**
     * Directional swipe. Mirrors AndroidDriver's fractional conventions so relative gestures behave the
     * same across platforms: UP 0.5,0.5->0.5,0.1; DOWN 0.5,0.2->0.5,0.9; RIGHT 0.1,0.5->0.9,0.5;
     * LEFT 0.9,0.5->0.1,0.5 (deliberately asymmetric vertically).
     */
    fun swipe(swipeDirection: SwipeDirection, durationMs: Long) {
        ensureOpen()
        val (w, h) = displaySize()
        val (start, end) = when (swipeDirection) {
            SwipeDirection.UP -> Point((w * 0.5f).toInt(), (h * 0.5f).toInt()) to Point((w * 0.5f).toInt(), (h * 0.1f).toInt())
            SwipeDirection.DOWN -> Point((w * 0.5f).toInt(), (h * 0.2f).toInt()) to Point((w * 0.5f).toInt(), (h * 0.9f).toInt())
            SwipeDirection.RIGHT -> Point((w * 0.1f).toInt(), (h * 0.5f).toInt()) to Point((w * 0.9f).toInt(), (h * 0.5f).toInt())
            SwipeDirection.LEFT -> Point((w * 0.9f).toInt(), (h * 0.5f).toInt()) to Point((w * 0.1f).toInt(), (h * 0.5f).toInt())
        }
        swipe(start, end, durationMs)
    }

    /** Directional swipe anchored at an element point; pins one axis to the 0.1/0.9 inset like AndroidDriver. */
    fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long) {
        ensureOpen()
        val (w, h) = displaySize()
        val end = when (direction) {
            SwipeDirection.UP -> Point(elementPoint.x, (h * 0.1f).toInt())
            SwipeDirection.DOWN -> Point(elementPoint.x, (h * 0.9f).toInt())
            SwipeDirection.RIGHT -> Point((w * 0.9f).toInt(), elementPoint.y)
            SwipeDirection.LEFT -> Point((w * 0.1f).toInt(), elementPoint.y)
        }
        swipe(elementPoint, end, durationMs)
    }

    /** Vertical scroll = a swipe UP, matching AndroidDriver.scrollVertical(). */
    fun scrollVertical() {
        swipe(SwipeDirection.UP, VegaConstants.DEFAULT_SWIPE_DURATION_MS)
    }

    /**
     * Rotates a landscape hierarchy point into the panel's raw portrait coordinate space that the AT
     * coordinate injectors consume: to land on landscape (X, Y) send (H - Y, X), where H is the
     * landscape height. Verified on touchscreen Vega devices.
     */
    private fun rotate(point: Point): Pair<Int, Int> {
        val (_, h) = displaySize()
        return (h - point.y) to point.x
    }

    private fun displaySize(): Pair<Int, Int> {
        displaySizeCache?.let { return it }
        val size = VegaDisplayUtils.tryGetDisplaySize(jsonRpc)
        if (size != null) {
            displaySizeCache = size
            return size
        }
        return VegaConstants.Display.DEFAULT_WIDTH to VegaConstants.Display.DEFAULT_HEIGHT
    }

    private fun focusElementAt(point: Point): Long {
        val hierarchyDoc = fetchHierarchyDocument()
        return findSmallestFocusableAt(hierarchyDoc.documentElement, point)
            ?: throw IllegalStateException(
                "Cannot interact at (${point.x}, ${point.y}): no focusable element found."
            )
    }

    /**
     * Presses a key via inputd-cli button_press.
     * Open-source path: converts KeyCode to AmazonKeyCode and delegates.
     */
    fun pressKey(code: KeyCode) {
        val amazonKey = try {
            AmazonKeyCode.valueOf(code.name)
        } catch (e: IllegalArgumentException) {
            throw UnsupportedOperationException(
                "KeyCode $code has no AmazonKeyCode equivalent. Supported: ${KEY_CODE_MAP.keys.joinToString()}."
            )
        }
        pressKey(amazonKey, longPress = false)
    }

    /**
     * Presses a key with optional long-press support using AmazonKeyCode.
     * This is the primary key press path — called by the custom pressKey plugin.
     * Single source of truth for Vega key code mapping.
     */
    fun pressKey(key: AmazonKeyCode, longPress: Boolean) {
        ensureOpen()
        val keyCode = KEY_CODE_MAP[key]
            ?: throw UnsupportedOperationException(
                "Key ${key.name} is not mapped for Vega. Supported: ${KEY_CODE_MAP.keys.joinToString()}."
            )
        if (longPress) {
            vdaClient.shell("${VegaConstants.BUTTON_PRESS_CMD} $keyCode --holdDuration ${VegaConstants.Input.LONG_PRESS_DURATION_MS}")
        } else {
            vdaClient.shell("${VegaConstants.BUTTON_PRESS_CMD} $keyCode")
        }
        Thread.sleep(VegaConstants.Timing.BUTTON_PRESS_DELAY_MS)
    }

    fun inputText(text: String) {
        ensureOpen()
        // never log raw typed text (may be a credential); log length only.
        LOGGER.info("Inputting text (${text.length} chars)")
        waitForKeyboardReady()

        val quoted = VegaShellUtils.singleQuote(text)
        val response = vdaClient.shell("${VegaConstants.SEND_TEXT_CMD} $quoted")
        verifyInjectionAccepted(response)
    }

    /**
     * inputd-cli echoes the ack only when it accepted the injection; any other output means nothing
     * was typed. The ack echoes the typed text, so the response is never reported.
     */
    private fun verifyInjectionAccepted(response: String) {
        if (!response.contains(VegaConstants.SEND_TEXT_ACK_PREFIX)) {
            throw IllegalStateException(
                "Text injection failed: inputd-cli did not return the expected acknowledgement."
            )
        }
    }

    private fun waitForKeyboardReady() {
        val deadline = System.currentTimeMillis() + VegaConstants.Timing.KEYBOARD_READY_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val hierarchy = try {
                jsonRpc.call("getPageSource", emptyMap<String, Any>())?.toString()
            } catch (e: JsonRPCException) { return }

            if (!hierarchy.isNullOrEmpty() &&
                VegaConstants.XmlPatterns.KEYBOARD_INDICATOR_PATTERN.containsMatchIn(hierarchy)) return

            sleepInterruptibly(VegaConstants.Timing.SETTLE_POLL_INTERVAL_MS)
            if (Thread.currentThread().isInterrupted) return
        }
    }

    fun eraseText(charactersToErase: Int) {
        ensureOpen()
        repeat(charactersToErase) { index ->
            vdaClient.shell("${VegaConstants.BUTTON_PRESS_CMD} ${VegaConstants.KeyCodes.REWIND}")
            if (index < charactersToErase - 1) Thread.sleep(VegaConstants.Input.ERASE_KEY_DELAY_MS)
        }
    }

    fun backPress() = pressKey(KeyCode.BACK)

    private fun fetchHierarchyDocument(): org.w3c.dom.Document {
        val hierarchyXml = try {
            jsonRpc.call("getPageSource", emptyMap<String, Any>())?.toString()
        } catch (e: JsonRPCException) {
            throw MaestroException.DriverTimeout("getPageSource failed: ${e.message}", cause = e)
        }
        if (hierarchyXml.isNullOrEmpty()) {
            throw MaestroException.DriverTimeout("Device returned empty UI hierarchy")
        }
        return try {
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ByteArrayInputStream(hierarchyXml.toByteArray()))
        } catch (e: SAXException) {
            throw MaestroException.DriverTimeout("Failed to parse hierarchy XML: ${e.message}", cause = e)
        } catch (e: IOException) {
            throw MaestroException.DriverTimeout("Failed to read hierarchy XML: ${e.message}", cause = e)
        } catch (e: ParserConfigurationException) {
            throw MaestroException.DriverTimeout("XML parser misconfigured: ${e.message}", cause = e)
        }
    }

    private data class ElementHit(val id: Long, val area: Long)

    private fun findSmallestFocusableAt(node: Node, point: Point): Long? {
        return findSmallestFocusableHit(node, point)?.id
    }

    private fun findSmallestFocusableHit(node: Node, point: Point): ElementHit? {
        if (node !is Element) return null
        val bounds = parseBounds(node)
        val id = node.getAttribute("id").toLongOrNull()
        val isFocusable = node.getAttribute("focusable") == "true"

        val thisHit = if (bounds != null && id != null && isFocusable && bounds.contains(point))
            ElementHit(id, bounds.area()) else null

        var best: ElementHit? = thisHit
        val children = node.childNodes
        for (i in 0 until children.length) {
            val childHit = findSmallestFocusableHit(children.item(i), point) ?: continue
            if (best == null || childHit.area in 1 until best.area) best = childHit
        }
        return best
    }

    private data class Bounds(val x: Int, val y: Int, val w: Int, val h: Int) {
        fun contains(point: Point) = point.x in x until (x + w) && point.y in y until (y + h)
        fun area() = w.toLong() * h.toLong()
    }

    private fun parseBounds(element: Element): Bounds? {
        val x = element.getAttribute("x").toIntOrNull() ?: return null
        val y = element.getAttribute("y").toIntOrNull() ?: return null
        val w = element.getAttribute("width").toIntOrNull() ?: return null
        val h = element.getAttribute("height").toIntOrNull() ?: return null
        return Bounds(x, y, w, h)
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaInputOperations::class.java)

        /**
         * Single source of truth for Vega key code mapping.
         * Keyed by AmazonKeyCode. The pressKey(KeyCode) methods convert via valueOf().
         */
        internal val KEY_CODE_MAP: Map<AmazonKeyCode, Int> = mapOf(
            AmazonKeyCode.ENTER to VegaConstants.KeyCodes.ENTER,
            AmazonKeyCode.BACKSPACE to VegaConstants.KeyCodes.BACKSPACE,
            AmazonKeyCode.BACK to VegaConstants.KeyCodes.BACK,
            AmazonKeyCode.HOME to VegaConstants.KeyCodes.HOME,
            AmazonKeyCode.POWER to VegaConstants.KeyCodes.POWER,
            AmazonKeyCode.REMOTE_UP to VegaConstants.KeyCodes.DPAD_UP,
            AmazonKeyCode.REMOTE_DOWN to VegaConstants.KeyCodes.DPAD_DOWN,
            AmazonKeyCode.REMOTE_LEFT to VegaConstants.KeyCodes.DPAD_LEFT,
            AmazonKeyCode.REMOTE_RIGHT to VegaConstants.KeyCodes.DPAD_RIGHT,
            AmazonKeyCode.REMOTE_CENTER to VegaConstants.KeyCodes.DPAD_CENTER,
            AmazonKeyCode.REMOTE_PLAY_PAUSE to VegaConstants.KeyCodes.PLAY_PAUSE,
            AmazonKeyCode.REMOTE_STOP to VegaConstants.KeyCodes.STOP,
            AmazonKeyCode.REMOTE_NEXT to VegaConstants.KeyCodes.NEXT,
            AmazonKeyCode.REMOTE_PREVIOUS to VegaConstants.KeyCodes.PREVIOUS,
            AmazonKeyCode.REMOTE_REWIND to VegaConstants.KeyCodes.REWIND,
            AmazonKeyCode.REMOTE_FAST_FORWARD to VegaConstants.KeyCodes.FAST_FORWARD,
            AmazonKeyCode.REMOTE_MENU to VegaConstants.KeyCodes.MENU,
        )
    }
}
