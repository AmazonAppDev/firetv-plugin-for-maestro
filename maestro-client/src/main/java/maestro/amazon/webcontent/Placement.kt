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

import maestro.Bounds
import maestro.TreeNode
import maestro.UiElement
import maestro.UiElement.Companion.toUiElementOrNull

/**
 * How the DOM trees extracted from browser pages are placed in the native view hierarchy: merged onto the
 * native nodes they overlap ([mergeByBounds], upstream's `AndroidWebViewHierarchyClient.mergeHierarchies`
 * algorithm with the profile's merge rules on top), added as children of the anchor node the profile names
 * ([inject]), or put beside the native tree under a new root ([attachAtRoot]).
 */
internal object Placement {

    internal const val WEBVIEW_CLASS = "android.webkit.WebView"

    /**
     * Adds the [pages] as children of the first node whose resource id is [containerId], setting that node's
     * `visible` and `enabled` attributes to `true`. Only the nodes on the path to the container are copied; the
     * rest of the tree is shared with [base], which is returned unchanged when the container is absent.
     */
    fun inject(base: TreeNode, pages: List<TreeNode>, containerId: String): TreeNode {
        if (base.attributes["resource-id"] == containerId) {
            val attributes = (base.attributes + mapOf("visible" to "true", "enabled" to "true")).toMutableMap()
            return base.copy(attributes = attributes, children = base.children + pages)
        }
        if (base.children.isEmpty()) return base
        var injected = false
        val children = base.children.map { child ->
            if (injected) return@map child
            val result = inject(child, pages, containerId)
            if (result !== child) injected = true
            result
        }
        return if (injected) base.copy(children = children) else base
    }

    /** Puts [base] and the [pages] under a new root, so the pages sit beside the native tree. */
    fun attachAtRoot(base: TreeNode, pages: List<TreeNode>): TreeNode = TreeNode(children = listOf(base) + pages)

    /**
     * Merges the extracted [pages] onto the native tree with upstream's `mergeHierarchies` rules. An element takes
     * part when it has text, an id, hint text or accessibility text and a positive area. It is folded into the first
     * native node it overlaps whose text contains its text, or whose id or text equals its id. The elements that fold
     * nowhere are appended beside the native tree under a new root, each of them once; upstream appends each with its
     * whole subtree, so there the same element can appear several times. The profile's merge rules apply on top:
     * `foldOffScreenById` also folds an element into a zero-size native node with the same id, `nativeStateWins`
     * keeps the native state attributes, `syncTypedState` copies the state attributes into the typed node fields,
     * and `webViewFocus = PAGE` clears the focus of the `WebView` nodes when a page reports a focused element. As in
     * upstream, a folded element's attribute map is edited in place before it is copied onto the native node, so
     * callers must pass freshly extracted pages.
     */
    fun mergeByBounds(base: TreeNode, pages: List<TreeNode>, config: WebContentConfig): TreeNode {
        if (pages.isEmpty()) return base
        // Decided before the merge: with nativeStateWins the merge removes `focused` from the folded elements.
        val yieldWebViewFocus = config.webViewFocus == WebViewFocus.PAGE && pagesReportFocus(pages)
        val baseNodes = base.aggregate().mapNotNull { it.toUiElementOrNull() }
        val newNodes = pages.flatMap { it.remainder(baseNodes, config, insideAppended = false) }
        val merged = if (newNodes.isEmpty()) base else TreeNode(children = listOf(base) + newNodes)
        val result = if (yieldWebViewFocus) merged.withWebViewFocusCleared() else merged
        return if (config.syncTypedState) result.syncStateAttributesToTypedFields() else result
    }

    /**
     * The part of this subtree that did not fold into a native node, each element once. A folded element is replaced
     * by its children. An element that cannot take part in the merge is kept only inside an appended element, so a
     * page root is never appended itself.
     */
    private fun TreeNode.remainder(baseNodes: List<UiElement>, config: WebContentConfig, insideAppended: Boolean): List<TreeNode> {
        val element = toUiElementOrNull()?.takeIf { it.isMergeable() }
        if (element != null && baseNodes.any { element.mergeWith(it, config) }) {
            return children.flatMap { it.remainder(baseNodes, config, insideAppended) }
        }
        val kept = children.flatMap { it.remainder(baseNodes, config, insideAppended || element != null) }
        return if (element != null || insideAppended) listOf(copy(children = kept)) else kept
    }

