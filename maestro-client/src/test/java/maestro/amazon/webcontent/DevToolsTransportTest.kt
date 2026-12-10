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

import com.google.common.truth.Truth.assertThat
import dadb.AdbShellResponse
import dadb.Dadb
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

class DevToolsTransportTest {

    private fun transport(wmSize: String = "Physical size: 1920x1080", unixSockets: String = ""): DevToolsTransport {
        val dadb = mockk<Dadb>(relaxed = true)
        every { dadb.shell("wm size") } returns AdbShellResponse(wmSize, "", 0)
        every { dadb.shell("cat /proc/net/unix") } returns AdbShellResponse(unixSockets, "", 0)
        return DevToolsTransport(dadb)
    }

    private fun listing(name: String) =
        javaClass.getResourceAsStream("/webcontent/$name")!!.bufferedReader().use { it.readText() }

    @Test
    fun listSockets_keepsTheWebViewSockets_andOnlyTheExtraNamesTheProfileAdds() {
        // the shape of /proc/net/unix: a header, unnamed sockets, and abstract names (a leading @) in the last column
        val unix = """
            Num       RefCount Protocol Flags    Type St Inode Path
            0000000000000000: 00000002 00000000 00010000 0001 01 12345
            0000000000000000: 00000002 00000000 00010000 0001 01 12346 @webview_devtools_remote_1234
            0000000000000000: 00000002 00000000 00010000 0001 01 12347 @content_shell_devtools_remote
            0000000000000000: 00000002 00000000 00010000 0001 01 12348 @vendor-devtools-socket
        """.trimIndent()

        assertThat(transport(unixSockets = unix).listSockets(emptySet())).containsExactly("webview_devtools_remote_1234")
        assertThat(transport(unixSockets = unix).listSockets(setOf("content_shell_devtools_remote")))
            .containsExactly("webview_devtools_remote_1234", "content_shell_devtools_remote")
    }

    @Test
    fun describedPages_areKeptWhenAttachedVisibleAndNotEmpty() {
        // device A's listing: four pages, all described; the fourth was never attached and carries no width or height
        val pages = transport().pagesFrom(SOCKET, listing("listing_a.json"), acceptBlank = false)

        assertThat(pages.map { it.title }).containsExactly("Sample Application - interactive", "interactive video window").inOrder()
        assertThat(pages.first().description).isEqualTo(PageDescription(visible = true, attached = true, empty = false, screenX = 0, screenY = 0, width = 1920, height = 1080))
        assertThat(pages.first().webSocketDebuggerUrl).isEqualTo("ws://localhost:19501/devtools/page/CF3CB6C9184671B3716ED779B576C4EF")
    }

    @Test
    fun blankDescriptions_areKeptOnlyWhenAccepted_withTheScreenAsTheirRectangle() {
        // device B's listing: two pages, both with an empty description
        val body = listing("listing_b.json")

        assertThat(transport().pagesFrom(SOCKET, body, acceptBlank = false)).isEmpty()

        val accepted = transport("Override size: 1280x720").pagesFrom(SOCKET, body, acceptBlank = true)
        assertThat(accepted.map { it.title }).containsExactly("interactive video window", "Sample Application - interactive").inOrder()
        assertThat(accepted.first().description).isEqualTo(PageDescription(visible = true, attached = true, empty = false, screenX = 0, screenY = 0, width = 1280, height = 720))

        // a blank page needs a websocket URL and the type `page`, and is dropped when the screen size cannot be read
        val edited = body.replace("\"type\": \"page\"", "\"type\": \"service_worker\"")
        assertThat(transport().pagesFrom(SOCKET, edited, acceptBlank = true)).isEmpty()
        assertThat(transport(wmSize = "").pagesFrom(SOCKET, body, acceptBlank = true)).isEmpty()
    }

    private companion object {
        const val SOCKET = "webview_devtools_remote_1234"
    }

    private fun target(webSocketDebuggerUrl: String) = PageTarget(
        socket = "webview_devtools_remote_1234",
        title = "Sample Application",
        url = "http://host/index.html",
        webSocketDebuggerUrl = webSocketDebuggerUrl,
        description = PageDescription(visible = true, attached = true, empty = false, screenX = 0, screenY = 0, width = 1920, height = 1080),
    )

    @Test
    fun pageUrl_routesTheDebuggerUrlToTheAbstractSocket_keepingItsPath() {
        val url = transport().pageUrl(target("ws://localhost:9222/devtools/browser/ABC"))

        assertThat(url.scheme).isEqualTo("http")
        assertThat(url.host).isEqualTo("localabstract.webview_devtools_remote_1234.adb")
        assertThat(url.encodedPath).isEqualTo("/devtools/browser/ABC")
    }

