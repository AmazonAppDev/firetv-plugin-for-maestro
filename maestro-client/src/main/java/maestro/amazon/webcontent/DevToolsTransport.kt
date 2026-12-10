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

package maestro.amazon.webcontent

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import dadb.Dadb
import maestro.TreeNode
import maestro.android.chromedevtools.dadb
import maestro.utils.HttpClient
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The parsed `description` of a page in a browser's DevTools page list. Chromium-based browsers put a JSON
 * string there that says whether the page is attached to a window and visible, and where it sits on the
 * screen; the engine uses that rectangle as the viewport the extractor scales its coordinates to. For a page
 * whose description is blank the engine synthesises one covering the device screen.
 */
internal data class PageDescription(
    // A key the browser leaves out reads as false / 0 (what Jackson gave the primitives before these defaults
    // existed), so a page that never attached and carries no geometry parses and is then filtered out.
    val visible: Boolean = false,
    val attached: Boolean = false,
    val empty: Boolean = false,
    val screenX: Int = 0,
    val screenY: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
)

/**
 * A page worth reading from a browser's DevTools page list (`GET /json` over the browser's abstract socket):
 * the socket it was listed on, its title and URL, the websocket URL through which JavaScript is evaluated in
 * it, and its [description], parsed from the listing or synthesised for a page the browser left undescribed.
 */
internal data class PageTarget(
    val socket: String,
    val title: String,
    val url: String,
    val webSocketDebuggerUrl: String,
    val description: PageDescription,
)

/**
 * Talks to the browsers on a Fire TV device over adb, using the Chrome DevTools Protocol: finds their DevTools
 * sockets in `/proc/net/unix`, lists their pages over HTTP and evaluates JavaScript in a page over a websocket.
 * The wire protocol is the one of upstream's `DadbChromeDevToolsClient`. Added for Fire TV: extra socket names
 * supplied by the profile, a `Host` header on the websocket upgrade (some embedded browsers reject the upgrade without one) and
 * the device screen size as the viewport of pages that carry no description.
 */
internal class DevToolsTransport(private val dadb: Dadb) : Closeable {

    private val json = jacksonObjectMapper().configure(FAIL_ON_UNKNOWN_PROPERTIES, false)

    private val okhttp = HttpClient.build("DevToolsTransport").newBuilder()
        .dadb(dadb)
        .build()

    @Volatile private var cachedScreenSize: Pair<Int, Int>? = null

    /** The DevTools sockets of the browsers running on the device, as abstract socket names without the leading `@`. */
    fun listSockets(extraNames: Set<String>): Set<String> {
        val response = dadb.shell("cat /proc/net/unix")
        if (response.exitCode != 0) {
            throw IllegalStateException("Could not list the DevTools sockets: 'cat /proc/net/unix' failed on the device with: ${response.allOutput}")
        }
        val exactNames = extraNames.map { "@$it" }
        return response.allOutput.trim().lines().mapNotNull { line ->
            line.split(Regex("\\s+")).lastOrNull()?.takeIf { it.startsWith(CHROME_SOCKET_PREFIX) || it in exactNames }?.substring(1)
        }.toSet()
    }

    /**
     * The pages of the browser behind [socket] that are worth reading: described pages when they are attached,
     * visible and not empty (upstream's rule); pages with a blank description only when [acceptBlank] is set,
     * they are of type `page`, carry a websocket URL and the device screen size can be read, which then serves
     * as their description. Empty when the browser does not answer.
     */
    fun listPages(socket: String, acceptBlank: Boolean): List<PageTarget> {
        val url = "http://localabstract.$socket.adb/json"
        val call = okhttp.newCall(Request.Builder()
            .url(url)
            .header("Host", DEVTOOLS_HOST) // Expected by devtools server
            .build())
        val response = try {
            call.execute()
        } catch (e: IOException) {
            LOGGER.error("IOException while getting WebView info from $url. Defaulting to empty list.", e)
            return emptyList()
        }
        val body = response.use {
            if (it.code != 200) {
                LOGGER.error("Request to get WebView infos failed with code ${it.code}. Defaulting to empty list.")
                return emptyList()
            }
            it.body?.string() ?: run {
                LOGGER.error("Request to get WebView infos from $url returned no body. Defaulting to empty list.")
                return emptyList()
            }
        }
        return pagesFrom(socket, body, acceptBlank)
    }

    /** [listPages] without the HTTP call: the pages worth reading in a `/json` listing [body]. */
    internal fun pagesFrom(socket: String, body: String, acceptBlank: Boolean): List<PageTarget> {
        return try {
            json.readValue<List<RawPage>>(body).mapNotNull { parsed ->
                // Without a websocket URL a page cannot be read (a browser leaves it out, for example, while
                // another debugger is attached to the page): skip it, not the listing.
                if (parsed.debuggerUrl.isBlank()) return@mapNotNull null
                val description = if (parsed.descriptionText.isBlank()) {
                    // Some embedded browsers leave the description blank for real pages
                    if (!acceptBlank || parsed.typeName != "page") return@mapNotNull null
                    val (width, height) = screenSize() ?: return@mapNotNull null
                    PageDescription(visible = true, attached = true, empty = false, screenX = 0, screenY = 0, width = width, height = height)
                } else {
                    try {
                        json.readValue(parsed.descriptionText, PageDescription::class.java)
                    } catch (e: JsonProcessingException) {
                        // One unreadable description skips that page only, not the other pages of the socket.
                        LOGGER.warn("Skipping page \"${parsed.titleText}\" on $socket: its description is not valid JSON: ${parsed.descriptionText}", e)
                        return@mapNotNull null
                    }
                }
                PageTarget(socket, parsed.titleText, parsed.urlText, parsed.debuggerUrl, description)
            }.filter { it.description.attached && it.description.visible && !it.description.empty }
        } catch (e: JsonProcessingException) {
            throw IllegalStateException("Failed to parse WebView chrome dev tools response:\n$body", e)
        }
    }