    private val MERGE_KEYS = listOf("text", "resource-id", "hintText", "accessibilityText")

    /** Upstream merges only elements with a positive area that carry text, an id, hint text or accessibility text. */
    private fun UiElement.isMergeable(): Boolean =
        bounds.width > 0 && bounds.height > 0 && MERGE_KEYS.any { treeNode.attributes[it]?.isNotBlank() == true }

    /**
     * True when a page reports a focused element below its root. The root is `document.body`, which the Fire TV
     * extractors report focused whenever nothing in the page has focus, so it does not count.
     */
    private fun pagesReportFocus(pages: List<TreeNode>): Boolean =
        pages.any { page -> page.aggregate().drop(1).any { it.attributes["focused"] == "true" } }

    /** A copy of the tree in which no `WebView` node is focused, in the `focused` attribute and in the typed field. */
    private fun TreeNode.withWebViewFocusCleared(): TreeNode {
        val focusedWebView = attributes["class"] == WEBVIEW_CLASS && (attributes["focused"] == "true" || focused == true)
        return copy(
            attributes = if (focusedWebView) (attributes + ("focused" to "false")).toMutableMap() else attributes,
            children = children.map { it.withWebViewFocusCleared() },
            focused = if (focusedWebView) false else focused,
        )
    }

    private val STATE_KEYS = listOf("focused", "selected", "enabled", "clickable", "checked")
    private val PROTECTED_STATE_KEYS = listOf("selected", "focused", "checked")

    /** Folds this extracted element into [base] when the upstream match rules, or the `foldOffScreenById` rule, hold; returns false when they do not. */
    private fun UiElement.mergeWith(base: UiElement, config: WebContentConfig): Boolean {
        val thisId = this.treeNode.attributes["resource-id"]
        val baseId = base.treeNode.attributes["resource-id"]
        val mergeableId = thisId?.isNotEmpty() == true && baseId?.isNotEmpty() == true && thisId == baseId
        val offScreen = config.foldOffScreenById && mergeableId && base.bounds.width == 0 && base.bounds.height == 0
        if (!offScreen && !this.bounds.intersects(base.bounds)) return false
        val thisTexts = this.treeNode.texts()
        val baseTexts = base.treeNode.texts()

        val mergeableText = thisTexts.any { baseTexts.any { baseText -> baseText.contains(it) } }
        val mergeableId2 = baseTexts.any { it == thisId }
        if (!mergeableText && !mergeableId && !mergeableId2) return false

        val newAttributes = this.treeNode.attributes
        newAttributes.remove("bounds")
        if (baseTexts.isNotEmpty()) {
            newAttributes.remove("text")
            newAttributes.remove("hintText")
            newAttributes.remove("accessibilityText")
        }
        if (baseId?.isNotEmpty() == true) newAttributes.remove("resource-id")
        newAttributes.entries.removeIf { it.value.isEmpty() }

        if (config.nativeStateWins) {
            STATE_KEYS.forEach { newAttributes.remove(it) }
        } else if (config.syncTypedState) {
            for (key in PROTECTED_STATE_KEYS) {
                if (base.treeNode.attributes[key] == "true" && newAttributes[key] != "true") newAttributes.remove(key)
            }
        }

        base.treeNode.attributes += newAttributes
        return true
    }

    /** A copy of the tree whose typed state fields take the value of the attribute of the same name, where the attribute exists. */
    private fun TreeNode.syncStateAttributesToTypedFields(): TreeNode {
        fun typed(key: String, current: Boolean?): Boolean? =
            if (attributes.containsKey(key)) attributes[key] == "true" else current
        return TreeNode(
            attributes = attributes,
            children = children.map { it.syncStateAttributesToTypedFields() },
            clickable = typed("clickable", clickable),
            enabled = typed("enabled", enabled),
            focused = typed("focused", focused),
            checked = typed("checked", checked),
            selected = typed("selected", selected),
        )
    }

    private fun TreeNode.texts(): List<String> =
        listOfNotNull(attributes["text"], attributes["hintText"], attributes["accessibilityText"]).filter { it.isNotEmpty() }

    private fun Bounds.intersects(other: Bounds): Boolean =
        x < other.x + other.width && x + width > other.x && y < other.y + other.height && y + height > other.y
}
