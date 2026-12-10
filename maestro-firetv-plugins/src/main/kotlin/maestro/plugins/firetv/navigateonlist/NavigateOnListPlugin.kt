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

package maestro.plugins.firetv.navigateonlist

import maestro.plugins.firetv.shared.VALID_DIRECTIONS
import maestro.plugins.firetv.shared.getOppositeDirection
import maestro.plugins.firetv.shared.hasStateInParent
import maestro.plugins.firetv.shared.validateTargetState
import maestro.plugins.firetv.shared.resolveLocalizedQuery
import com.fasterxml.jackson.core.JsonLocation
import maestro.Filters
import maestro.js.JsEngine
import maestro.KeyCode
import maestro.orchestra.util.Env.evaluateScripts
import maestro.TreeNode
import maestro.UiElement
import maestro.UiElement.Companion.toUiElementOrNull
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException
import maestro.plugins.sdk.ui.ElementAttribute
import org.slf4j.LoggerFactory

data class NavigateOnListData(
    val text: String? = null,
    val code: String = "",
    val maxTries: Int = 10,
    val andSelect: Boolean = false,
    val id: String? = null,
    val targetState: String = "",
)

/**
 * Temporarily supported to help existing teams migrate tests to Maestro 2.0.
 * Will be deprecated in favor of a newer centralized navigation method post migration.
 */
class NavigateOnListPlugin : CommandPlugin<NavigateOnListData> {

