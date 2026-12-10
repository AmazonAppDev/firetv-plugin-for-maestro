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

package maestro.amazon.fireos

import maestro.Bounds
import maestro.MaestroException
import maestro.Point
import maestro.TreeNode
import maestro.UiElement.Companion.toUiElementOrNull
import maestro.amazon.AmazonKeyCode
import org.slf4j.LoggerFactory
import kotlin.math.abs

/**
 * Moves the Fire TV focus cursor onto the element at a screen point, with D-pad presses only.
 *
 * A Fire TV has no touch input. The touch events that `tapOn`, `doubleTapOn` and `longPressOn` inject on Android
 * reach the app, but Fire TV screens such as the launcher and Settings ignore them, so the command reports success
 * and nothing happens. On a TV the remote moves a focus cursor instead, so FireOSDriver turns a tap into "move focus
 * onto the element at the point, then press CENTER": what a person does with the remote, and what VegaDriver does
 * on a D-pad Vega TV.
 *
 * Each step reads the hierarchy once and takes everything from that read:
 *  - **cursor:** the innermost focused element, or the `selected` item of a list that keeps focus itself;
 *  - **target:** the smallest focusable element at the point, found again in every read by its labels, because a
 *    row can scroll under the cursor;
 *  - **arrived:** the cursor is the target, is inside it, or contains it;
 *  - **next press:** toward the target, the vertical axis first. When focus stops moving or comes back to where it
 *    was, the other axis is tried once.
 *
 * [press] must press the key and wait for the screen to settle; [readHierarchy] must return a settled hierarchy.
 */
