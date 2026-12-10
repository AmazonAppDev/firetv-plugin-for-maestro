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

import maestro.TreeNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.xml.sax.SAXParseException

/**
 * Unit tests for VegaXmlParser.
 *
 * Tests verify that Vega XML format is correctly normalized to match FireOS/Android format,
 * ensuring test YAML compatibility between Vega and FireOS devices.
 *
 * Key Vega XML differences from Android UiAutomator:
 * 1. Text content: <text>Home</text> child elements instead of text="Home" attributes
 * 2. Accessibility: description="..." instead of content-desc="..."
 * 3. Resource IDs: test_id="..." instead of resource-id="..."
 * 4. Bounds: x, y, width, height attributes instead of bounds="[x,y][x2,y2]"
 * 5. Element type: role="..." in addition to class="..."
 *
 * NOTE: parseXmlToTreeNode returns a Document wrapper - actual content is in children[0].
 */
class VegaXmlParserTest {

    /** Helper to get the root element from parsed result (skips Document wrapper) */
    private fun getRoot(xml: String) = VegaXmlParser.parseXmlToTreeNode(xml).children.first()

    // ==================== Text Content Tests ====================

    @Test
    fun `parseVegaTextElements should extract text from child text elements`() {
        val vegaXml = """
            <node>
                <text>Home</text>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("Home", result.attributes["text"])
    }

    @Test
    fun `parseVegaTextElements should handle empty text element`() {
        val vegaXml = """
            <node>
                <text></text>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertNull(result.attributes["text"])
    }

    @Test
    fun `parseVegaTextElements should handle whitespace-only text element`() {
        val vegaXml = """
            <node>
                <text>   </text>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertNull(result.attributes["text"])
    }

    @Test
    fun `parseTextAttribute should use text attribute when present`() {
        val vegaXml = """
            <node text="Settings"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("Settings", result.attributes["text"])
    }

    @Test
    fun `parseTextAttribute should prefer text attribute over child text element`() {
        val vegaXml = """
            <node text="AttributeText">
                <text>ChildText</text>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("AttributeText", result.attributes["text"])
    }

    // ==================== Accessibility Text Tests ====================

    @Test
    fun `parseVegaDescriptionToAccessibilityText should map description to accessibilityText`() {
        val vegaXml = """
            <node description="Navigate to Home"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("Navigate to Home", result.attributes["accessibilityText"])
    }

    // ==================== Resource ID Tests ====================

    @Test
    fun `parseVegaTestIdToResourceId should map test_id to resource-id`() {
        val vegaXml = """
            <node test_id="home_button"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("home_button", result.attributes["resource-id"])
    }

    // ==================== Bounds Calculation Tests ====================

    @Test
    fun `parseVegaBoundsFromDimensions should convert to Android format`() {
        val vegaXml = """
            <node x="100" y="200" width="300" height="400"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("[100,200][400,600]", result.attributes["bounds"])
    }

    @Test
    fun `parseVegaBoundsFromDimensions should handle zero values`() {
        val vegaXml = """
            <node x="0" y="0" width="1920" height="1080"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("[0,0][1920,1080]", result.attributes["bounds"])
    }

    @Test
    fun `parseVegaBoundsIncomplete should not create bounds when dimensions missing`() {
        val vegaXml = """
            <node x="100" y="200"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertNull(result.attributes["bounds"])
    }

    // ==================== Class/Role Tests ====================

    @Test
    fun `parseVegaRoleToClass should map role to class`() {
        val vegaXml = """
            <node role="Button"/>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("Button", result.attributes["class"])
    }

    // ==================== Boolean Attribute Tests ====================

    @Test
    fun `parseBooleanAttributes should parse clickable correctly`() {
        val xml = """<node clickable="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertTrue(result.clickable == true)
        assertEquals("true", result.attributes["clickable"])
    }

    @Test
    fun `parseBooleanAttributes should copy focusable`() {
        val xml = """<node focusable="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertEquals("true", result.attributes["focusable"])
    }

    @Test
    fun `parseBooleanAttributes should copy focusable false`() {
        val xml = """<node focusable="false"/>""".trimIndent()
        val result = getRoot(xml)

        assertEquals("false", result.attributes["focusable"])
    }

    @Test
    fun `parseBooleanAttributes should leave focusable unset when absent`() {
        val xml = """<node clickable="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertNull(result.attributes["focusable"])
    }

    @Test
    fun `parseBooleanAttributes should parse focused correctly`() {
        val xml = """<node focused="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertTrue(result.focused == true)
    }

    @Test
    fun `parseBooleanAttributes should parse checked correctly`() {
        val xml = """<node checked="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertTrue(result.checked == true)
    }

