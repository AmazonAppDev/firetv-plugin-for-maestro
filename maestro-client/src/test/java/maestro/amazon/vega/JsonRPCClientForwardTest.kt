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

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket

/** A refused connection means vda dropped the port forward: the client asks to restore it and tries once more. */
class JsonRPCClientForwardTest {

    private val port = ServerSocket(0).use { it.localPort }
    private var server: HttpServer? = null

    /** Stands in for the restored forward: the toolkit answers [status] with [body] on [port]. */
    private fun serve(status: Int = 200, body: String = """{"jsonrpc":"2.0","id":0,"result":"ok"}""") {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0).apply {
            createContext("/jsonrpc") { exchange ->
                val bytes = body.toByteArray()
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
    }

    @AfterEach
    fun tearDown() {
        server?.stop(0)
    }

    private fun client(onConnectionRefused: (() -> Boolean)?) =
        JsonRPCClient("http://${InetAddress.getLoopbackAddress().hostAddress}:$port/jsonrpc", onConnectionRefused)

    @Test
    fun `a refused connection restores the forward and the call is tried once more`() {
        var restores = 0
        val client = client { restores++; serve(); true }

        assertEquals("ok", client.call("getPageSource"))
        assertEquals("ok", client.call("getPageSource"))
        assertEquals(1, restores)
    }

    @Test
    fun `when the forward can't be restored the call fails as before`() {
        var restores = 0
        val error = assertThrows<JsonRPCException> { client { restores++; false }.call("getPageSource") }

        assertEquals(-1, error.code)
        assertEquals(1, restores)
        assertThrows<JsonRPCException> { client(null).call("getPageSource") }
    }

    @Test
    fun `a 4K screenshot longer than Jackson's default 20 M characters is read`() {
        val base64 = "A".repeat(21_000_000)
        serve(body = """{"jsonrpc":"2.0","id":0,"result":"$base64"}""")

        assertEquals(base64.length, (client(null).call("takeScreenshot") as String).length)
    }

    @Test
    fun `an error from the toolkit itself doesn't touch the forward`() {
        serve(status = 500, body = "boom")
        var restores = 0

        assertThrows<JsonRPCException> { client { restores++; true }.call("getPageSource") }
        assertEquals(0, restores)
    }
}
