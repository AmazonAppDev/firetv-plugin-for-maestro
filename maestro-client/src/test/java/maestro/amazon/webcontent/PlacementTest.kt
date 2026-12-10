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
import maestro.TreeNode
import maestro.UiElement.Companion.toUiElementOrNull
import maestro.android.chromedevtools.AndroidWebViewHierarchyClient
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class PlacementTest {

    /** Nine of upstream's own merge cases and one with state attributes: with no rule set, mergeByBounds must produce what upstream produces. */
    @ParameterizedTest(name = "merge case {index}: base={0} web={1}")
    @CsvSource(
        delimiter = ';',
        value = [
            "[1-2,text=foo];",
            "[1-2,text=foo];[1-2,text=bar]",
            "[1-3,text=foo];[2-4,text=foo]",
            "[1-2,text=foobar];[1-2,text=foo]",
            "[1-2,text=foobar];[2-4,text=foo]",
            "[1-2,text=foo];[1-2,id=foo]",
            "[1-2,text=foo,id=bar];[1-2,text=foo]",
            "[1-2,text=foo][2-3,text=bar];[1-2,id=foo][2-3,id=bar]",
            "[1-2,text=foo];[2-3,text=]",
            "[1-2,text=foo,focused=true];[1-2,text=foo,focused=false,id=bar]",
        ]
    )
    fun mergeByBounds_defaultRules_matchesUpstream(base: String, web: String?) {
        // each side gets its own trees: both merges edit the page nodes in place
        val ours = Placement.mergeByBounds(stringToHierarchy(base), stringToHierarchy(web ?: "").children, WebContentConfig())
        val upstream = AndroidWebViewHierarchyClient.mergeHierarchies(stringToHierarchy(base), stringToHierarchy(web ?: "").children)
        assertThat(hierarchyToString(ours)).isEqualTo(hierarchyToString(upstream))
    }

    @Test
    fun mergeByBounds_nestedPage_foldsAsUpstream_andKeepsEveryElementOnce() {
        // an embedded page over a native list: a native list with a tile and its label; the page has a wrapper around the list's
        // scroll container, the tile (folds onto the native tile), its label (folds) and a progress bar (unmerged)
        fun native() = root(
            TreeNode(mutableMapOf("text" to "Guide Carousel", "bounds" to "[0,600][1920,800]"), listOf(
                TreeNode(mutableMapOf("text" to "tile_0", "bounds" to "[96,614][417,794]"), listOf(
                    TreeNode(mutableMapOf("text" to "LIVE", "bounds" to "[126,629][166,660]")),
                )),
            )),
        )
        fun page() = TreeNode(mutableMapOf("bounds" to "[0,0][1920,1080]"), listOf(
            TreeNode(mutableMapOf("resource-id" to "scroll-container", "bounds" to "[0,603][1920,876]"), listOf(
                TreeNode(mutableMapOf("resource-id" to "tile_0", "text" to "tile_0", "bounds" to "[96,614][417,794]", "clickable" to "true"), listOf(
                    TreeNode(mutableMapOf("text" to "LIVE", "bounds" to "[126,629][166,660]")),
                    TreeNode(mutableMapOf("resource-id" to "Progress", "bounds" to "[114,774][399,778]")),
                )),
            )),
        ))

        val ours = Placement.mergeByBounds(native(), listOf(page()), WebContentConfig())
        val upstream = AndroidWebViewHierarchyClient.mergeHierarchies(native(), listOf(page()))

        // the folds are upstream's: the native tile took the page tile's id and clickable state
        assertThat(hierarchyToString(ours.children[0])).isEqualTo(hierarchyToString(upstream.children[0]))
        assertThat(ours.children[0].aggregate().single { it.attributes["resource-id"] == "tile_0" }.attributes["clickable"]).isEqualTo("true")

        // the appended part is the page's remainder: the unmerged container holding the unmerged bar, the folded tile gone
        val appended = ours.children.drop(1)
        assertThat(appended.map { it.attributes["resource-id"] }).containsExactly("scroll-container")
        assertThat(appended.single().children.map { it.attributes["resource-id"] }).containsExactly("Progress")
        assertThat(ours.aggregate().mapNotNull { it.attributes["resource-id"] }).containsExactly("root", "tile_0", "scroll-container", "Progress")
    }

    @Test
    fun foldOffScreenById_foldsAnElementIntoTheZeroSizeNativeNodeWithItsId() {
        // an embedded browser that reports the off-screen row and its tile at [0,0][0,0] with their ids and
        // texts; the page reports them with their real, off-screen bounds
        fun native() = root(
            TreeNode(mutableMapOf("resource-id" to "watching_container", "text" to "Continue watching...", "bounds" to "[0,0][0,0]"), listOf(
                TreeNode(mutableMapOf("resource-id" to "watching:item0001:3:2", "bounds" to "[0,0][0,0]"), listOf(
                    TreeNode(mutableMapOf("text" to "Sample Programme", "bounds" to "[0,0][0,0]")),
                )),
            )),
        )
        fun page() = TreeNode(mutableMapOf("bounds" to "[0,0][1920,1080]"), listOf(
            TreeNode(mutableMapOf("resource-id" to "watching_container", "bounds" to "[-837,2267][777,2723]"), listOf(
                TreeNode(mutableMapOf("resource-id" to "watching:item0001:3:2", "bounds" to "[237,2267][774,2723]", "clickable" to "true"), listOf(
                    TreeNode(mutableMapOf("text" to "Sample Programme", "bounds" to "[249,2580][762,2616]")),
                )),
            )),
        ))

        // without the rule the row and the tile are present twice: the native copies and the appended page copy
        val without = Placement.mergeByBounds(native(), listOf(page()), WebContentConfig())
        assertThat(without.aggregate().count { it.attributes["resource-id"] == "watching_container" }).isEqualTo(2)
        assertThat(without.aggregate().count { it.attributes["resource-id"] == "watching:item0001:3:2" }).isEqualTo(2)

        // with it both fold into the native copies, which keep their bounds and take the page's attributes; the title,
        // which has no id, stays appended
        val with = Placement.mergeByBounds(native(), listOf(page()), WebContentConfig(foldOffScreenById = true))
        val tiles = with.aggregate().filter { it.attributes["resource-id"] == "watching:item0001:3:2" }
        assertThat(with.aggregate().count { it.attributes["resource-id"] == "watching_container" }).isEqualTo(1)
        assertThat(tiles.single().attributes["bounds"]).isEqualTo("[0,0][0,0]")
        assertThat(tiles.single().attributes["clickable"]).isEqualTo("true")
        assertThat(with.children.drop(1).map { it.attributes["text"] }).containsExactly("Sample Programme")

        // a zero-size native node with another id, or a native node with the id and an area, is not folded into
        val otherId = Placement.mergeByBounds(root(TreeNode(mutableMapOf("resource-id" to "editorial_container", "bounds" to "[0,0][0,0]"))), listOf(page()), WebContentConfig(foldOffScreenById = true))
        assertThat(otherId.aggregate().single { it.attributes["resource-id"] == "watching_container" }.attributes["bounds"]).isEqualTo("[-837,2267][777,2723]")
        val onScreen = Placement.mergeByBounds(root(TreeNode(mutableMapOf("resource-id" to "watching_container", "bounds" to "[0,100][1920,500]"))), listOf(page()), WebContentConfig(foldOffScreenById = true))
        assertThat(onScreen.aggregate().count { it.attributes["resource-id"] == "watching_container" }).isEqualTo(2)
    }

    @Test
    fun nativeStateWins_dropsTheExtractedStateAttributes() {
        val merged = Placement.mergeByBounds(
            stringToHierarchy("[1-2,text=foo,selected=false]"),
            stringToHierarchy("[1-2,text=foo,selected=true,enabled=true,clickable=true,checked=false,focused=true,id=bar]").children,
            WebContentConfig(nativeStateWins = true),
        )
        assertThat(hierarchyToString(merged)).isEqualTo("[1-2,text=foo,selected=false,id=bar]")
    }

    @Test
    fun syncTypedState_copiesAttributesIntoTypedFields_withoutOverwritingANativeTrue() {
        val fromFalse = Placement.mergeByBounds(
            TreeNode(children = listOf(stateNode(attributes = false, typed = false))),
            listOf(stateNode(attributes = true, typed = false)),
            WebContentConfig(syncTypedState = true),
        ).children.single()
        assertThat(fromFalse.typedState()).isEqualTo(List(5) { true })

        // clickable and enabled take the extracted false; selected, focused and checked keep the native true
        val fromTrue = Placement.mergeByBounds(
            TreeNode(children = listOf(stateNode(attributes = true, typed = true))),
            listOf(stateNode(attributes = false, typed = false)),
            WebContentConfig(syncTypedState = true),
        ).children.single()
        assertThat(fromTrue.typedState()).isEqualTo(listOf(false, false, true, true, true))
    }

    @Test
    fun webViewFocus_page_clearsFocusedWebViews_onlyWhenAPageElementIsFocused() {
        val focusedPage = page(item("Item", focused = true))
        val result = Placement.mergeByBounds(root(webView()), listOf(focusedPage), WebContentConfig(webViewFocus = WebViewFocus.PAGE))
        val host = result.aggregate().single { it.attributes["class"] == "android.webkit.WebView" }
        assertThat(host.attributes["focused"]).isEqualTo("false")
        assertThat(host.focused).isFalse()
        assertThat(result.aggregate().filter { it.attributes["focused"] == "true" }.map { it.attributes["text"] })
            .containsExactly("Item")

        // only document.body focused: the WebView keeps its focus
        val rootOnly = Placement.mergeByBounds(root(webView()), listOf(page(item("x", focused = false))), WebContentConfig(webViewFocus = WebViewFocus.PAGE))
        assertThat(rootOnly.aggregate().single { it.attributes["class"] == "android.webkit.WebView" }.attributes["focused"]).isEqualTo("true")

        // the default leaves the WebView alone
        val native = Placement.mergeByBounds(root(webView()), listOf(page(item("x", focused = true))), WebContentConfig())
        assertThat(native.aggregate().single { it.attributes["class"] == "android.webkit.WebView" }.attributes["focused"]).isEqualTo("true")
    }

    @Test
    fun inject_appendsPagesUnderTheContainer_marksItVisible_andSharesTheRest() {
        val id = "com.amazon.tv.livetv:id/interactive_app_view"
        val sibling = leaf("sibling")
        val existing = leaf("existing")
        val base = root(sibling, TreeNode(attributes = mutableMapOf("resource-id" to id), children = listOf(existing)))

        val result = Placement.inject(base, listOf(leaf("Page")), id)

        val container = result.children[1]
        assertThat(container.children.map { it.attributes["text"] }).containsExactly("existing", "Page").inOrder()
        assertThat(container.attributes["visible"]).isEqualTo("true")
        assertThat(container.attributes["enabled"]).isEqualTo("true")
        assertThat(result.children[0]).isSameInstanceAs(sibling)
    }

    private fun stateNode(attributes: Boolean, typed: Boolean): TreeNode {
        val map = mutableMapOf("text" to "foo", "bounds" to "[1,0][2,100]")
        listOf("clickable", "enabled", "focused", "checked", "selected").forEach { map[it] = attributes.toString() }
        return TreeNode(map, clickable = typed, enabled = typed, focused = typed, checked = typed, selected = typed)
    }

    private fun TreeNode.typedState() = listOf(clickable, enabled, focused, checked, selected)

    private fun root(vararg children: TreeNode) = TreeNode(attributes = mutableMapOf("resource-id" to "root"), children = children.toList())

    private fun leaf(text: String) = TreeNode(attributes = mutableMapOf("text" to text))

    // a focused full-screen native WebView node
    private fun webView() = TreeNode(
        attributes = mutableMapOf("class" to "android.webkit.WebView", "text" to "portal", "bounds" to "[0,0][1920,1080]", "focused" to "true"),
        focused = true,
    )

    // a page as the Fire TV extractors report it: document.body as the root, focused when nothing in the page has focus
    private fun page(vararg children: TreeNode) = TreeNode(
        attributes = mutableMapOf("text" to "", "bounds" to "[0,0][1920,1080]", "focused" to "true"),
        children = children.toList(),
        focused = true,
    )

    private fun item(text: String, focused: Boolean) = TreeNode(
        attributes = mutableMapOf("text" to text, "bounds" to "[1,1][2,2]", "focused" to focused.toString()),
        focused = focused,
    )

    private fun hierarchyToString(hierarchy: TreeNode): String =
        hierarchy.aggregate().mapNotNull { it.toUiElementOrNull() }.joinToString("") {
            val range = "${it.bounds.x}-${it.bounds.x + it.bounds.width}"
            val attributes = it.treeNode.attributes.filterKeys { k -> k != "bounds" }
                .map { (key, value) -> "${if (key == "resource-id") "id" else key}=$value" }
            "[${(listOf(range) + attributes).joinToString(",")}]"
        }

    private fun stringToHierarchy(hierarchy: String): TreeNode {
        val nodes = hierarchy.split("]").map { it.trim('[', ']') }.filter { it.isNotEmpty() }.map {
            val parts = it.split(',')
            val (start, end) = parts.first().split('-').map(String::toInt)
            val attributes = parts.drop(1).associate { part ->
                val (key, value) = part.split("=")
                (if (key == "id") "resource-id" else key) to value
            } + mapOf("bounds" to "[$start,0][$end,100]")
            TreeNode(attributes.toMutableMap())
        }
        return TreeNode(children = nodes)
    }
}