    @Test
    fun `parseBooleanAttributes should parse selected correctly`() {
        val xml = """<node selected="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertTrue(result.selected == true)
    }

    @Test
    fun `parseBooleanAttributes should handle false values`() {
        val xml = """<node clickable="false" focused="false"/>""".trimIndent()
        val result = getRoot(xml)

        assertFalse(result.clickable == true)
        assertFalse(result.focused == true)
        // enabled is always true on Vega (AT has no enabled attribute)
        assertTrue(result.enabled == true)
    }

    // ==================== Nested Hierarchy Tests ====================

    @Test
    fun `parseNestedHierarchy should recursively parse children`() {
        val vegaXml = """
            <hierarchy>
                <node description="Parent" x="0" y="0" width="1920" height="1080">
                    <node description="Child1" x="0" y="0" width="960" height="540"/>
                    <node description="Child2" x="960" y="0" width="960" height="540">
                        <node description="GrandChild" x="960" y="0" width="480" height="270"/>
                    </node>
                </node>
            </hierarchy>
        """.trimIndent()

        val result = getRoot(vegaXml)

        val parent = result.children.find { it.attributes["accessibilityText"] == "Parent" }
        assertNotNull(parent)

        val children = parent!!.children.filter { it.attributes["accessibilityText"] != null }
        assertEquals(2, children.size)

        val child2 = children.find { it.attributes["accessibilityText"] == "Child2" }
        assertNotNull(child2)

        val grandChild = child2!!.children.find { it.attributes["accessibilityText"] == "GrandChild" }
        assertNotNull(grandChild)
    }

    @Test
    fun `parseNestedHierarchy should preserve bounds at all levels`() {
        val vegaXml = """
            <hierarchy>
                <node x="0" y="0" width="100" height="50">
                    <node x="10" y="10" width="30" height="20"/>
                </node>
            </hierarchy>
        """.trimIndent()

        val result = getRoot(vegaXml)

        val parent = result.children.find { it.attributes["bounds"] != null }
        assertNotNull(parent)
        assertEquals("[0,0][100,50]", parent!!.attributes["bounds"])

        val child = parent.children.find { it.attributes["bounds"] != null }
        assertNotNull(child)
        assertEquals("[10,10][40,30]", child!!.attributes["bounds"])
    }

    // ==================== Node Filtering Tests ====================

    @Test
    fun `parser should not include text elements as children`() {
        val vegaXml = """
            <node>
                <text>Home</text>
                <node description="Child"/>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        // Should have 1 child (the <node>), not 2 (text element should be filtered)
        assertEquals(1, result.children.size)
        assertEquals("Child", result.children[0].attributes["accessibilityText"])
    }

    @Test
    fun `parser should not include non-Element nodes as children`() {
        // XML with whitespace text nodes between elements
        val vegaXml = "<root><node description=\"A\"/><node description=\"B\"/></root>"

        val result = getRoot(vegaXml)

        // Should only have Element children, no whitespace text nodes
        result.children.forEach { child ->
            assertTrue(child.attributes.isNotEmpty(), "Child should have attributes (not be an empty text node)")
        }
    }

    // ==================== Edge Cases ====================

    @Test
    fun `parseEmptyNode should not throw`() {
        val xml = """<node/>""".trimIndent()
        val result = getRoot(xml)

        assertNotNull(result)
        assertEquals(mapOf("enabled" to "true"), result.attributes)
    }

    @Test
    fun `parseMalformedXml should throw SAXParseException`() {
        val malformedXml = """
            <node>
                <unclosed>
            </node>
        """.trimIndent()

        assertThrows<SAXParseException> {
            VegaXmlParser.parseXmlToTreeNode(malformedXml)
        }
    }

    @Test
    fun `parseHintText should extract hintText attribute`() {
        val xml = """<node hintText="Enter your name"/>""".trimIndent()
        val result = getRoot(xml)

        assertEquals("Enter your name", result.attributes["hintText"])
    }

    @Test
    fun `parseScrollable should extract scrollable attribute`() {
        val xml = """<node scrollable="true"/>""".trimIndent()
        val result = getRoot(xml)

        assertEquals("true", result.attributes["scrollable"])
    }

    // ==================== Hidden Window Pruning Tests ====================
    //
    // Vega keeps previous screens mounted after navigating away. Each stale <window> stays
    // in the page source WITH ITS OWN focused="true" node and is marked not-visible via the
    // sentinel index/zOrder 2147483647 (Int.MAX_VALUE). Ported from the reference hidden-window pruning:
    // drop those windows so the foreground screen's focus is the only one downstream sees.

    private val SENTINEL = "2147483647"

    /** accessibilityText values reachable anywhere under [node], for asserting survival. */
    private fun TreeNode.descriptions(): List<String> =
        (listOfNotNull(attributes["accessibilityText"]) + children.flatMap { it.descriptions() })

