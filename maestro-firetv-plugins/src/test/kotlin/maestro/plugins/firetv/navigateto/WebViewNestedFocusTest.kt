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

package maestro.plugins.firetv.navigateto

import maestro.Bounds
import maestro.Filters
import maestro.KeyCode
import maestro.TreeNode
import maestro.amazon.vega.VegaXmlParser
import maestro.orchestra.ElementSelector
import maestro.plugins.firetv.shared.hasStateInParent
import maestro.plugins.sdk.ui.ElementAttribute
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A Vega WebView keeps its host element `focused="true"` while the focused DOM element sits inside
 * it. The trees are parsed by [VegaXmlParser] from XML shaped like a Callie (Vega OS 2.0) dump,
 * including the `<traits><focusable focused=".."/></traits>` marker the toolkit puts under every
 * focusable element: the parser keeps it as a boundless child node.
 */
class WebViewNestedFocusTest {

    private fun element(id: Int, x: Int, w: Int, label: String, focused: Boolean, labelText: Boolean, y: Int = 386) =
        """<child x="$x" y="$y" width="$w" height="122" id="$id" clickable="true" focusable="true" focused="$focused" role="button" description="$label">""" +
            """<traits><tappable handler="$id"/><focusable focused="$focused" setFocus="$id"/></traits>""" +
            (if (labelText) """<child x="${x + 70}" y="${y + 33}" width="${w - 140}" height="56" id="${id + 1}"><text>$label</text></child>""" else "") +
            "</child>"

    private fun screen(body: String) = VegaXmlParser.parseXmlToTreeNode(
        """<?xml version="1.0"?><root id="1"><app id="2" appName="com.example.webview">""" +
            """<window x="0" y="0" width="1920" height="1080" id="3" index="0">$body</window></app></root>""",
    )

    /** The WebView screen with DOM focus on "Button one" or on "Close" (to its right). */
    private fun webView(focusOnClose: Boolean) = screen(
        """<child x="0" y="0" width="1920" height="1080" id="10" focusable="true" focused="true" test_id="2">""" +
            """<traits><focusable focused="true" setFocus="1"/></traits><app id="20" appName="Webview">""" +
            """<child x="0" y="0" width="1920" height="1080" id="21">""" +
            element(30, 585, 376, "Button one", !focusOnClose, labelText = true) +
            element(40, 1081, 254, "Close", focusOnClose, labelText = true) +
            "</child></app></child>",
    )

    /** A native row of three tiles, the focused one at [focus]; no WebView. */
    private fun nativeRow(focus: Int) = screen(
        (0..2).joinToString("") { i -> element(50 + 10 * i, 100 + 300 * i, 250, "Tile $i", i == focus, labelText = false, y = 600) },
    )

    // The SDK's isSelected semantics: null = focused OR selected; checkChildren = node or any descendant.
    private val isHighlighted: (TreeNode, ElementAttribute?, Boolean) -> Boolean = { n, state, deep ->
        fun self(x: TreeNode) = if (state == null) {
            x.attributes["focused"] == "true" || x.attributes["selected"] == "true"
        } else {
            x.attributes[state.attribute] == "true"
        }
        if (deep) n.aggregate().any { self(it) } else self(n)
    }