    private val logger = LoggerFactory.getLogger(NavigateOnListPlugin::class.java)
    private val REGEX_OPTIONS = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)

    override val commandName = "navigateOnList"
    override val commandClass = NavigateOnListData::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): NavigateOnListData {
        if (yamlContent is String) {
            return NavigateOnListData(text = yamlContent)
        }

        val map = yamlContent as? Map<*, *>
            ?: throw PluginValidationException("navigateOnList", "Expected a map or string")

        return NavigateOnListData(
            text = map["text"] as? String,
            code = map["code"] as? String ?: "",
            maxTries = (map["maxTries"] as? Number)?.toInt() ?: 10,
            andSelect = map["andSelect"] as? Boolean ?: false,
            id = map["id"] as? String,
            targetState = map["targetState"] as? String ?: "",
        )
    }

    override fun evaluateScripts(commandData: NavigateOnListData, jsEngine: JsEngine): NavigateOnListData {
        val resolved = commandData.copy(
            text = commandData.text?.evaluateScripts(jsEngine),
            code = commandData.code.evaluateScripts(jsEngine),
            id = commandData.id?.evaluateScripts(jsEngine),
            targetState = commandData.targetState.evaluateScripts(jsEngine),
        )
        // Validate the resolved targetState (not the literal), so a scripted "${myState}" is
        // judged on the value it resolves to. See validateTargetState.
        validateTargetState("navigateOnList", resolved.targetState)
        return resolved
    }

    override fun getDescription(commandData: NavigateOnListData): String {
        return buildString {
            append("Navigate")
            when {
                commandData.text != null && commandData.id != null -> append(" to '${commandData.text}' with resource ID '${commandData.id}'")
                commandData.text != null -> append(" to '${commandData.text}'")
                commandData.id != null -> append(" with resource ID '${commandData.id}'")
            }
            if (commandData.andSelect) append(" and select")
            append(" (state: '${commandData.targetState.ifEmpty { "selected" }}').")
        }
    }

    override val androidHandler = object : PlatformHandler<NavigateOnListData> {
        override fun execute(commandData: NavigateOnListData, context: PluginExecutionContext): Boolean {
            logger.warn("This Plugin is on the path of deprecation.")
            return navigateOnList(commandData, context) { code ->
                context.maestro.driver.pressKey(code)
            }
        }
    }

    override val vegaHandler = androidHandler

    private fun navigateOnList(
        commandData: NavigateOnListData,
        context: PluginExecutionContext,
        pressKey: (KeyCode) -> Unit
    ): Boolean {
        if (commandData.text.isNullOrEmpty() && commandData.id.isNullOrEmpty()) {
            throw RuntimeException("Must provide either text and/or resourceid")
        }

        if (commandData.maxTries <= 0) {
            throw RuntimeException("maxTries must be greater than 0")
        }

        // targetState was validated at parse time (validateTargetState); resolve the state name.
        val targetState = if (commandData.targetState.isEmpty()) {
            ElementAttribute.SELECTED
        } else {
            ElementAttribute.getByName(commandData.targetState) ?: ElementAttribute.SELECTED
        }

        val keyCode = if (commandData.code.isEmpty()) {
            KeyCode.REMOTE_DOWN
        } else {
            KeyCode.getByName(commandData.code)
                ?: throw RuntimeException("Invalid Key code: ${commandData.code}")
        }

        if (keyCode !in VALID_DIRECTIONS) {
            throw RuntimeException("Invalid navigation direction. Must be one of: ${VALID_DIRECTIONS.joinToString()}")
        }

        val oppositeCode = getOppositeDirection(keyCode)!!

        // Translate text to match the device's current locale
        val resolvedData = commandData.text?.takeIf { it.isNotEmpty() }?.let { text ->
            commandData.copy(text = resolveLocalizedQuery(context.pluginsdk.localization, text))
        } ?: commandData

        val firstAttempt = startNavigation(keyCode, resolvedData, targetState, context, false, pressKey)
        if (firstAttempt.success) return true

        if (firstAttempt.needsReverseDirection) {
            val reverseAttempt = startNavigation(oppositeCode, resolvedData, targetState, context, true, pressKey,
                maxTriesOverride = resolvedData.maxTries * 2)
            if (reverseAttempt.success) return true
        }

        throw RuntimeException(
            "Could not navigate to element: ${commandData.text ?: commandData.id}"
        )
    }

    private fun startNavigation(
        code: KeyCode,
        commandData: NavigateOnListData,
        targetState: ElementAttribute,
        context: PluginExecutionContext,
        isReverseAttempt: Boolean,
        pressKey: (KeyCode) -> Unit,
        maxTriesOverride: Int? = null
    ): ListNavigationState {
        val maxTries = maxTriesOverride ?: commandData.maxTries
        var lastState: TreeNode? = null
        val driver = context.maestro.driver

        repeat(maxTries + 1) {
            val cachedDescriptor = driver.contentDescriptor()

            val element = when {
                !commandData.text.isNullOrEmpty() && !commandData.id.isNullOrEmpty() ->
                    filterByText(commandData.text, cachedDescriptor)
                        ?.takeIf { toRegexSafe(commandData.id).containsMatchIn(it.treeNode.attributes["resource-id"] ?: "") }
                !commandData.text.isNullOrEmpty() -> filterByText(commandData.text, cachedDescriptor)
                !commandData.id.isNullOrEmpty() -> filterById(commandData.id, cachedDescriptor)
                else -> null
            }

            when {
                element != null && (
                    element.treeNode.attributes[targetState.attribute] == "true" ||
                    hasStateInParent(element.treeNode, targetState, cachedDescriptor)
                ) -> {
                    if (commandData.andSelect) {
                        pressKey(KeyCode.REMOTE_CENTER)
                    }
                    return ListNavigationState(success = true, needsReverseDirection = false)
                }
                cachedDescriptor == lastState -> return ListNavigationState(
                    success = false,
                    needsReverseDirection = !isReverseAttempt
                )
                else -> {
                    lastState = cachedDescriptor
                    pressKey(code)
                }
            }
        }
        return ListNavigationState(success = false, needsReverseDirection = false)
    }

    private fun filterByText(textRegex: String, hierarchy: TreeNode): UiElement? {
        val regex = toRegexSafe(textRegex)
        val textMatcher = Filters.textMatches(regex)
        val filterFunc = Filters.deepestMatchingElement(textMatcher)
        return filterFunc(hierarchy.aggregate()).firstOrNull()?.toUiElementOrNull()
    }

    private fun filterById(idRegex: String, hierarchy: TreeNode): UiElement? {
        val regex = toRegexSafe(idRegex)
        val idMatcher = Filters.idMatches(regex)
        val filterFunc = Filters.deepestMatchingElement(idMatcher)
        return filterFunc(hierarchy.aggregate()).firstOrNull()?.toUiElementOrNull()
    }

    private fun toRegexSafe(text: String): Regex {
        return try {
            text.toRegex(REGEX_OPTIONS)
        } catch (e: Exception) {
            Regex.escape(text).toRegex(REGEX_OPTIONS)
        }
    }
}

private data class ListNavigationState(
    val success: Boolean,
    val needsReverseDirection: Boolean
)
