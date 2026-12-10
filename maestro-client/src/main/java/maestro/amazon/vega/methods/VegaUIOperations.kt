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

import maestro.Driver
import maestro.MaestroException
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.amazon.vega.JsonRPCClient
import maestro.amazon.vega.JsonRPCException
import maestro.amazon.vega.VegaConstants
import maestro.amazon.vega.VegaXmlParser
import maestro.amazon.vega.sleepInterruptibly
import maestro.utils.ScreenshotUtils
import okio.Sink
import okio.buffer
import org.slf4j.LoggerFactory
import java.util.Base64

/**
 * UI operations: contentDescriptor, takeScreenshot, waitForAppToSettle, waitUntilScreenIsStatic.
 */
class VegaUIOperations(
    private val jsonRpc: JsonRPCClient,
    private val ensureOpen: () -> Unit,
    private val driver: Driver
) {

    fun contentDescriptor(excludeKeyboardElements: Boolean): TreeNode {
        ensureOpen()
        val xml = fetchPageSourceWithRetry()
        return VegaXmlParser.parseXmlToTreeNode(xml)
    }

    private fun fetchPageSource(): String? {
        return try {
            jsonRpc.call("getPageSource") as? String
        } catch (e: JsonRPCException) {
            LOGGER.debug("getPageSource call failed: ${e.message}")
            null
        }
    }

    private fun fetchPageSourceWithRetry(): String {
        var retries = 0
        while (true) {
            val xml = fetchPageSource()
            if (xml != null) {
                if (retries > 0) LOGGER.debug("getPageSource succeeded on retry $retries")
                return xml
            }
            retries++
            if (retries > VegaConstants.Retry.MAX_RETRIES) {
                val running = jsonRpc.isAccessible()
                throw MaestroException.DriverTimeout(
                    "Failed to get page source after ${VegaConstants.Retry.MAX_RETRIES} retries. " +
                    "Service status: ${if (running) "running" else "not running"}."
                )
            }
            LOGGER.warn("getPageSource failed, retrying ($retries/${VegaConstants.Retry.MAX_RETRIES})...")
            try { Thread.sleep(VegaConstants.Retry.RETRY_DELAY_MS) }
            catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw MaestroException.DriverTimeout("Interrupted while retrying getPageSource")
            }
        }
    }

    /**
     * Captures the screen through the Automation Toolkit: its [VegaConstants.SCREENSHOT_RPC_METHOD] JSON-RPC method
     * returns the image base64-encoded, which is decoded and written to [out] as returned (PNG). [compressed] is not
     * used: the toolkit returns one format.
     */
    fun takeScreenshot(out: Sink, compressed: Boolean) {
        ensureOpen()
        val encoded = try {
            jsonRpc.call(VegaConstants.SCREENSHOT_RPC_METHOD, emptyMap())
        } catch (e: JsonRPCException) {
            throw IllegalStateException("Screenshot capture failed: ${e.message}", e)
        }
        val image = decodeScreenshot(encoded)
        out.buffer().use { it.write(image) }
    }

    fun waitForAppToSettle(initialHierarchy: ViewHierarchy?, appId: String?, timeoutMs: Int?): ViewHierarchy? {
        ensureOpen()
        var previous = initialHierarchy ?: fetchHierarchy() ?: return null

        val pollOnce: () -> ViewHierarchy? = {
            val current = fetchHierarchy()
            if (current == null) {
                // AT unreachable — don't falsely report "settled"
                sleepInterruptibly(VegaConstants.Timing.SETTLE_POLL_INTERVAL_MS)
                null
            } else if (isSettled(previous, current)) {
                current
            } else {
                previous = current
                sleepInterruptibly(VegaConstants.Timing.SETTLE_POLL_INTERVAL_MS)
                null
            }
        }

        if (timeoutMs != null) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                pollOnce()?.let { return it }
            }
        } else {
            repeat(VegaConstants.Timing.SETTLE_MAX_POLLS) {
                pollOnce()?.let { return it }
            }
        }

        LOGGER.debug("App did not fully settle; returning last hierarchy")
        return previous
    }

    fun waitUntilScreenIsStatic(timeoutMs: Long): Boolean {
        ensureOpen()
        return ScreenshotUtils.waitUntilScreenIsStatic(timeoutMs, VegaConstants.Timing.SCREENSHOT_DIFF_THRESHOLD, driver)
    }

    private fun fetchHierarchy(): ViewHierarchy? {
        return try {
            val xml = fetchPageSource() ?: return null
            ViewHierarchy(VegaXmlParser.parseXmlToTreeNode(xml))
        } catch (e: Exception) {
            LOGGER.warn("Hierarchy fetch failure during settle polling: ${e.message}")
            null
        }
    }

    private fun isSettled(previous: ViewHierarchy, current: ViewHierarchy): Boolean {
        if (previous != current) return false
        // Navigate to first child since root is the Document-level node (always empty attributes)
        val rootElement = current.root.children.firstOrNull() ?: return true
        val loading = rootElement.attributes
            .getOrDefault("is-loading", "false")
            .toBoolean()
        return !loading
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaUIOperations::class.java)

        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())

        /**
         * Image bytes of a [VegaConstants.SCREENSHOT_RPC_METHOD] result. Whitespace and line breaks in the base64 text
         * are allowed; any other character is rejected (a lenient decoder would turn a text error into bytes), and
         * the decoded bytes must be a PNG or JPEG image.
         */
        internal fun decodeScreenshot(result: Any?): ByteArray {
            val encoded = (result as? String)?.filterNot { it.isWhitespace() }
                ?: throw IllegalStateException("Screenshot capture returned no image (result: ${result?.let { it::class.simpleName } ?: "null"})")
            val image = try {
                Base64.getDecoder().decode(encoded)
            } catch (e: IllegalArgumentException) {
                throw IllegalStateException("Screenshot capture returned text that is not a base64 image: ${encoded.take(60)}", e)
            }
            check(image.isNotEmpty()) { "Screenshot capture returned an empty image" }
            check(startsWith(image, PNG_SIGNATURE) || startsWith(image, JPEG_SIGNATURE)) {
                "Screenshot capture returned ${image.size} bytes that are not a PNG or JPEG image"
            }
            return image
        }

        private fun startsWith(bytes: ByteArray, prefix: ByteArray) =
            bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }
    }
}