    private fun bounds(n: TreeNode): Bounds? {
        val v = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""").find(n.attributes["bounds"] ?: return null)?.groupValues ?: return null
        return Bounds(v[1].toInt(), v[2].toInt(), v[3].toInt() - v[1].toInt(), v[4].toInt() - v[2].toInt())
    }

    // Same matching as on device: the deepest node whose text or accessibilityText matches.
    private val findElements: (ElementSelector, TreeNode) -> List<TreeNode> = { selector, root ->
        Filters.deepestMatchingElement(Filters.textMatches(selector.textRegex!!.toRegex()))(root.aggregate())
    }

    /** Runs navigateTo on a screen where each RIGHT press moves focus one step; returns the keys pressed. */
    private fun navigate(target: String, direction: String?, screenAt: (Int) -> TreeNode): List<KeyCode> {
        var focus = 0
        val keys = mutableListOf<KeyCode>()
        val navigator = Navigator(
            descriptor = { screenAt(focus) },
            pressKey = { key -> keys += key; if (key == KeyCode.REMOTE_RIGHT) focus++ },
            getBounds = ::bounds,
            isHighlighted = isHighlighted,
            findElements = findElements,
        )
        val selector = ElementSelector(textRegex = target)
        assertTrue(navigator.navigate(selector, NavigateToData(selector, direction = direction, maxTries = 5)))
        return keys
    }

    @Test
    fun `navigateTo presses RIGHT to reach a DOM element instead of arriving on the focused host`() {
        assertEquals(listOf(KeyCode.REMOTE_RIGHT), navigate("Close", "Remote Dpad Right") { webView(it >= 1) })
    }

    @Test
    fun `navigateTo finds the direction to a DOM element from the focused DOM element`() {
        assertEquals(listOf(KeyCode.REMOTE_RIGHT), navigate("Close", null) { webView(it >= 1) })
    }

    @Test
    fun `navigateTo arrives without a key press on the element that already has DOM focus`() {
        assertEquals(emptyList(), navigate("Button one", null) { webView(it >= 1) })
    }

    @Test
    fun `navigateTo on a native row still finds its direction past the trait markers`() {
        assertEquals(listOf(KeyCode.REMOTE_RIGHT, KeyCode.REMOTE_RIGHT), navigate("Tile 2", null) { nativeRow(minOf(it, 2)) })
    }

    /**
     * An RN screen with a native button above a WebView that is not at the screen origin, shaped like the toolkit's
     * tree: the host stays focused, the page is a Chromium sub-app inside it, and DOM bounds are relative to the host.
     * [dom] is the DOM element that has focus, or null when focus is on the native button.
     */
    private fun offsetWebView(dom: String?) = screen(
        """<child x="30" y="154" width="220" height="33" id="5" focusable="true" focused="${dom == null}" description="Alexa commands">""" +
            """<traits><focusable focused="${dom == null}"/></traits></child>""" +
            """<child x="5" y="318" width="1910" height="450" id="10" focusable="true" focused="${dom != null}" test_id="784">""" +
            """<traits><focusable focused="${dom != null}"/></traits><app id="20" appName="Webview">""" +
            """<traits><publisherRoot toolkitName="Chromium" parentElementId="10"/></traits>""" +
            """<child x="0" y="0" width="1910" height="450" id="21" description="YouTube">""" +
            element(30, 0, 117, "YouTube Home", dom == "YouTube Home", labelText = false, y = 0) +
            element(40, 0, 117, "Shorts", dom == "Shorts", labelText = false, y = 160) +
            (if (dom == "Library") element(50, 0, 117, "Library", focused = true, labelText = false, y = 320) else "") +
            "</child></app></child>",
    )

    /** Runs navigateTo from [start] on [screens], where a key moves focus as [moves] says; returns the keys pressed. */
    private fun navigateOn(target: String, start: String, screens: Map<String, TreeNode>, moves: Map<Pair<String, KeyCode>, String>, maxTries: Int = 5, direction: String? = null): List<KeyCode> {
        var state = start
        val keys = mutableListOf<KeyCode>()
        val navigator = Navigator(
            descriptor = { screens.getValue(state) },
            pressKey = { key -> keys += key; state = moves[state to key] ?: state },
            getBounds = ::bounds,
            isHighlighted = isHighlighted,
            findElements = findElements,
        )
        val selector = ElementSelector(textRegex = target)
        assertTrue(navigator.navigate(selector, NavigateToData(selector, direction = direction, maxTries = maxTries)))
        return keys
    }

    @Test
    fun `navigateTo steers to a native element outside an offset WebView from the focused host`() {
        val screens = mapOf("dom" to offsetWebView("YouTube Home"), "native" to offsetWebView(null))
        assertEquals(listOf(KeyCode.REMOTE_UP), navigateOn("Alexa commands", "dom", screens, mapOf(("dom" to KeyCode.REMOTE_UP) to "native")))
    }

    @Test
    fun `navigateTo leaving an offset WebView judges progress on the host, as before`() {
        // DOM focus moves on the first UP while the host does not: that is "stuck", which flips the axis and resets the
        // press budget, so the second UP leaves the WebView within maxTries = 2.
        val screens = mapOf("shorts" to offsetWebView("Shorts"), "home" to offsetWebView("YouTube Home"), "native" to offsetWebView(null))
        val moves = mapOf(("shorts" to KeyCode.REMOTE_UP) to "home", ("home" to KeyCode.REMOTE_UP) to "native")
        assertEquals(listOf(KeyCode.REMOTE_UP, KeyCode.REMOTE_UP), navigateOn("Alexa commands", "shorts", screens, moves, maxTries = 2))
    }

    @Test
    fun `navigateTo walks the DOM by direction to an element that is not on screen yet`() {
        // Until the target shows, progress is judged on the focused DOM element, so a DOM move is not "stuck".
        val screens = mapOf("home" to offsetWebView("YouTube Home"), "shorts" to offsetWebView("Shorts"), "library" to offsetWebView("Library"))
        val moves = mapOf(("home" to KeyCode.REMOTE_DOWN) to "shorts", ("shorts" to KeyCode.REMOTE_DOWN) to "library")
        assertEquals(listOf(KeyCode.REMOTE_DOWN, KeyCode.REMOTE_DOWN), navigateOn("Library", "home", screens, moves, direction = "Remote Dpad Down"))
    }

    @Test
    fun `navigateTo steers to a DOM element in an offset WebView from the focused DOM element`() {
        val screens = mapOf("home" to offsetWebView("YouTube Home"), "shorts" to offsetWebView("Shorts"))
        assertEquals(listOf(KeyCode.REMOTE_DOWN), navigateOn("Shorts", "home", screens, mapOf(("home" to KeyCode.REMOTE_DOWN) to "shorts")))
    }

    @Test
    fun `navigateOnList - the focused WebView host does not count as an ancestor in state`() {
        val before = webView(focusOnClose = false)
        assertFalse(hasStateInParent(before.aggregate().single { it.attributes["text"] == "Close" }, ElementAttribute.FOCUSED, before))

        val after = webView(focusOnClose = true)
        assertTrue(hasStateInParent(after.aggregate().single { it.attributes["text"] == "Close" }, ElementAttribute.FOCUSED, after))
    }

    @Test
    fun `navigateOnList - a focused element still counts for its label despite its trait marker`() {
        val root = screen(element(60, 100, 250, "Settings", focused = true, labelText = true, y = 600))
        assertTrue(hasStateInParent(root.aggregate().single { it.attributes["text"] == "Settings" }, ElementAttribute.FOCUSED, root))
    }

    @Test
    fun `navigateOnList - other target states still count an ancestor that contains another holder`() {
        // A clickable row with its own clickable icon: only focus uses the innermost-holder rule.
        val root = screen(
            """<child x="100" y="600" width="600" height="100" id="70" clickable="true">""" +
                """<child x="600" y="620" width="60" height="60" id="71" clickable="true"/>""" +
                """<child x="120" y="620" width="300" height="60" id="72"><text>Settings</text></child></child>""",
        )
        assertTrue(hasStateInParent(root.aggregate().single { it.attributes["text"] == "Settings" }, ElementAttribute.CLICKABLE, root))
    }
}