    @Test
    fun pageUrl_blankOrMalformedDebuggerUrl_isAnIOException_soOnlyThatPageIsSkipped() {
        for (bad in listOf("", "ws://", "ws://:9222/devtools/page/1")) {
            val error = assertThrows<IOException>("'$bad'") { transport().pageUrl(target(bad)) }
            assertThat(error.message).contains("Sample Application")
        }
    }

    @Test
    fun evaluateTree_blankDebuggerUrl_throwsIOExceptionBeforeAnyConnection() {
        assertThrows<IOException> { transport().evaluateTree(target(""), "1") }
    }

    @Test
    fun pagesFrom_descriptionWithMissingKeys_parsesWithFalseAndZero_andOnlyThatPageIsFilteredOut() {
        val body = """
            [
              {"description": "{}", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/1", "title": "undescribed"},
              {"description": "{\"attached\":true,\"visible\":true}", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/2", "title": "no geometry"},
              {"description": "{\"attached\":true,\"empty\":false,\"height\":720,\"screenX\":0,\"screenY\":0,\"visible\":true,\"width\":1280}", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/3", "title": "complete"}
            ]
        """.trimIndent()

        val pages = transport().pagesFrom("webview_devtools_remote_1234", body, acceptBlank = false)

        assertThat(pages.map { it.title }).containsExactly("no geometry", "complete").inOrder()
        assertThat(pages.first().description).isEqualTo(PageDescription(visible = true, attached = true))
    }

    @Test
    fun pagesFrom_aDescriptionThatIsNotJson_skipsThatPageOnly() {
        val body = """
            [
              {"description": "{not json", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/1", "title": "broken"},
              {"description": "{\"attached\":true,\"empty\":false,\"height\":720,\"screenX\":0,\"screenY\":0,\"visible\":true,\"width\":1280}", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/2", "title": "complete"}
            ]
        """.trimIndent()

        val pages = transport().pagesFrom("webview_devtools_remote_1234", body, acceptBlank = false)

        assertThat(pages.map { it.title }).containsExactly("complete")
    }

    @Test
    fun asIOException_keepsAnIOException_andWrapsAnyOtherFailure() {
        val transport = transport()
        val io = java.net.SocketTimeoutException("slow")
        assertThat(transport.asIOException(io)).isSameInstanceAs(io)

        val other = IllegalStateException("closed")
        val wrapped = transport.asIOException(other)
        assertThat(wrapped).isInstanceOf(IOException::class.java)
        assertThat(wrapped.cause).isSameInstanceAs(other)
        assertThat(wrapped.message).contains("closed")
    }

    @Test
    fun pagesFrom_entriesWithoutDescriptionOrWebsocketUrl_areSkippedOnTheirOwn() {
        // JSON-escaped, as the description sits inside a JSON string of the listing
        val described = """{\"attached\":true,\"empty\":false,\"height\":720,\"screenX\":0,\"screenY\":0,\"visible\":true,\"width\":1280}"""
        val body = """
            [
              {"title": "service worker", "type": "service_worker"},
              {"description": "$described", "title": "debugger attached"},
              {"webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/3", "title": "undescribed", "type": "page"},
              {"description": "$described", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/4", "title": "complete"}
            ]
        """.trimIndent()

        assertThat(transport().pagesFrom("webview_devtools_remote_1234", body, acceptBlank = false).map { it.title })
            .containsExactly("complete")
        assertThat(transport().pagesFrom("webview_devtools_remote_1234", body, acceptBlank = true).map { it.title })
            .containsExactly("undescribed", "complete").inOrder()
    }

    @Test
    fun pagesFrom_entryWithExplicitNulls_isSkippedOnItsOwn() {
        val described = """{\"attached\":true,\"empty\":false,\"height\":720,\"screenX\":0,\"screenY\":0,\"visible\":true,\"width\":1280}"""
        val body = """
            [
              {"description": null, "webSocketDebuggerUrl": null, "title": null, "url": null, "type": null},
              {"description": "$described", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/2", "title": null, "url": null},
              {"description": "$described", "webSocketDebuggerUrl": "ws://localhost:9222/devtools/page/3", "title": "complete"}
            ]
        """.trimIndent()

        val pages = transport().pagesFrom("webview_devtools_remote_1234", body, acceptBlank = true)

        assertThat(pages.map { it.title }).containsExactly("", "complete").inOrder()
        assertThat(pages.first().url).isEmpty()
    }
}