class DpadFocusMover(
    private val readHierarchy: () -> TreeNode,
    private val press: (AmazonKeyCode) -> Unit,
    private val maxPressesPerAxis: Int = DEFAULT_MAX_PRESSES_PER_AXIS,
) {

    /**
     * Moves focus onto the element at [point] and returns once the cursor is on it.
     *
     * @throws MaestroException.AssertionFailure if nothing focusable is at [point], nothing on screen has focus,
     *   or focus can't be brought onto the element. A Maestro error, so `optional: true` turns it into a warning.
     */
    fun moveFocusTo(point: Point) {
        var root = readHierarchy()
        val original = targetAt(root, point) ?: throw failure(
            "no element that can take focus is at (${point.x}, ${point.y})",
            root,
            "Fire TV has no touch input, so a tap moves focus to the element with the D-pad and presses CENTER. " +
                "The element, or one that contains it, must be focusable.",
        )
        val identity = identityOf(original)
        // Found again by its labels when they are unique on screen; otherwise only by its position.
        val trackedByLabel = identity != null && root.aggregate().count { identityOf(it) == identity } == 1
        var target = original
        LOGGER.info(
            "Moving focus to ${describe(target)} for a tap at (${point.x}, ${point.y}), " +
                "found by ${if (trackedByLabel) "its labels" else "its position"}",
        )

        var verticalFirst = true
        var axisSwitched = false
        var pressesOnAxis = 0
        var rechecked = false
        var previous: Signature? = null
        val seen = mutableSetOf<Signature>()

        while (true) {
            val cursor = cursorIn(root) ?: throw failure(
                "nothing on screen has focus",
                root,
                "There is no focus cursor to move to ${describe(target)}. Press a D-pad key first so the screen " +
                    "takes focus, or use navigateTo.",
            )
            if (isArrived(cursor, target)) {
                LOGGER.info("Focus is on ${describe(cursor)}")
                return
            }

            val signature = signatureOf(cursor)
            val stuck = signature == previous
            if (stuck && !rechecked) {
                // Unchanged after a press: read once more before calling it stuck, in case the screen was settling.
                rechecked = true
                root = readHierarchy()
                target = relocate(root, original, target, point, trackedByLabel)
                continue
            }
            rechecked = false
            val looped = !stuck && signature in seen
            if (stuck || looped || pressesOnAxis >= maxPressesPerAxis) {
                if (axisSwitched) throw unreachable(target, root)
                axisSwitched = true
                verticalFirst = !verticalFirst
                pressesOnAxis = 0
                seen.clear()
                previous = null
                LOGGER.info("Focus stopped at ${describe(cursor)}; trying the other axis first")
            }
            seen += signature

            val direction = directionToward(boundsOf(cursor)!!, boundsOf(target)!!, verticalFirst)
                ?: throw unreachable(target, root)
            previous = signature
            press(direction)
            pressesOnAxis++

            root = readHierarchy()
            if (!trackedByLabel) {
                val cursorAfter = cursorIn(root)
                if (cursorAfter != null && boundsOf(cursorAfter) == signature.bounds && signatureOf(cursorAfter) != signature) {
                    // The cursor stayed put while what is under it changed: the row scrolled under the cursor.
                    throw scrolled(target, root)
                }
            }
            target = relocate(root, original, target, point, trackedByLabel)
        }
    }

    /**
     * The element at [point] that focus has to reach: the smallest focusable element there. When that is a list
     * that keeps focus itself and marks its current item `selected`, the target is the item at [point].
     */
    private fun targetAt(root: TreeNode, point: Point): TreeNode? {
        val hit = root.aggregate()
            .filter { isFocusable(it) && boundsOf(it)?.contains(point.x, point.y) == true }
            .minByOrNull { boundsOf(it)!!.area() }
            ?: return null
        if (!isCursorList(hit)) return hit
        return hit.children.firstOrNull { boundsOf(it)?.contains(point.x, point.y) == true } ?: hit
    }

    /**
     * The target in a newer read.
     *
     * By label: the element with the same labels, the nearest one to where it was. A Fire TV element can gain a
     * label when it takes focus (the launcher adds a description), so failing that, the nearest element of the same
     * class and id that still carries every label the target had. Never by position: in a list that scrolls under
     * the cursor, the element at the target's old position is its neighbour.
     *
     * By position: the element at [point], as long as it is still the [original] element: same class and id, and
     * mostly where it was. Anything else means the screen moved under the point and the element can't be told
     * apart from what took its place, so this fails rather than tap the wrong element.
     */
    private fun relocate(root: TreeNode, original: TreeNode, last: TreeNode, point: Point, trackedByLabel: Boolean): TreeNode {
        if (!trackedByLabel) return sameElementAt(root, original, point) ?: throw scrolled(original, root)
        val identity = identityOf(original)!!
        val lastCenter = boundsOf(last)!!.center()
        fun nearest(candidates: List<TreeNode>) = candidates.minByOrNull { node ->
            boundsOf(node)!!.center().let { abs(it.x - lastCenter.x) + abs(it.y - lastCenter.y) }
        }
        val onScreen = root.aggregate().filter { boundsOf(it) != null }
        return nearest(onScreen.filter { identityOf(it) == identity })
            ?: nearest(onScreen.filter { keepsLabels(it, identity) })
            ?: throw failure(
                "${describe(last)} left the screen while focus was moving to it",
                root,
                "The element was not found again after a D-pad press. Use navigateTo with a 'direction' to reach " +
                    "elements that scroll off screen.",
            )
    }

    /** [node] has the class and id of [identity] and still carries each of its labels, possibly within longer ones. */
    private fun keepsLabels(node: TreeNode, identity: Identity): Boolean {
        val now = identityOf(node) ?: return false
        if (now.className != identity.className || now.resourceId != identity.resourceId) return false
        val labelsNow = now.labels()
        return identity.labels().all { label -> labelsNow.any { it.contains(label) } }
    }

    /** The focusable element at [point] if it is [element] as it was: same class and id, overlapping it by half. */
    private fun sameElementAt(root: TreeNode, element: TreeNode, point: Point): TreeNode? {
        val now = targetAt(root, point) ?: return null
        val sameKind = listOf("class", "resource-id").all { now.attributes[it] == element.attributes[it] }
        return now.takeIf { sameKind && overlap(boundsOf(now)!!, boundsOf(element)!!) >= MIN_OVERLAP }
    }

    /**
     * The focus cursor: the innermost focused element. A list that keeps focus itself and marks its current item
     * `selected` has the cursor on that item instead.
     */
    private fun cursorIn(root: TreeNode): TreeNode? {
        val focused = root.aggregate().firstOrNull { node ->
            isFocused(node) && node.children.none { child -> child.aggregate().any(::isFocused) }
        } ?: return null
        if (!isCursorList(focused)) return focused
        return focused.children.firstOrNull { child -> child.aggregate().any { it.selected == true } } ?: focused
    }

    /** The cursor is the target, inside it, or contains it: CENTER then activates the target. */
    private fun isArrived(cursor: TreeNode, target: TreeNode): Boolean =
        cursor === target ||
            target.aggregate().any { it === cursor } ||
            cursor.aggregate().any { it === target }

    /**
     * Which way to press to bring focus from [from] toward [to]. D-pad focus can't move diagonally, so one axis is
     * resolved before the other ([verticalFirst] picks which). Two elements are on the same row when their centres
     * are less than half the target's height apart, so a container that encloses the target still reads as a
     * different row. Null when there is no direction left to press.
     */
    internal fun directionToward(from: Bounds, to: Bounds, verticalFirst: Boolean): AmazonKeyCode? {
        val fromCenter = from.center()
        val toCenter = to.center()
        val sameRow = abs(fromCenter.y - toCenter.y) < to.height / 2
        val sameColumn = from.x < to.x + to.width && to.x < from.x + from.width

        fun vertical() = when {
            toCenter.y > fromCenter.y -> AmazonKeyCode.REMOTE_DOWN
            toCenter.y < fromCenter.y -> AmazonKeyCode.REMOTE_UP
            else -> null
        }
        fun horizontal() = when {
            toCenter.x > fromCenter.x -> AmazonKeyCode.REMOTE_RIGHT
            toCenter.x < fromCenter.x -> AmazonKeyCode.REMOTE_LEFT
            else -> null
        }

        return if (verticalFirst) {
            if (!sameRow) vertical() ?: horizontal() else horizontal() ?: vertical()
        } else {
            if (!sameColumn) horizontal() ?: vertical() else vertical() ?: horizontal()
        }
    }

    private fun unreachable(target: TreeNode, root: TreeNode) = failure(
        "focus can't be brought onto ${describe(target)}",
        root,
        "Focus stopped moving, went round in a loop, or used up $maxPressesPerAxis presses, on both axes. The " +
            "element may not take focus from the D-pad. Use navigateTo with a text or id selector, then " +
            "pressKey: Remote Dpad Center.",
    )

    private fun scrolled(target: TreeNode, root: TreeNode) = failure(
        "${describe(target)} can't be followed while the screen scrolls",
        root,
        "The screen scrolled under the focus cursor, and the element has no label that is unique on screen to " +
            "find it again by. Use navigateTo with a text or id selector instead.",
    )

    private fun failure(what: String, root: TreeNode, debugMessage: String) =
        MaestroException.AssertionFailure("Cannot tap on Fire TV: $what", root, debugMessage)

    /** The labels that tell an element apart, including its descendants' (a tile's title is usually a child). */
    private data class Identity(
        val className: String,
        val resourceId: String,
        val text: String,
        val accessibilityText: String,
        val descendantLabels: List<String>,
    ) {
        fun labels() = (listOf(text, accessibilityText) + descendantLabels).filter { it.isNotEmpty() }
    }

    /** What the cursor is on: its labels and position. Unchanged after a press means focus didn't move. */
    private data class Signature(val identity: Identity?, val bounds: Bounds?)

    private fun identityOf(node: TreeNode): Identity? {
        val a = node.attributes
        val descendantLabels = node.children.flatMap { it.aggregate() }
            .flatMap { listOfNotNull(it.attributes["text"], it.attributes["accessibilityText"]) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val identity = Identity(
            className = a["class"].orEmpty(),
            resourceId = a["resource-id"].orEmpty().trim(),
            text = a["text"].orEmpty().trim(),
            accessibilityText = a["accessibilityText"].orEmpty().trim(),
            descendantLabels = descendantLabels,
        )
        val labelled = identity.resourceId.isNotEmpty() || identity.text.isNotEmpty() ||
            identity.accessibilityText.isNotEmpty() || descendantLabels.isNotEmpty()
        return identity.takeIf { labelled }
    }

    private fun signatureOf(node: TreeNode) = Signature(identityOf(node), boundsOf(node))

    /** The element's own label, else its first child label (a list row's title), else its id or class; and bounds. */
    private fun describe(node: TreeNode): String {
        fun TreeNode.label(vararg keys: String) =
            keys.firstNotNullOfOrNull { key -> attributes[key]?.takeIf { it.isNotBlank() } }
        val label = node.label("text", "accessibilityText")
            ?: node.aggregate().drop(1).firstNotNullOfOrNull { it.label("text", "accessibilityText") }
            ?: node.label("resource-id", "class")
            ?: ""
        return "\"${label.lineSequence().first()}\" ${node.attributes["bounds"].orEmpty()}"
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(DpadFocusMover::class.java)

        /** The same per-axis budget as navigateTo's `maxTries` default. */
        const val DEFAULT_MAX_PRESSES_PER_AXIS = 30

        /** How much of the smaller of two rectangles they must share to count as the same element in place. */
        private const val MIN_OVERLAP = 0.5

        private fun overlap(a: Bounds, b: Bounds): Double {
            val w = minOf(a.x + a.width, b.x + b.width) - maxOf(a.x, b.x)
            val h = minOf(a.y + a.height, b.y + b.height) - maxOf(a.y, b.y)
            if (w <= 0 || h <= 0) return 0.0
            return w.toDouble() * h / minOf(a.area(), b.area())
        }

        /** Bounds with a positive area; a node scrolled off screen can report an empty or inverted rectangle. */
        private fun boundsOf(node: TreeNode): Bounds? =
            node.toUiElementOrNull()?.bounds?.takeIf { it.width > 0 && it.height > 0 }

        private fun isFocused(node: TreeNode) = node.focused == true && boundsOf(node) != null

        private fun isFocusable(node: TreeNode) =
            (node.attributes["focusable"] == "true" || node.focused == true) && boundsOf(node) != null

        /**
         * A list that keeps focus itself and marks its current item with `selected` on a child, so the cursor is
         * one level down. Identified by layout: more than one child, one of which is or holds a `selected` node.
         */
        private fun isCursorList(node: TreeNode) =
            node.children.size > 1 && node.children.any { child -> child.aggregate().any { it.selected == true } }
    }
}
