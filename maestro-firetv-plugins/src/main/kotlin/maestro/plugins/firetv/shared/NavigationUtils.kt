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

package maestro.plugins.firetv.shared

import maestro.KeyCode
import maestro.TreeNode
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.ui.ElementAttribute

fun getOppositeDirection(code: KeyCode): KeyCode? {
    return when (code) {
        KeyCode.REMOTE_UP -> KeyCode.REMOTE_DOWN
        KeyCode.REMOTE_DOWN -> KeyCode.REMOTE_UP
        KeyCode.REMOTE_LEFT -> KeyCode.REMOTE_RIGHT
        KeyCode.REMOTE_RIGHT -> KeyCode.REMOTE_LEFT
        else -> null
    }
}

val VALID_DIRECTIONS = setOf(KeyCode.REMOTE_UP, KeyCode.REMOTE_DOWN, KeyCode.REMOTE_LEFT, KeyCode.REMOTE_RIGHT)

fun hasStateInParent(node: TreeNode, targetState: ElementAttribute, root: TreeNode): Boolean {
    fun findParentWithState(current: TreeNode, lookingFor: TreeNode): Boolean {
        if (current.children.contains(lookingFor)) {
            // For focus only: an ancestor that is focused over a deeper focused element is not the
            // cursor (a Vega WebView host stays focused while the focused DOM element sits inside it).
            // Only nodes with bounds count; Vega's boundless trait markers mirror their parent's state.
            // Other target states (clickable, enabled, ...) nest normally and keep the old rule.
            if (current.attributes[targetState.attribute] == "true" &&
                (targetState != ElementAttribute.FOCUSED || current.children.none { child ->
                    child.aggregate().any { it.attributes[targetState.attribute] == "true" && it.attributes["bounds"] != null }
                })
            ) {
                return true
            }
            return findParentWithState(root, current)
        }
        for (child in current.children) {
            if (findParentWithState(child, lookingFor)) return true
        }
        return false
    }
    return findParentWithState(root, node)
}

/**
 * Boolean-state attributes valid as a navigation `targetState` — arrival checks
 * `attributes[state] == "true"`. String attributes (text/resource-id/bounds/...) resolve via
 * [ElementAttribute.getByName] but never equal "true", so they are not valid targets. Shared by
 * `navigateOnList` and `navigateTo`.
 */
val VALID_TARGET_STATES = setOf(
    ElementAttribute.SELECTED,
    ElementAttribute.FOCUSED,
    ElementAttribute.FOCUSABLE,
    ElementAttribute.CLICKABLE,
    ElementAttribute.ENABLED,
    ElementAttribute.CHECKED,
    ElementAttribute.SCROLLABLE,
)

/**
 * Validates a navigation `targetState` against [VALID_TARGET_STATES], throwing
 * [PluginValidationException] (naming [commandName]) on an invalid value. Empty is allowed — the
 * caller defaults it.
 *
 * Call AFTER script resolution: `targetState` is script-interpolated, so validating the literal
 * `${'$'}{...}` at parse time would wrongly reject a value that resolves to a valid state.
 */
fun validateTargetState(commandName: String, targetState: String) {
    if (targetState.isEmpty()) return
    val attr = ElementAttribute.getByName(targetState)
    if (attr == null || attr !in VALID_TARGET_STATES) {
        throw PluginValidationException(
            commandName,
            "Invalid target state: '$targetState'. Must be one of: " +
                VALID_TARGET_STATES.joinToString { it.attribute },
        )
    }
}
