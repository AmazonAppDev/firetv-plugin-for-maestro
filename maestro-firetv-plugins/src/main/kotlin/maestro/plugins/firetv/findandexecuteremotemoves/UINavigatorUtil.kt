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

import maestro.Driver
import maestro.KeyCode
import maestro.TreeNode
import maestro.drivers.VegaDriver
import maestro.plugins.sdk.ui.UiClientInterface
import org.slf4j.LoggerFactory
import java.util.*
import kotlin.math.abs

private const val ATTR_CLICKABLE = "clickable"
private const val ATTR_FOCUSABLE = "focusable"
private const val ATTR_FOCUSED = "focused"
private const val ATTR_TEXT = "text"
private const val ATTR_ACCESSIBILITY_TEXT = "accessibilityText"
private const val ATTR_CONTENT_DESC = "content-desc"
private const val ATTR_RESOURCE_ID = "resource-id"

// Tiles in one rail differ by a few raw pixels because of focus scaling, so origins are
// divided down into coarse buckets before they become grid rows/columns. Applied here, at the
// point of use, rather than inside the SDK parser, which keeps raw device pixels.
private const val PIXEL_SCALE_ROUND_OFF = 10

class NavigableNode(
    val text: String?,
    val gridRowNum: Int,
    val gridColNum: Int,
    var rowGridIndex: Int?,
    var colGridIndex: Int?,
    var isFocused: Boolean? = false
)

class UINavigatorUtil {
    private val LOGGER = LoggerFactory.getLogger(UINavigatorUtil::class.java)

    var currentFocus: NavigableNode? = null
    val grid = TreeMap<Int, ArrayList<NavigableNode>>()
    val nodeToLocationMap = TreeMap<String, NavigableNode>()
    var movesCache: MutableList<NavigableNode> = mutableListOf()

    fun buildGrid(driver: Driver, ui: UiClientInterface) {
        LOGGER.info("Build Grid")
        try {
            grid.clear()
            nodeToLocationMap.clear()
            currentFocus = null
            movesCache = mutableListOf()
            val treeNode = driver.contentDescriptor()
            traverseNodes(treeNode, ui, countFocusable = driver !is VegaDriver)
            grid.forEach { (_, arrayList) ->
                arrayList.sortBy { it.gridColNum }
            }

            for ((rowIndex, entry) in grid.entries.withIndex()) {
                for ((colIndex, node) in entry.value.withIndex()) {
                    node.rowGridIndex = rowIndex
                    node.colGridIndex = colIndex
                }
            }
        } catch (e: Exception) {
            throw RuntimeException("Unable to construct grid due to $e", e)
        }
    }

    /**
     * Adds the D-pad targets under [node] to the grid: every clickable node and, with [countFocusable]
     * (Fire OS), every focusable node too.
     *
     * On Vega the grid uses clickable nodes only, as it did before the Vega hierarchy carried
     * `focusable`. Vega also marks containers focusable, such as a rail of tiles or a WebView host,
     * and a container cell next to its tiles makes every count that crosses it wrong.
     */
    private fun traverseNodes(node: TreeNode, ui: UiClientInterface, countFocusable: Boolean) {
        if (node.attributes[ATTR_CLICKABLE].equals("true") ||
            (countFocusable && node.attributes[ATTR_FOCUSABLE].equals("true"))
        ) {
            val bounds = ui.getBounds(node)
            val gridRow = bounds?.let { it.y / PIXEL_SCALE_ROUND_OFF }
            val gridCol = bounds?.let { it.x / PIXEL_SCALE_ROUND_OFF }

            val nodeIdentifier = node.attributes[ATTR_TEXT]?.takeUnless { it.isBlank() }
                ?: node.attributes[ATTR_ACCESSIBILITY_TEXT]?.takeUnless { it.isBlank() }
                ?: node.attributes[ATTR_CONTENT_DESC]?.takeUnless { it.isBlank() }
                ?: node.attributes[ATTR_RESOURCE_ID]?.takeUnless { it.isBlank() }
                ?: "NoId:${gridCol}-${gridRow}"

            if (gridRow != null && gridCol != null) {
                val navigableNode = NavigableNode(
                    nodeIdentifier,
                    gridRow,
                    gridCol,
                    null,
                    null,
                    false
                )
                grid.getOrPut(gridRow) { ArrayList() }.add(navigableNode)
                nodeToLocationMap[nodeIdentifier] = navigableNode
                if (node.attributes[ATTR_FOCUSED].equals("true")) {
                    navigableNode.isFocused = true
                    currentFocus = navigableNode
                }
            }
        }
        node.children.forEach { child ->
            traverseNodes(child, ui, countFocusable)
        }
    }

    fun calculateMoves(source: String?, destination: String, destinationInGrid: Boolean): ArrayList<KeyCode> {
        LOGGER.info("Calculating Moves")

        val sourceNode = if (source.isNullOrBlank()) {
            currentFocus
        } else {
            val sourceRegex = toRegexSafe(source)
            nodeToLocationMap.entries.find { sourceRegex.containsMatchIn(it.key) }?.value
        }
        val destinationRegex = toRegexSafe(destination)
        val destinationNode = nodeToLocationMap.entries.find { destinationRegex.containsMatchIn(it.key) }?.value

        if (sourceNode == null) {
            throw RuntimeException("Source $source is not found or no tile focused on the grid")
        }
        if (destinationNode == null) {
            throw RuntimeException("Destination $destination is not found on the grid")
        }

        val verticalDistance = sourceNode.rowGridIndex?.let { destinationNode.rowGridIndex?.minus(it) }

        val horizontalDistance = if (destinationInGrid || verticalDistance!! != 0) {
            destinationNode.colGridIndex
        } else {
            sourceNode.colGridIndex?.let { destinationNode.colGridIndex?.minus(it) }
        }

        val moves = ArrayList<KeyCode>()
        if (verticalDistance != null) {
            repeat(abs(verticalDistance)) {
                moves.add(if (verticalDistance > 0) KeyCode.REMOTE_DOWN else KeyCode.REMOTE_UP)
            }
        }
        if (horizontalDistance != null) {
            repeat(abs(horizontalDistance)) {
                moves.add(if (horizontalDistance > 0) KeyCode.REMOTE_RIGHT else KeyCode.REMOTE_LEFT)
            }
        }

        LOGGER.info("Remote Moves from $source to $destination: $moves")
        return moves
    }

    /** Compile [text] as a case-insensitive regex; fall back to an escaped
     *  literal on any compile failure so a malformed user pattern (or an
     *  unexpected transient string from [resolveLocalizedQuery]) can never
     *  surface as an uncontextualized PatternSyntaxException. */
    private fun toRegexSafe(text: String): Regex = try {
        Regex(text, RegexOption.IGNORE_CASE)
    } catch (e: Exception) {
        LOGGER.warn("Falling back to literal match; \"$text\" is not a valid regex: ${e.message}")
        Regex(Regex.escape(text), RegexOption.IGNORE_CASE)
    }
}
