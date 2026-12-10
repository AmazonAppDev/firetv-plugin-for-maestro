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
 * Interface for UI-related operations available to plugin authors.
 * Access via context.pluginsdk.ui
 *
 * All search methods accept [ElementFilter] for criteria and return List<TreeNode>.
 * TreeNode extensions (getText, isSelected) require explicit import:
 *   import maestro.plugins.sdk.ui.getText
 *   import maestro.plugins.sdk.ui.isSelected
 */
interface UiClientInterface {

    /**
     * Finds all elements matching the filter criteria.
     * Always returns a list (empty if none found).
     *
     * @param parentNode Starting node for search (defaults to live hierarchy root if null)
     */
    fun getElements(filter: ElementFilter, parentNode: TreeNode? = null): List<TreeNode>

    /**
     * Polls the hierarchy until elements matching the filter appear/disappear, or timeout.
     * Always re-fetches the live hierarchy on each poll iteration.
     *
     * @param filter Element search criteria
     * @param timeoutMs Maximum wait time in milliseconds
     * @param pollIntervalMs Polling interval in milliseconds
     * @param isExpected If true, wait for element to appear. If false, wait for it to disappear.
     */
    fun waitForElements(
        filter: ElementFilter,
        timeoutMs: Long = 5000,
        pollIntervalMs: Long = 500,
        isExpected: Boolean = true,
    ): List<TreeNode>

    /**
     * Checks if an element matching the filter exists in the current hierarchy (no retry).
     *
     * @param parentNode Starting node for search (defaults to live hierarchy root if null)
     */
    fun isElementPresent(filter: ElementFilter, parentNode: TreeNode? = null): Boolean

    /**
     * Finds elements with selected=true OR focused=true.
     *
     * @param parentNode The node to search within (defaults to live hierarchy root if null)
     */
    fun getSelectedElements(parentNode: TreeNode? = null): List<TreeNode>

    /**
     * Returns only elements that are clickable or focusable (navigable by remote).
     *
     * @param parentNode The node to search within (defaults to live hierarchy root if null)
     */
    fun getClickableElements(parentNode: TreeNode? = null): List<TreeNode>

    /**
     * [node]'s geometry as [Bounds] (raw device pixels), or null when it carries no parseable
     * `bounds` attribute. Container nodes routinely lack bounds, so this returns null rather
     * than throwing, letting a caller walking a hierarchy skip a node without guarding each one.
     *
     * This surfaces the `TreeNode.getBounds()` extension (in maestro-plugin-sdk) through the SDK
     * so plugins that depend only on maestro-plugins can read geometry without importing the
     * extension module.
     */
    fun getBounds(node: TreeNode): Bounds?

    /**
     * True if [node] carries [state] (its `attributes[state.attribute]` is `"true"`). A null
     * [state] checks `focused` OR `selected` in a single pass — the "current item" default.
     * When [checkChildren] is true, also searches descendants — true if the node OR any descendant
     * carries the state (the focus/selected flag often sits on a child of the element holding the
     * matchable text/id).
     *
     * Surfaces the `TreeNode.isSelected(state, checkChildren)` extension (in maestro-plugin-sdk)
     * so plugins that depend only on maestro-plugins can do the check without the extension module.
     */
    fun isSelected(node: TreeNode, state: ElementAttribute? = null, checkChildren: Boolean = false): Boolean
}
