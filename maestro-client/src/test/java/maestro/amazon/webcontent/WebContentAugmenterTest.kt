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
import io.mockk.every
import io.mockk.mockk
import java.net.SocketTimeoutException
import maestro.TreeNode
import org.junit.jupiter.api.Test

class WebContentAugmenterTest {

    /**
     * A transport mock: one socket listing [pages], each evaluation answered from [trees] by page title; a page without a
     * tree does not answer (the websocket timeout). Records what it was asked.
     */
    private class FakeTransport(pages: List<PageTarget> = emptyList(), trees: Map<String, TreeNode> = emptyMap()) {
        val socketRequests = ArrayList<Set<String>>()
        val acceptBlankRequests = ArrayList<Boolean>()
        val evaluated = ArrayList<Pair<PageTarget, String>>()
        val mock: DevToolsTransport = mockk {
            every { listSockets(capture(socketRequests)) } returns setOf(SOCKET)
            every { listPages(any(), capture(acceptBlankRequests)) } returns pages
            every { evaluateTree(any(), any()) } answers {
                val page = firstArg<PageTarget>()
                evaluated.add(page to secondArg<String>())
                trees[page.title] ?: throw SocketTimeoutException("Timed out waiting for websocket response")
            }
        }
    }

    @Test
    fun webViewNode_mergesByBounds_withTheUpstreamScript() {
        val extracted = TreeNode(mutableMapOf("text" to "Continue", "resource-id" to "cta", "bounds" to "[10,10][20,20]"))
        val source = FakeTransport(pages = listOf(page("App")), trees = mapOf("App" to extracted))
        val native = root(webView(), node("Continue", "[10,10][20,20]"))

        val result = WebContentAugmenter(source.mock).augment(native, WebContentConfig())

        assertThat(result).isSameInstanceAs(native)
        assertThat(native.children[1].attributes["resource-id"]).isEqualTo("cta")
        assertThat(source.evaluated.single().second).startsWith(WebContentAugmenter.UPSTREAM_SCRIPT)
    }

    @Test
    fun anchor_injectsUnderTheFirstListedIdPresent_withTheUpstreamScriptWhenTheProfileSetsNone() {
        val source = FakeTransport(pages = listOf(page("App")), trees = mapOf("App" to node("App", "[0,0][1920,1080]")))

        // both anchors present, the second one first in the tree: the first id of the profile's list wins
        val result = WebContentAugmenter(source.mock).augment(root(container(TV_INTERACTIVE_APP_VIEW), container(INTERACTIVE_APP_VIEW)), ANCHORED)

        assertThat(result.children[0].children).isEmpty()
        assertThat(result.children[1].children.single().attributes["text"]).isEqualTo("App")
        assertThat(source.evaluated.single().second).startsWith(WebContentAugmenter.UPSTREAM_SCRIPT)

        // the second id alone is found too
        val other = WebContentAugmenter(source.mock).augment(root(container(TV_INTERACTIVE_APP_VIEW)), ANCHORED)
        assertThat(other.children.single().children.single().attributes["text"]).isEqualTo("App")
    }

    @Test
    fun noAnchor_returnsTheNativeTree_orAttachesAtRootWhenConfigured() {
        val source = FakeTransport(pages = listOf(page("Portal")), trees = mapOf("Portal" to node("TV", "[0,0][100,100]")))
        val native = root(node("plain", "[0,0][10,10]"))

        assertThat(WebContentAugmenter(source.mock).augment(native, WebContentConfig())).isSameInstanceAs(native)
        assertThat(source.socketRequests).isEmpty()

        // a node the framework used to treat as an anchor is nothing without the profile naming it
        val formerAnchor = root(container())
        assertThat(WebContentAugmenter(source.mock).augment(formerAnchor, WebContentConfig())).isSameInstanceAs(formerAnchor)
        assertThat(source.socketRequests).isEmpty()

        val attached = WebContentAugmenter(source.mock).augment(native, WebContentConfig(fallback = NoAnchorFallback.ATTACH_AT_ROOT))
        assertThat(attached.children[0]).isSameInstanceAs(native)
        assertThat(attached.children[1].attributes["text"]).isEqualTo("TV")
    }

