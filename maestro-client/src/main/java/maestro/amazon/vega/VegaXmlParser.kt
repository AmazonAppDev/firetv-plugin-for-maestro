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
import org.w3c.dom.Element
import org.w3c.dom.Node
import javax.xml.parsers.DocumentBuilderFactory

/**
 * XML Parser for Vega Automation Toolkit UI hierarchy.
 *
 * Normalizes Vega XML format to match FireOS/Android format,
 * ensuring test YAML compatibility between Vega and FireOS devices.
 *
 * Key differences from Android UiAutomator:
 * 1. Text: <text>Home</text> child elements instead of text="Home" attributes
 * 2. Accessibility: description="..." instead of content-desc="..."
 * 3. Resource IDs: test_id="..." instead of resource-id="..."
 * 4. Bounds: x, y, width, height instead of bounds="[x,y][x2,y2]"
 * 5. Element type: role="..." in addition to class="..."
 */
object VegaXmlParser {

    private val documentBuilderFactory = DocumentBuilderFactory.newInstance()

    private val DIRECT_COPY_ATTRIBUTES = listOf(
        "hintText", "clickable", "focusable", "focused", "checked", "scrollable", "selected"
    )

    // Vega marks a not-visible window with this sentinel on `index` (Int.MAX_VALUE, 2^31-1).
    // Vega keeps previous screens mounted after navigating away — each stale <window> stays
    // in the page source WITH ITS OWN focused="true" node. Pruning those hidden windows drops
    // the stale focus so the foreground screen is the only one the navigator sees.
    //
    // `index` is the attribute to key off: a hidden window sets both `index` and `zOrder` to
    // the sentinel, but only `index` is present on every <window> (nested inner windows carry
    // `index` alone), so `zOrder` adds no signal and is not universally available. Same
    // attribute the hidden-window pruning uses, for detection and for ordering.
    private const val HIDDEN_WINDOW_SENTINEL = "2147483647"

    private fun Element.isHiddenWindow(): Boolean =
        tagName == "window" && getAttribute("index") == HIDDEN_WINDOW_SENTINEL

    /**
     * Window layering key for ordering surviving windows front-to-back (lowest index =
     * topmost). Windows sit under <app> elements (root → app → window), so for an <app>
     * we use its first <window> child's index; for a bare <window> its own index; else 0
     * (assume topmost). Mirrors the reference post-prune sort so that, once hidden windows are
     * dropped, the foreground window's focused node is the first one the navigator sees.
     */
    private fun Element.windowIndex(): Int {
        val self = if (tagName == "window") getAttribute("index").toIntOrNull() else null
        if (self != null) return self
        val childNodes = childNodes
        for (i in 0 until childNodes.length) {
            val c = childNodes.item(i)
            if (c is Element && c.tagName == "window") {
                return c.getAttribute("index").toIntOrNull() ?: 0
            }
        }
        return 0
    }

    fun parseXmlToTreeNode(xml: String): TreeNode {
        val document = documentBuilderFactory
            .newDocumentBuilder()
            .parse(xml.byteInputStream())
        return mapHierarchy(document)
    }

    private fun mapHierarchy(node: Node): TreeNode {
        val attributes = if (node is Element) {
            val attrs = mutableMapOf<String, String>()

            extractTextFromChildren(node)?.let { attrs["text"] = it }
            if (node.hasAttribute("text")) attrs["text"] = node.getAttribute("text")

            node.getAttributeOrNull("description")?.let { attrs["accessibilityText"] = it }
            node.getAttributeOrNull("test_id")?.let { attrs["resource-id"] = it }
            calculateBounds(node)?.let { attrs["bounds"] = it }
            node.getAttributeOrNull("role")?.let { attrs["class"] = it }

            DIRECT_COPY_ATTRIBUTES.forEach { attr ->
                if (node.hasAttribute(attr)) attrs[attr] = node.getAttribute(attr)
            }

            attrs["enabled"] = "true"
            attrs
        } else {
            emptyMap()
        }

        val children = mutableListOf<TreeNode>()
        val childNodes = node.childNodes
        var childElements = (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName != "text" }  // <text> elements are data carriers, already extracted above
            .filterNot { it.isHiddenWindow() }  // drop stale/background windows (kept mounted by Vega)

        // If these children are window-bearing layers (app/window), order them topmost-first
        // (lowest window index). After the hidden-window prune above, this makes the
        // foreground window's focused node the first one downstream code encounters.
        if (childElements.any { it.tagName == "app" || it.tagName == "window" }) {
            childElements = childElements.sortedBy { it.windowIndex() }
        }

        childElements.forEach { children += mapHierarchy(it) }

        return TreeNode(
            attributes = attributes.toMutableMap(),
            children = children,
            clickable = node.getBoolean("clickable"),
            enabled = true,
            focused = node.getBoolean("focused"),
            checked = node.getBoolean("checked"),
            selected = node.getBoolean("selected"),
        )
    }

    private fun extractTextFromChildren(node: Element): String? {
        val childNodes = node.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i)
            if (child is Element && child.tagName == "text") {
                val text = child.textContent.trim()
                if (text.isNotEmpty()) return text
            }
        }
        return null
    }

    private fun calculateBounds(node: Element): String? {
        val x = node.getAttribute("x").toIntOrNull() ?: return null
        val y = node.getAttribute("y").toIntOrNull() ?: return null
        val width = node.getAttribute("width").toIntOrNull() ?: return null
        val height = node.getAttribute("height").toIntOrNull() ?: return null
        return "[$x,$y][${x + width},${y + height}]"
    }

    private fun Element.getAttributeOrNull(name: String): String? {
        return if (hasAttribute(name)) getAttribute(name) else null
    }

    private fun Node.getBoolean(name: String): Boolean? {
        val element = this as? Element ?: return null
        if (!element.hasAttribute(name)) return null
        return element.getAttribute(name) == "true"
    }
}
