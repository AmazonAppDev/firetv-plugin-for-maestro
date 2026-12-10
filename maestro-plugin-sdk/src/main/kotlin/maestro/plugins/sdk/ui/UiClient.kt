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
import maestro.Maestro
import maestro.TreeNode
import maestro.utils.MaestroTimer

/**
 * Implementation of [UiClientInterface].
 *
 * Provides UI helper methods for plugin authors:
 * - getElements: core search, always returns list
 * - waitForElements: polling search with timeout (always fresh hierarchy)
 * - isElementPresent: single-snapshot existence check
 * - getSelectedElements: find focused/selected elements
 * - getClickableElements: find navigable elements
 *
 * Matching logic lives in [ElementFilter.isMatch] for reusability.
 *
 * TreeNode extension functions (getText, isSelected) are also available
 * but require an explicit import in plugin code:
 *
 *   import maestro.plugins.sdk.ui.getText
 *   import maestro.plugins.sdk.ui.isSelected
 */
class UiClient internal constructor(
    private val maestro: Maestro,
) : UiClientInterface {

    override fun getElements(filter: ElementFilter, parentNode: TreeNode?): List<TreeNode> {
        val root = parentNode ?: maestro.viewHierarchy().root
        return root.aggregate().filter { node -> filter.isMatch(node) }
    }

    override fun waitForElements(
        filter: ElementFilter,
        timeoutMs: Long,
        pollIntervalMs: Long,
        isExpected: Boolean,
    ): List<TreeNode> {
        var result: List<TreeNode> = emptyList()

        MaestroTimer.retryUntilTrue(timeoutMs, pollIntervalMs) {
            result = getElements(filter)
            if (isExpected) result.isNotEmpty() else result.isEmpty()
        }

        return result
    }

    override fun isElementPresent(filter: ElementFilter, parentNode: TreeNode?): Boolean {
        return getElements(filter, parentNode).isNotEmpty()
    }

    override fun getSelectedElements(parentNode: TreeNode?): List<TreeNode> {
        val root = parentNode ?: maestro.viewHierarchy().root
        return root.aggregate().filter { node -> node.isSelected() }
    }

    override fun getClickableElements(parentNode: TreeNode?): List<TreeNode> {
        val root = parentNode ?: maestro.viewHierarchy().root
        return root.aggregate().filter { node ->
            node.clickable == true || node.attributes["focusable"] == "true"
        }
    }

    // Delegates to the TreeNode.getBounds() extension (same module) so the parsing lives in one
    // place; this override just surfaces it through the SDK for maestro-plugins consumers.
    override fun getBounds(node: TreeNode): Bounds? = node.getBounds()

    // Surfaces the TreeNode.isSelected(state, checkChildren) extension for maestro-plugins
    // consumers (same pattern as getBounds). Null state = focused OR selected.
    override fun isSelected(node: TreeNode, state: ElementAttribute?, checkChildren: Boolean): Boolean =
        node.isSelected(state, checkChildren)
}