    @Test
    fun `pruneHiddenWindows should drop a window marked hidden via index sentinel`() {
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="0" description="Foreground"/>
                    <window index="$SENTINEL" description="StaleBackground"/>
                </app>
            </hierarchy>
        """.trimIndent()

        val app = getRoot(vegaXml).children.first()

        val windows = app.children.map { it.attributes["accessibilityText"] }
        assertEquals(listOf("Foreground"), windows)
    }

    @Test
    fun `pruneHiddenWindows should key off index and not zOrder`() {
        // Real Vega sets BOTH index and zOrder to the sentinel on a hidden window, but only
        // `index` is present on every <window>. Detection keys off `index` alone: a window
        // carrying a sentinel zOrder but a live index is NOT treated as hidden.
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="0" zOrder="0" description="Foreground"/>
                    <window index="$SENTINEL" zOrder="$SENTINEL" description="StaleBackground"/>
                    <window index="1" zOrder="$SENTINEL" description="ZOrderOnly"/>
                </app>
            </hierarchy>
        """.trimIndent()

        val app = getRoot(vegaXml).children.first()

        val windows = app.children.map { it.attributes["accessibilityText"] }
        assertEquals(listOf("Foreground", "ZOrderOnly"), windows)
    }

    @Test
    fun `pruneHiddenWindows should drop the stale focused node so only foreground focus remains`() {
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="0" description="Foreground">
                        <node description="LiveButton" focused="true"/>
                    </window>
                    <window index="$SENTINEL" description="StaleBackground">
                        <node description="StaleButton" focused="true"/>
                    </window>
                </app>
            </hierarchy>
        """.trimIndent()

        val root = getRoot(vegaXml)

        val focused = root.aggregate().filter { it.focused == true }
        assertEquals(1, focused.size)
        assertEquals("LiveButton", focused.first().attributes["accessibilityText"])
        assertFalse(root.descriptions().contains("StaleButton"))
    }

    @Test
    fun `pruneHiddenWindows should keep hierarchy unchanged when no window is hidden`() {
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="0" description="Only"/>
                </app>
            </hierarchy>
        """.trimIndent()

        val app = getRoot(vegaXml).children.first()

        assertEquals(listOf("Only"), app.children.map { it.attributes["accessibilityText"] })
    }

    // ==================== Window Ordering Tests ====================

    @Test
    fun `window siblings should be ordered topmost-first by index`() {
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="2" description="Back"/>
                    <window index="0" description="Front"/>
                    <window index="1" description="Middle"/>
                </app>
            </hierarchy>
        """.trimIndent()

        val app = getRoot(vegaXml).children.first()

        assertEquals(
            listOf("Front", "Middle", "Back"),
            app.children.map { it.attributes["accessibilityText"] },
        )
    }

    @Test
    fun `app siblings should be ordered by their first window child index`() {
        val vegaXml = """
            <hierarchy>
                <app>
                    <window index="5" description="BackApp"/>
                </app>
                <app>
                    <window index="0" description="FrontApp"/>
                </app>
            </hierarchy>
        """.trimIndent()

        val root = getRoot(vegaXml)

        val firstWindowDesc = root.children.map { app ->
            app.children.first().attributes["accessibilityText"]
        }
        assertEquals(listOf("FrontApp", "BackApp"), firstWindowDesc)
    }

    @Test
    fun `non-window siblings should not be reordered`() {
        // No app/window tags: ordering must be preserved as-authored.
        val vegaXml = """
            <root>
                <node description="First"/>
                <node description="Second"/>
                <node description="Third"/>
            </root>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals(
            listOf("First", "Second", "Third"),
            result.children.map { it.attributes["accessibilityText"] },
        )
    }

    // ==================== Full Vega XML Example ====================

    @Test
    fun `parseFullVegaXml should correctly transform all attributes`() {
        val vegaXml = """
            <node
                description="Home Button"
                test_id="btn_home"
                role="Button"
                x="100"
                y="200"
                width="150"
                height="50"
                clickable="true"
                focused="false">
                <text>Home</text>
            </node>
        """.trimIndent()

        val result = getRoot(vegaXml)

        assertEquals("Home Button", result.attributes["accessibilityText"])
        assertEquals("btn_home", result.attributes["resource-id"])
        assertEquals("Button", result.attributes["class"])
        assertEquals("[100,200][250,250]", result.attributes["bounds"])
        assertEquals("true", result.attributes["clickable"])
        assertEquals("true", result.attributes["enabled"])
        assertEquals("false", result.attributes["focused"])
        assertEquals("Home", result.attributes["text"])

        assertTrue(result.clickable == true)
        assertTrue(result.enabled == true)
        assertFalse(result.focused == true)
    }
}
