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

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.slf4j.LoggerFactory
import java.net.ConnectException
import java.util.concurrent.TimeUnit

/**
 * JsonRPC 2.0 client for communicating with Vega Automation Toolkit service.
 *
 * @param url The automation toolkit URL (typically http://localhost:8383/jsonrpc)
 * @param onConnectionRefused Called when nothing listens on the URL's port, which happens when vda dropped its port
 *   forward (the TV's USB connection resets late in a reboot, for example); returns whether it set the forward up
 *   again, and then the call is tried once more.
 */
class JsonRPCClient(private val url: String, private val onConnectionRefused: (() -> Boolean)? = null) {

    private val logger = LoggerFactory.getLogger(JsonRPCClient::class.java)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(VegaConstants.JsonRPCTimeouts.CONNECT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(VegaConstants.JsonRPCTimeouts.READ_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(VegaConstants.JsonRPCTimeouts.WRITE_SECONDS, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    // A 4K screenshot comes back as one base64 string of up to ~44 M characters (an RGBA PNG that doesn't compress),
    // more than Jackson's default limit of 20 M.
    private val mapper = jacksonObjectMapper().apply {
        factory.setStreamReadConstraints(StreamReadConstraints.builder().maxStringLength(MAX_STRING_LENGTH).build())
    }

    /**
     * Make a JSON-RPC 2.0 call to the automation toolkit service.
     *
     * @param method The JSON-RPC method name
     * @param params Optional parameters for the method
     * @return The result from the JSON-RPC response
     * @throws JsonRPCException if the response contains an error
     */
    fun call(method: String, params: Map<String, Any>? = null): Any? {
        val request = mutableMapOf<String, Any>(
            "method" to method,
            "jsonrpc" to "2.0",
            "id" to 0
        )
        if (params != null) request["params"] = params

        val requestJson = mapper.writeValueAsString(request)
        // setText params carry raw typed text (may be a credential); redact.
        val loggedParams = if (method == "setText") "<redacted>" else params
        logger.debug("JsonRPC request: method=$method, params=$loggedParams")

        val httpRequest = Request.Builder()
            .url(url)
            .post(requestJson.toRequestBody(jsonMediaType))
            .build()

        val response = try {
            httpClient.newCall(httpRequest).execute()
        } catch (e: ConnectException) {
            if (onConnectionRefused?.invoke() != true) throw failed(method, e)
            try { httpClient.newCall(httpRequest).execute() } catch (retry: Exception) { throw failed(method, retry) }
        } catch (e: Exception) {
            throw failed(method, e)
        }

        return response.use {
            val responseBody = it.body?.string()
                ?: throw JsonRPCException(-1, "Empty response body")

            if (!it.isSuccessful) {
                throw JsonRPCException(it.code, "HTTP error: ${it.code} ${it.message}\nBody: $responseBody")
            }

            val jsonResponse: JsonNode = try {
                mapper.readTree(responseBody)
            } catch (e: Exception) {
                throw JsonRPCException(-1, "Invalid JSON response: $responseBody", e)
            }

            if (method !in listOf("getPageSource", "getScreenContext", VegaConstants.SCREENSHOT_RPC_METHOD)) {
                logger.debug("JsonRPC response for $method: $jsonResponse")
            } else {
                logger.debug("JsonRPC response for $method: ${responseBody.length} bytes")
            }

            if (jsonResponse.has("error") && !jsonResponse.get("error").isNull) {
                val error = jsonResponse.get("error")
                val code = error.get("code")?.asInt() ?: -1
                val message = error.get("message")?.asText() ?: "Unknown error"
                throw JsonRPCException(code, message)
            }

            if (jsonResponse.has("result")) {
                val result = jsonResponse.get("result")
                when {
                    result.isTextual -> result.asText()
                    result.isInt -> result.asInt()
                    result.isLong -> result.asLong()
                    result.isDouble -> result.asDouble()
                    result.isBoolean -> result.asBoolean()
                    result.isNull -> null
                    else -> result.toString()
                }
            } else null
        }
    }

    /**
     * Check if the automation toolkit service is accessible.
     */
    private fun failed(method: String, e: Exception): JsonRPCException {
        logger.warn("HTTP request failed for $method: ${e.message}")
        return JsonRPCException(-1, "HTTP request failed: ${e.message}", e)
    }

    fun isAccessible(): Boolean {
        return try {
            call("getPageSource")
            true
        } catch (e: Exception) {
            logger.error("Automation toolkit not accessible: ${e.message}")
            false
        }
    }

    private companion object {
        const val MAX_STRING_LENGTH = 100_000_000
    }
}

class JsonRPCException(
    val code: Int,
    message: String,
    cause: Throwable? = null
) : Exception("JsonRPC Error code: $code, Message: $message", cause)
