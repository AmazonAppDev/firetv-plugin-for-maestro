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
import io.mockk.slot
import io.mockk.verify
import maestro.amazon.vega.methods.VegaInputOperations
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for Vega text injection via `inputd-cli send_text`.
 *
 * Vega types by shelling out to the platform input injector, like Android's `input text`.
 * AT's `setText` is not used: a Vega hierarchy has no editable node for it to write to.
 */
class VegaInputTextTest {

    private fun operations(
        vdaClient: VDAClient,
        jsonRpc: JsonRPCClient
    ) = VegaInputOperations(
        vdaClient = vdaClient,
        jsonRpc = jsonRpc,
        isTouchscreen = { false },
        ensureOpen = {}
    )

    /** Hierarchy with a keyboard present, so the keyboard-ready wait returns on the first poll. */
    private fun jsonRpcShowing(text: String): JsonRPCClient {
        val jsonRpc = mockk<JsonRPCClient>()
        every { jsonRpc.call("getPageSource", any()) } returns
            """<hierarchy><node role="keyboardkey" /><node text="$text" /></hierarchy>"""
        return jsonRpc
    }

    @Test
    fun `inputText shells out to inputd-cli send_text with quoted text`() {
        val vdaClient = mockk<VDAClient>()
        val command = slot<String>()
        every { vdaClient.shell(capture(command), any()) } returns "Injecting Text: hello"

        operations(vdaClient, jsonRpcShowing("hello")).inputText("hello")

        assertEquals("inputd-cli send_text 'hello'", command.captured)
    }

    @Test
    fun `inputText never calls the setText JSON-RPC method`() {
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "Injecting Text: hello"
        val jsonRpc = jsonRpcShowing("hello")

        operations(vdaClient, jsonRpc).inputText("hello")

        verify(exactly = 0) { jsonRpc.call("setText", any()) }
        verify(exactly = 0) { jsonRpc.call("findObject", any()) }
    }

    @Test
    fun `inputText escapes embedded single quotes so the shell argument stays intact`() {
        val vdaClient = mockk<VDAClient>()
        val command = slot<String>()
        every { vdaClient.shell(capture(command), any()) } returns "Injecting Text: it's"

        operations(vdaClient, jsonRpcShowing("it's")).inputText("it's")

        // 'it'\''s' closes the quote, escapes the apostrophe, then reopens it.
        assertEquals("""inputd-cli send_text 'it'\''s'""", command.captured)
    }

    @Test
    fun `inputText sends text containing spaces as a single argument`() {
        val vdaClient = mockk<VDAClient>()
        val command = slot<String>()
        every { vdaClient.shell(capture(command), any()) } returns "Injecting Text: two words"

        operations(vdaClient, jsonRpcShowing("two words")).inputText("two words")

        assertEquals("inputd-cli send_text 'two words'", command.captured)
    }

    @Test
    fun `inputText throws when inputd-cli reports an invalid argument`() {
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "error: invalid argument"

        val error = assertThrows(IllegalStateException::class.java) {
            operations(vdaClient, jsonRpcShowing("hello")).inputText("hello")
        }
        assertTrue(error.message!!.contains("Text injection failed"))
    }

    @Test
    fun `inputText throws when inputd-cli reports a failure`() {
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "send_text failed"

        assertThrows(IllegalStateException::class.java) {
            operations(vdaClient, jsonRpcShowing("hello")).inputText("hello")
        }
    }

    @Test
    fun `inputText accepts text that itself contains a failure word`() {
        // The ack echoes the typed text back ("Injecting Text: I failed the login"), so a word like
        // "fail" in the text must not be mistaken for inputd-cli reporting a failure.
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "Injecting Text: I failed the login"

        operations(vdaClient, jsonRpcShowing("I failed the login")).inputText("I failed the login")
    }

    @Test
    fun `inputText accepts text containing the word invalid`() {
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "Injecting Text: invalid-coupon"

        operations(vdaClient, jsonRpcShowing("invalid-coupon")).inputText("invalid-coupon")
    }

    @Test
    fun `inputText throws when inputd-cli prints a usage dump instead of the ack`() {
        val vdaClient = mockk<VDAClient>()
        every { vdaClient.shell(any(), any()) } returns "Usage: inputd-cli <command>"

        assertThrows(IllegalStateException::class.java) {
            operations(vdaClient, jsonRpcShowing("hello")).inputText("hello")
        }
    }

    @Test
    fun `singleQuote wraps and escapes text for use as one shell argument`() {
        assertEquals("'hello'", VegaShellUtils.singleQuote("hello"))
        assertEquals("'two words'", VegaShellUtils.singleQuote("two words"))
        assertEquals("""'it'\''s'""", VegaShellUtils.singleQuote("it's"))
        assertEquals("""'; rm -rf /'""", VegaShellUtils.singleQuote("; rm -rf /"))
    }
}