    @Test
    fun pageThatDoesNotAnswer_isSkipped_andTheOthersArePlaced() {
        val listed = listOf(page("Hung"), page("App"))
        val source = FakeTransport(pages = listed, trees = mapOf("App" to node("App", "[0,0][1920,1080]")))

        val result = WebContentAugmenter(source.mock).augment(root(container()), ANCHORED)
        assertThat(result.children.single().children.single().attributes["text"]).isEqualTo("App")

        val onlyHung = FakeTransport(pages = listOf(page("Hung")))
        val native = root(container())
        assertThat(WebContentAugmenter(onlyHung.mock).augment(native, ANCHORED)).isSameInstanceAs(native)
    }

    @Test
    fun profileScript_extraSockets_andAcceptBlankDescription_areApplied() {
        val script = "(function(){ /* custom */ })();"
        val source = FakeTransport(pages = listOf(page("Portal")), trees = mapOf("Portal" to node("x", "[0,0][5,5]")))
        val config = WebContentConfig(script = script, extraSockets = setOf("extra-socket"), acceptBlankDescription = true, anchors = ANCHORED.anchors)

        WebContentAugmenter(source.mock).augment(root(container()), config)

        assertThat(source.socketRequests.single()).containsExactly("extra-socket")
        assertThat(source.acceptBlankRequests.single()).isTrue()
        assertThat(source.evaluated.single().second).startsWith("$script; maestro.viewportX = 0; maestro.viewportY = 0; maestro.viewportWidth = 1920; maestro.viewportHeight = 1080;")
    }

    @Test
    fun includePatterns_filterThePagesByTitle() {
        val listed = listOf(page("App"), page("Other"))
        val all = FakeTransport(pages = listed, trees = treesFor(listed))
        WebContentAugmenter(all.mock).augment(root(container()), ANCHORED)
        assertThat(all.evaluated.map { it.first.title }).containsExactly("App", "Other").inOrder()

        val filtered = FakeTransport(pages = listed, trees = treesFor(listed))
        WebContentAugmenter(filtered.mock).augment(root(container()), WebContentConfig(includePages = listOf(Regex("^App")), anchors = ANCHORED.anchors))
        assertThat(filtered.evaluated.map { it.first.title }).containsExactly("App")
    }

    private fun root(vararg children: TreeNode) =
        TreeNode(attributes = mutableMapOf("resource-id" to "root", "bounds" to "[0,0][1920,1080]"), children = children.toList())

    private fun webView() = TreeNode(attributes = mutableMapOf("class" to "android.webkit.WebView", "bounds" to "[0,0][1920,1080]"))

    private fun container(id: String = INTERACTIVE_APP_VIEW) = TreeNode(attributes = mutableMapOf("resource-id" to id, "bounds" to "[0,0][1920,1080]"))

    private fun node(text: String, bounds: String) = TreeNode(attributes = mutableMapOf("text" to text, "bounds" to bounds))

    private fun page(title: String) = PageTarget(
        socket = SOCKET,
        title = title,
        url = "http://host/index.html",
        webSocketDebuggerUrl = "ws://localhost:19501/devtools/page/${title.hashCode()}",
        description = PageDescription(visible = true, attached = true, empty = false, screenX = 0, screenY = 0, width = 1920, height = 1080),
    )

    private fun treesFor(pages: List<PageTarget>) = pages.associate { it.title to node(it.title, "[0,0][1,1]") }

    private companion object {
        const val SOCKET = "webview_devtools_remote_1234"
        const val INTERACTIVE_APP_VIEW = "com.amazon.tv.livetv:id/interactive_app_view"
        const val TV_INTERACTIVE_APP_VIEW = "com.amazon.tv.livetv:id/tvInteractiveAppView"

        /** A profile naming the two anchors, in the order a Fire OS 14 profile lists them. */
        val ANCHORED = WebContentConfig(anchors = listOf(INTERACTIVE_APP_VIEW, TV_INTERACTIVE_APP_VIEW))
    }

    @Test
    fun socketWhosePageListDoesNotParse_isSkipped_andThePagesOfTheOtherSocketsArePlaced() {
        val good = page("App")
        val transport: DevToolsTransport = mockk {
            every { listSockets(any()) } returns linkedSetOf("broken_socket", SOCKET)
            every { listPages("broken_socket", any()) } throws IllegalStateException("Failed to parse WebView chrome dev tools response")
            every { listPages(SOCKET, any()) } returns listOf(good)
            every { evaluateTree(any(), any()) } returns node("App", "[0,0][1920,1080]")
        }

        val result = WebContentAugmenter(transport).augment(root(container()), ANCHORED)

        assertThat(result.children.single().children.single().attributes["text"]).isEqualTo("App")
    }
}