    /**
     * Evaluates [expression] (an extractor script followed by its call) in [page] and returns the tree it produced.
     * An [IOException] means the page could not be read (including a missing or malformed websocket URL) or returned
     * no tree; a [SocketTimeoutException] means the browser did not answer within the websocket timeout.
     */
    fun evaluateTree(page: PageTarget, expression: String): TreeNode {
        val request = json.writeValueAsString(mapOf("id" to 1, "method" to "Runtime.evaluate", "params" to mapOf("expression" to expression, "returnByValue" to true)))
        val url = pageUrl(page)
        val response = sendSingleWebSocketMessage(url, request)
        return try {
            json.readValue<DevToolsResponse>(response).result.result.value
        } catch (e: JsonProcessingException) {
            throw IOException("Failed to parse DOM snapshot: $response", e)
        }
    }

    /**
     * The websocket URL of [page] routed to its abstract socket. A blank or malformed `webSocketDebuggerUrl` is an
     * [IOException], so the caller skips only this page.
     */
    internal fun pageUrl(page: PageTarget): HttpUrl {
        // Not upstream's `replace("ws", "http")`, which also rewrites a "ws" inside the path (a browser target URL contains "/browser/").
        return try {
            ("http://" + page.webSocketDebuggerUrl.substringAfter("://")).toHttpUrl().newBuilder()
                .host("localabstract.${page.socket}.adb")
                .build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Page \"${page.title}\" on ${page.socket} has no usable DevTools websocket URL: '${page.webSocketDebuggerUrl}'", e)
        }
    }

    /** The device screen size in pixels, or `null` when it cannot be read. */
    fun screenSize(): Pair<Int, Int>? =
        cachedScreenSize ?: probeScreenSize()?.also { cachedScreenSize = it }

    override fun close() {
        okhttp.dispatcher.executorService.shutdown()
        okhttp.connectionPool.evictAll()
        okhttp.cache?.close()
    }

    /** Opens a websocket to [url], sends [message] and returns the first reply; one connection per request, as upstream. */
    private fun sendSingleWebSocketMessage(url: HttpUrl, message: String): String {
        val future = CompletableFuture<String>()
        val ws = okhttp.newWebSocket(
            Request.Builder()
                .url(url)
                .header("Host", DEVTOOLS_HOST)
                .build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    future.complete(text)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    future.completeExceptionally(t)
                }
            }
        )
        ws.send(message)
        try {
            return future.get(5, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            throw SocketTimeoutException("Timed out waiting for websocket response")
        } catch (e: ExecutionException) {
            throw asIOException(e.cause ?: e)
        } finally {
            ws.close(1000, null)
        }
    }

    /**
     * The failure of a websocket request as an [IOException], the one failure a caller of [evaluateTree] handles per
     * page: the listener's failure is usually one already, but nothing guarantees it.
     */
    internal fun asIOException(cause: Throwable): IOException =
        cause as? IOException ?: IOException("DevTools websocket request failed: ${cause.message}", cause)

    /** Reads the screen size from `wm size`, preferring the override size over the physical one. */
    private fun probeScreenSize(): Pair<Int, Int>? {
        return try {
            val output = dadb.shell("wm size").allOutput
            val lines = output.trim().lines()
            val sizeLine = lines.firstOrNull { it.startsWith("Override size:") }
                ?: lines.firstOrNull { it.startsWith("Physical size:") }
            val match = sizeLine?.let { SCREEN_SIZE.find(it) }
            if (match == null) {
                LOGGER.warn("Could not parse the device screen size from: $output")
                null
            } else {
                match.groupValues[1].toInt() to match.groupValues[2].toInt()
            }
        } catch (e: Exception) {
            LOGGER.warn("Could not read the device screen size", e)
            null
        }
    }

    /**
     * One entry of the `/json` page list as the browser sends it. A key the browser leaves out or sends as `null`
     * reads as blank, so an entry without a description or a websocket URL is skipped on its own instead of failing
     * the whole listing.
     */
    private data class RawPage(
        private val description: String? = null,
        private val webSocketDebuggerUrl: String? = null,
        private val title: String? = null,
        private val url: String? = null,
        private val type: String? = null,
    ) {
        val descriptionText get() = description.orEmpty()
        val debuggerUrl get() = webSocketDebuggerUrl.orEmpty()
        val titleText get() = title.orEmpty()
        val urlText get() = url.orEmpty()
        val typeName get() = type ?: "page"
    }

    /** The `Runtime.evaluate` reply: `result.result.value` is the tree the extractor returned by value. */
    private data class DevToolsResponse(val id: Int, val result: RuntimeResponse)
    private data class RuntimeResponse(val result: RemoteObject)
    private data class RemoteObject(val type: String, val value: TreeNode)

    companion object {
        /** Every Android WebView opens a DevTools socket named after its process id. */
        private const val CHROME_SOCKET_PREFIX = "@webview_devtools_remote_"

        private const val DEVTOOLS_HOST = "localhost:9222"
        private val SCREEN_SIZE = Regex("(\\d+)x(\\d+)")

        private val LOGGER = LoggerFactory.getLogger(DevToolsTransport::class.java)
    }
}
