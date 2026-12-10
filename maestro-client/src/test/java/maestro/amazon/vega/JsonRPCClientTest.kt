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

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Unit tests for JsonRPCClient.
 *
 * Uses MockWebServer to verify:
 * 1. JSON-RPC 2.0 request format is correct
 * 2. Response parsing handles all result types
 * 3. Error handling for JSON-RPC errors and HTTP errors
 * 4. isAccessible() health check behavior
 */
class JsonRPCClientTest {

    private lateinit var mockServer: MockWebServer
    private lateinit var client: JsonRPCClient

    @BeforeEach
    fun setup() {
        mockServer = MockWebServer()
        mockServer.start()
        client = JsonRPCClient(mockServer.url("/jsonrpc").toString())
    }

    @AfterEach
    fun teardown() {
        mockServer.shutdown()
    }

    // ==================== Request Construction Tests ====================

    @Test
    fun `call should construct valid JSON-RPC 2_0 request`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"ok"}"""))

        client.call("testMethod")

        val request = mockServer.takeRequest()
        val body = request.body.readUtf8()

        assertTrue(body.contains(""""method":"testMethod""""))
        assertTrue(body.contains(""""jsonrpc":"2.0""""))
        assertTrue(body.contains(""""id":0"""))
    }

    @Test
    fun `call with params should include parameters in request`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"ok"}"""))

        client.call("testMethod", mapOf("key1" to "value1", "key2" to 123))

        val request = mockServer.takeRequest()
        val body = request.body.readUtf8()

        assertTrue(body.contains(""""params""""))
        assertTrue(body.contains(""""key1":"value1""""))
        assertTrue(body.contains(""""key2":123"""))
    }

    @Test
    fun `call without params should not include params field`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"ok"}"""))

        client.call("testMethod")

        val request = mockServer.takeRequest()
        val body = request.body.readUtf8()

        assertFalse(body.contains(""""params":null"""))
    }

    @Test
    fun `call should use POST method`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"ok"}"""))

        client.call("testMethod")

        val request = mockServer.takeRequest()
        assertEquals("POST", request.method)
    }

    @Test
    fun `call should set correct content type`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"ok"}"""))

        client.call("testMethod")

        val request = mockServer.takeRequest()
        assertTrue(request.getHeader("Content-Type")?.contains("application/json") == true)
    }

    // ==================== Response Result Parsing Tests ====================

    @Test
    fun `call should parse string result`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"hello world"}"""))

        val result = client.call("testMethod")

        assertEquals("hello world", result)
    }

    @Test
    fun `call should parse integer result`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":42}"""))

        val result = client.call("testMethod")

        assertEquals(42, result)
    }

    @Test
    fun `call should parse boolean result`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":true}"""))

        val result = client.call("testMethod")

        assertEquals(true, result)
    }

    @Test
    fun `call should parse null result`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":null}"""))

        val result = client.call("testMethod")

        assertNull(result)
    }

    @Test
    fun `call should parse array result as string`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":[1920,1080]}"""))

        val result = client.call("testMethod")

        assertEquals("[1920,1080]", result)
    }

    @Test
    fun `call should parse object result as string`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":{"width":1920,"height":1080}}"""))

        val result = client.call("testMethod")

        assertEquals("""{"width":1920,"height":1080}""", result)
    }

    @Test
    fun `call should return null when no result field`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0}"""))

        val result = client.call("testMethod")

        assertNull(result)
    }

    // ==================== JSON-RPC Error Handling Tests ====================

    @Test
    fun `call should throw JsonRPCException on error response`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"error":{"code":-32601,"message":"Method not found"}}"""))

        val exception = assertThrows<JsonRPCException> {
            client.call("unknownMethod")
        }

        assertEquals(-32601, exception.code)
        assertTrue(exception.message!!.contains("Method not found"))
    }

    @Test
    fun `call should throw JsonRPCException with default code when code missing`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"error":{"message":"Some error"}}"""))

        val exception = assertThrows<JsonRPCException> {
            client.call("testMethod")
        }

        assertEquals(-1, exception.code)
    }

    @Test
    fun `call should throw JsonRPCException with default message when message missing`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"error":{"code":-1}}"""))

        val exception = assertThrows<JsonRPCException> {
            client.call("testMethod")
        }

        assertTrue(exception.message!!.contains("Unknown error"))
    }

    // ==================== HTTP Error Handling Tests ====================

    @Test
    fun `call should throw JsonRPCException on HTTP 500 error`() {
        mockServer.enqueue(MockResponse()
            .setResponseCode(500)
            .setBody("Internal Server Error"))

        val exception = assertThrows<JsonRPCException> {
            client.call("testMethod")
        }

        assertEquals(500, exception.code)
        assertTrue(exception.message!!.contains("HTTP error"))
    }

    @Test
    fun `call should throw JsonRPCException on HTTP 404 error`() {
        mockServer.enqueue(MockResponse()
            .setResponseCode(404)
            .setBody("Not Found"))

        val exception = assertThrows<JsonRPCException> {
            client.call("testMethod")
        }

        assertEquals(404, exception.code)
    }

    @Test
    fun `call should throw JsonRPCException on invalid JSON response`() {
        mockServer.enqueue(MockResponse()
            .setBody("not valid json"))

        val exception = assertThrows<JsonRPCException> {
            client.call("testMethod")
        }

        assertTrue(exception.message!!.contains("Invalid JSON response"))
    }

    // ==================== isAccessible Tests ====================

    @Test
    fun `isAccessible should return true when service responds`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"<hierarchy/>"}"""))

        val result = client.isAccessible()

        assertTrue(result)
    }

    @Test
    fun `isAccessible should return false when service returns error`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"error":{"code":-1,"message":"Not ready"}}"""))

        val result = client.isAccessible()

        assertFalse(result)
    }

    @Test
    fun `isAccessible should return false when HTTP error`() {
        mockServer.enqueue(MockResponse().setResponseCode(500))

        val result = client.isAccessible()

        assertFalse(result)
    }

    @Test
    fun `isAccessible should call getPageSource method`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"<hierarchy/>"}"""))

        client.isAccessible()

        val request = mockServer.takeRequest()
        val body = request.body.readUtf8()
        assertTrue(body.contains(""""method":"getPageSource""""))
    }

    // ==================== Vega AT Method Tests ====================

    @Test
    fun `getPageSource should return XML string`() {
        val xmlHierarchy = """<hierarchy><node description=\"Home\"/></hierarchy>"""
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":"$xmlHierarchy"}"""))

        val result = client.call("getPageSource")

        assertEquals("""<hierarchy><node description="Home"/></hierarchy>""", result)
    }

    @Test
    fun `getDisplaySize should return array string`() {
        mockServer.enqueue(MockResponse()
            .setBody("""{"jsonrpc":"2.0","id":0,"result":[1920,1080]}"""))

        val result = client.call("getDisplaySize")

        assertEquals("[1920,1080]", result)
    }
}
