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

package maestro.plugins.firetv.findandexecuteremotemoves

import io.mockk.every
import io.mockk.mockk
import maestro.Bounds
import maestro.Driver
import maestro.KeyCode
import maestro.TreeNode
import maestro.amazon.vega.VegaXmlParser
import maestro.drivers.FireOSDriver
import maestro.drivers.VegaDriver
import maestro.plugins.sdk.ui.UiClientInterface
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The grid that findAndExecuteRemoteMoves counts key presses on. Vega trees are parsed by
 * [VegaXmlParser], which copies `focusable` onto every node, containers included.
 */
class UINavigatorUtilTest {

    private val ui = mockk<UiClientInterface> {
        every { getBounds(any()) } answers { bounds(firstArg()) }
    }

    private fun bounds(n: TreeNode): Bounds? {
        val v = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""").find(n.attributes["bounds"] ?: return null)?.groupValues ?: return null
        return Bounds(v[1].toInt(), v[2].toInt(), v[3].toInt() - v[1].toInt(), v[4].toInt() - v[2].toInt())
    }

    private inline fun <reified D : Driver> gridOf(tree: TreeNode) = UINavigatorUtil().also { nav ->
        nav.buildGrid(mockk<D> { every { contentDescriptor(any()) } returns tree }, ui)
    }

    /** The tree as the Vega parser gave it before it copied `focusable`. */
    private fun withoutFocusable(n: TreeNode): TreeNode =
        n.copy(attributes = (n.attributes - "focusable").toMutableMap(), children = n.children.map { withoutFocusable(it) })

    private fun describe(nav: UINavigatorUtil) =
        nav.grid.values.map { row -> row.map { "${it.text}@${it.rowGridIndex},${it.colGridIndex}" } } to nav.currentFocus?.text

    private fun vegaScreen(body: String) = VegaXmlParser.parseXmlToTreeNode(
        """<?xml version="1.0"?><root id="1"><app id="2" appName="com.example.app">""" +
            """<window x="0" y="0" width="1920" height="1080" id="3" index="0">$body</window></app></root>""",
    )

    private fun vegaTile(id: Int, x: Int, y: Int, label: String, focused: Boolean = false) =
        """<child x="$x" y="$y" width="250" height="200" id="$id" clickable="true" focusable="true" focused="$focused" description="$label">""" +
            """<traits><tappable handler="$id"/><focusable focused="$focused" setFocus="$id"/></traits></child>"""

    /** A rail: a container that is focusable but not clickable, with its top-left above and left of its tiles. */
    private fun vegaRail(id: Int, y: Int, tiles: String) =
        """<child x="0" y="$y" width="1920" height="300" id="$id" focusable="true" focused="false">""" +
            """<traits><focusable focused="false" setFocus="$id"/></traits>$tiles</child>"""

    /** Two rails of three tiles, focus on "Home", the first tile of the first rail. */
    private val vegaLauncher = vegaScreen(
        vegaRail(10, 200, vegaTile(11, 100, 250, "Home", focused = true) + vegaTile(12, 400, 250, "Live") + vegaTile(13, 700, 250, "Find")) +
            vegaRail(20, 600, vegaTile(21, 100, 650, "Prime Video") + vegaTile(22, 400, 650, "Netflix") + vegaTile(23, 700, 650, "YouTube")),
    )

    /** A WebView that starts at (100, 300): the host keeps `focused="true"` while "Link A" inside it has the focus. */
    private val vegaWebView = vegaScreen(
        """<child x="100" y="300" width="1200" height="500" id="10" focusable="true" focused="true" test_id="2">""" +
            """<traits><focusable focused="true" setFocus="1"/></traits><app id="20" appName="Webview">""" +
            """<child x="100" y="300" width="1200" height="500" id="21">""" +
            vegaTile(30, 100, 300, "Button one") + vegaTile(40, 600, 300, "Close") +
            vegaTile(50, 100, 500, "Link A", focused = true) + vegaTile(60, 600, 500, "Link B") +
            "</child></app></child>",
    )

    /** A login form: the text input is focusable but not clickable (KI-2). */
    private val vegaLogin = vegaScreen(
        """<child x="660" y="400" width="600" height="80" id="30" focusable="true" focused="false" role="edit" test_id="login-email-input">""" +
            """<traits><focusable focused="false" setFocus="30"/></traits>""" +
            """<child x="680" y="420" width="560" height="40" id="31"><text>Email</text></child></child>""" +
            vegaTile(40, 660, 560, "Log In", focused = true),
    )

    @Test
    fun `on Vega a focusable rail is not a cell, so the moves match the tiles`() {
        val nav = gridOf<VegaDriver>(vegaLauncher)

        assertEquals(listOf(3, 3), nav.grid.values.map { it.size })
        assertEquals("Home", nav.currentFocus?.text)
        assertEquals(listOf(KeyCode.REMOTE_DOWN, KeyCode.REMOTE_RIGHT), nav.calculateMoves(null, "Netflix", false))
        assertEquals(listOf(KeyCode.REMOTE_RIGHT, KeyCode.REMOTE_RIGHT), nav.calculateMoves(null, "Find", false))
    }

    @Test
    fun `on Vega a WebView host is not a cell, so the moves match its web elements`() {
        val nav = gridOf<VegaDriver>(vegaWebView)

        assertEquals(listOf(2, 2), nav.grid.values.map { it.size })
        assertEquals("Link A", nav.currentFocus?.text)
        assertEquals(listOf(KeyCode.REMOTE_UP), nav.calculateMoves(null, "Button one", false))
        assertEquals(listOf(KeyCode.REMOTE_UP, KeyCode.REMOTE_RIGHT), nav.calculateMoves(null, "Close", false))
    }

    @Test
    fun `on Vega the grid is the one built before the hierarchy carried focusable`() {
        for (screen in listOf(vegaLauncher, vegaWebView, vegaLogin)) {
            assertEquals(describe(gridOf<VegaDriver>(withoutFocusable(screen))), describe(gridOf<VegaDriver>(screen)))
        }
        // So an element that is only focusable is still out of reach (KI-2); navigateTo reaches it.
        assertFailsWith<RuntimeException> { gridOf<VegaDriver>(vegaLogin).calculateMoves(null, "login-email-input", false) }
    }

    @Test
    fun `on Fire OS a focusable node that is not clickable is still a cell`() {
        fun card(x: Int, label: String, focused: Boolean = false) = TreeNode(
            attributes = mutableMapOf(
                "text" to label,
                "bounds" to "[$x,600][${x + 250},800]",
                "clickable" to "false",
                "focusable" to "true",
                "focused" to focused.toString(),
            ),
        )
        val row = TreeNode(
            attributes = mutableMapOf("bounds" to "[0,0][1920,1080]"),
            children = listOf(card(100, "Prime Video", focused = true), card(400, "Netflix"), card(700, "YouTube")),
        )

        val nav = gridOf<FireOSDriver>(row)

        assertEquals(listOf(3), nav.grid.values.map { it.size })
        assertEquals("Prime Video", nav.currentFocus?.text)
        assertEquals(listOf(KeyCode.REMOTE_RIGHT, KeyCode.REMOTE_RIGHT), nav.calculateMoves(null, "YouTube", false))
    }
}
