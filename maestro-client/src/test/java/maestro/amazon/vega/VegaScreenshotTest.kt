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

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.amazon.vega.methods.VegaUIOperations
import okio.Buffer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64

class VegaScreenshotTest {

    /** The 8-byte PNG signature followed by a few payload bytes: enough to tell bytes apart. */
    private val image = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4, 5)

    private fun operations(jsonRpc: JsonRPCClient) = VegaUIOperations(jsonRpc, ensureOpen = {}, driver = mockk(relaxed = true))

    @Test
    fun `takeScreenshot writes the image the takeScreenshot JSON-RPC method returns`() {
        val jsonRpc = mockk<JsonRPCClient>()
        every { jsonRpc.call("takeScreenshot", emptyMap()) } returns Base64.getEncoder().encodeToString(image)

        val out = Buffer()
        operations(jsonRpc).takeScreenshot(out, compressed = false)

        assertArrayEquals(image, out.readByteArray())
        verify(exactly = 1) { jsonRpc.call("takeScreenshot", emptyMap()) }
    }

    @Test
    fun `takeScreenshot accepts base64 text with line breaks`() {
        val jsonRpc = mockk<JsonRPCClient>()
        every { jsonRpc.call("takeScreenshot", any()) } returns Base64.getMimeEncoder(4, "\n".toByteArray()).encodeToString(image)

        val out = Buffer()
        operations(jsonRpc).takeScreenshot(out, compressed = true)

        assertArrayEquals(image, out.readByteArray())
    }

    @Test
    fun `takeScreenshot reports a JSON-RPC error`() {
        val jsonRpc = mockk<JsonRPCClient>()
        every { jsonRpc.call("takeScreenshot", any()) } throws JsonRPCException(-32000, "capture failed")

        val error = assertThrows<IllegalStateException> { operations(jsonRpc).takeScreenshot(Buffer(), compressed = false) }

        assertTrue(error.message!!.contains("capture failed"), error.message)
    }

    @Test
    fun `decodeScreenshot rejects a missing, non-text, empty or invalid result`() {
        assertThrows<IllegalStateException> { VegaUIOperations.decodeScreenshot(null) }
        assertThrows<IllegalStateException> { VegaUIOperations.decodeScreenshot(42) }
        assertThrows<IllegalStateException> { VegaUIOperations.decodeScreenshot("") }
        assertThrows<IllegalStateException> { VegaUIOperations.decodeScreenshot("not base64 !") }
    }

    @Test
    fun `the JSON-RPC client sends takeScreenshot with empty params and returns the base64 text`() {
        val server = MockWebServer()
        server.start()
        try {
            val encoded = Base64.getEncoder().encodeToString(image)
            server.enqueue(MockResponse().setBody("""{"jsonrpc":"2.0","id":0,"result":"$encoded"}"""))

            val result = JsonRPCClient(server.url("/").toString()).call("takeScreenshot", emptyMap())

            assertEquals(encoded, result)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("\"method\":\"takeScreenshot\""), body)
            assertTrue(body.contains("\"params\":{}"), body)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `decodeScreenshot rejects valid base64 that is not an image, and accepts a JPEG`() {
        // 16 letters: valid base64 alphabet and length, so a lenient decoder would return garbage bytes
        val error = assertThrows<IllegalStateException> { VegaUIOperations.decodeScreenshot("screenshotfailed") }
        assertTrue(error.message!!.contains("not a PNG or JPEG"), error.message)

        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        assertArrayEquals(jpeg, VegaUIOperations.decodeScreenshot(Base64.getEncoder().encodeToString(jpeg)))
    }
}
