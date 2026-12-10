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

import maestro.TreeNode

/**
 * Reusable filter criteria for element search operations.
 * Passed to getElements, waitForElements, isElementPresent.
 *
 * Usage:
 *   val filter = ElementFilter(text = "Home", focused = true)
 *   val elements = ui.getElements(filter)
 *   val waited = ui.waitForElements(filter, timeoutMs = 10000)
 *   val present = ui.isElementPresent(filter)
 *
 * Matching:
 *   - containsAll = true (default): ALL specified fields must match (AND)
 *   - containsAll = false: at least ONE field must match (OR)
 *   - useRegex: full-match regex (use ".*pattern.*" for partial)
 *   - ignoreCase: case-insensitive matching (default true)
 */
data class ElementFilter(
    // String fields
    val text: String? = null,
    val id: String? = null,
    val className: String? = null,
    val contentDescription: String? = null,
    val bounds: String? = null,

    // Boolean fields (typed TreeNode fields)
    val focused: Boolean? = null,
    val selected: Boolean? = null,
    val clickable: Boolean? = null,
    val enabled: Boolean? = null,
    val checked: Boolean? = null,

    // Boolean fields (stored as strings in attributes)
    val focusable: Boolean? = null,
    val scrollable: Boolean? = null,

    // Matching options
    val useRegex: Boolean = false,
    val ignoreCase: Boolean = true,
    val containsAll: Boolean = true,

    // Escape hatch for rare attributes (hintText, important-for-accessibility, error)
    val attributes: Map<String, String>? = null,
) {
    /**
     * Check if a TreeNode matches this filter's criteria.
     */
    fun isMatch(node: TreeNode): Boolean {
        val results = mutableListOf<Boolean>()

        // String fields with name mapping
        val textVal = text
        if (textVal != null) results.add(matchString(textVal, node.attributes["text"] ?: ""))

        val idVal = id
        if (idVal != null) results.add(matchString(idVal, node.attributes["resource-id"] ?: ""))

        val classVal = className
        if (classVal != null) results.add(matchString(classVal, node.attributes["class"] ?: ""))

        val descVal = contentDescription
        if (descVal != null) results.add(matchString(descVal, node.attributes["accessibilityText"] ?: ""))

        val boundsVal = bounds
        if (boundsVal != null) results.add(matchString(boundsVal, node.attributes["bounds"] ?: ""))

        // Boolean fields (typed TreeNode fields)
        val focusedVal = focused
        if (focusedVal != null) results.add(node.focused == focusedVal)

        val selectedVal = selected
        if (selectedVal != null) results.add(node.selected == selectedVal)

        val clickableVal = clickable
        if (clickableVal != null) results.add(node.clickable == clickableVal)

        val enabledVal = enabled
        if (enabledVal != null) results.add(node.enabled == enabledVal)

        val checkedVal = checked
        if (checkedVal != null) results.add(node.checked == checkedVal)

        // Boolean fields (stored as strings in attributes)
        val focusableVal = focusable
        if (focusableVal != null) results.add(node.attributes["focusable"] == focusableVal.toString())

        val scrollableVal = scrollable
        if (scrollableVal != null) results.add(node.attributes["scrollable"] == scrollableVal.toString())

        // Raw attributes escape hatch
        if (attributes != null) {
            for ((key, value) in attributes) {
                results.add(matchString(value, node.attributes[key] ?: ""))
            }
        }

        if (results.isEmpty()) return true
        return if (containsAll) results.all { result -> result } else results.any { result -> result }
    }

    private fun matchString(pattern: String, actual: String): Boolean {
        return if (useRegex) {
            try {
                val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                pattern.toRegex(options).matches(actual)
            } catch (_: Exception) {
                false
            }
        } else {
            actual.equals(pattern, ignoreCase = ignoreCase)
        }
    }
}
