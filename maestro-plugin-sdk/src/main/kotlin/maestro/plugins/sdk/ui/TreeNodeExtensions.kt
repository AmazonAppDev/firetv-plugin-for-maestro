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

package maestro.plugins.sdk.ui

import maestro.Bounds
import maestro.TreeNode

/**
 * TreeNode extension functions for Maestro plugin authors.
 *
 * Require explicit import in plugin code:
 *   import maestro.plugins.sdk.ui.getText
 *   import maestro.plugins.sdk.ui.isSelected
 *   import maestro.plugins.sdk.ui.getBounds
 *
 * Usage:
 *   val node: TreeNode = ...
 *   val texts = node.getText(checkChildren = true)
 *   val focused = node.isSelected(ElementAttribute.FOCUSED, checkChildren = true)
 *   val bounds = node.getBounds()
 */

// Negative coordinates are accepted: an element scrolled partly past the left or top edge
// legitimately reports a negative origin, and rejecting it would drop the element from
// geometry entirely rather than placing it off-screen.
private val BOUNDS_PATTERN = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")

/**
 * This node's geometry as [Bounds], or null when it carries no parseable `bounds` attribute.
 *
 * Parses the `"[x1,y1][x2,y2]"` corner form that Android (uiautomator), Vega, and iOS
 * hierarchies expose, into an origin-plus-extent. Container nodes routinely lack bounds, so
 * this returns null rather than throwing, letting a caller walking a hierarchy skip a node
 * without guarding every one. (This is why it differs from `UiElement.toUiElementOrNull`,
 * which throws on a malformed value.)
 *
 * Coordinates stay in raw device pixels. Callers needing coarser buckets (e.g. grouping
 * elements into D-pad rows, where tiles in one rail differ by a few pixels because of focus
 * scaling) should quantise explicitly at the point of use.
 */
fun TreeNode.getBounds(): Bounds? {
    val boundsStr = attributes["bounds"] ?: return null
    val match = BOUNDS_PATTERN.matchEntire(boundsStr.trim()) ?: return null
    val (x1, y1, x2, y2) = match.destructured
    return Bounds(
        x = x1.toInt(),
        y = y1.toInt(),
        width = x2.toInt() - x1.toInt(),
        height = y2.toInt() - y1.toInt(),
    )
}

/**
 * Get text values from this element.
 *
 * Checks element for text/content-desc (accessibilityText).
 * If checkChildren enabled, recursively checks children.
 * Returns list of all found text values for deterministic behavior.
 *
 * @param checkChildren If true, also search child elements recursively
 * @return List of non-empty text values found
 */
fun TreeNode.getText(checkChildren: Boolean = false): List<String> {
    val results = mutableListOf<String>()

    val text = attributes["text"]?.takeIf { value -> value.isNotBlank() }
    if (text != null) results.add(text)

    val contentDesc = attributes["accessibilityText"]?.takeIf { value -> value.isNotBlank() }
    if (contentDesc != null && contentDesc != text) results.add(contentDesc)

    if (!checkChildren) return results

    for (child in children) {
        results.addAll(child.getText(checkChildren = true))
    }

    return results
}

/**
 * True if this node carries [state] — i.e. `attributes[state.attribute] == "true"`.
 *
 * When [state] is null, checks the "current item" states in a single pass: `focused` OR
 * `selected` (different Fire TV / Vega screens mark the current item with one or the other). This
 * is both the natural no-arg meaning and cheaper than calling twice, once per state.
 *
 * The node holding an element's matchable text/id is frequently not the node holding its state
 * flag (a tile may put the focus ring on its container while the label sits on a child), so
 * [checkChildren] widens the search downward.
 *
 * @param state         the state to look for; null = `focused` OR `selected`.
 * @param checkChildren If true, also search descendants recursively — true if THIS node OR any
 *                      descendant carries the state.
 */
fun TreeNode.isSelected(state: ElementAttribute? = null, checkChildren: Boolean = false): Boolean {
    val here = if (state == null) {
        attributes[ElementAttribute.SELECTED.attribute] == "true" ||
            attributes[ElementAttribute.FOCUSED.attribute] == "true"
    } else {
        attributes[state.attribute] == "true"
    }
    if (here) return true
    return checkChildren && children.any { child -> child.isSelected(state, checkChildren = true) }
}
