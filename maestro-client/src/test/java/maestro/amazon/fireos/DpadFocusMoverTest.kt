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

import com.google.common.truth.Truth.assertThat
import maestro.MaestroException
import maestro.Point
import maestro.TreeNode
import maestro.amazon.AmazonKeyCode
import maestro.amazon.AmazonKeyCode.REMOTE_DOWN
import maestro.amazon.AmazonKeyCode.REMOTE_LEFT
import maestro.amazon.AmazonKeyCode.REMOTE_RIGHT
import maestro.amazon.AmazonKeyCode.REMOTE_UP
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class DpadFocusMoverTest {

    // ==================== Grid: focus moves, nothing scrolls ====================

    @Test
    fun `no key is pressed when focus is already on the element`() {
        val tv = GridTv(rows = 2, columns = 3, focusRow = 1, focusColumn = 2)

        tv.mover().moveFocusTo(tv.centerOf(1, 2))

        assertThat(tv.pressed).isEmpty()
    }

    @Test
    fun `moves down to the row, then across to the element`() {
        val tv = GridTv(rows = 2, columns = 3, focusRow = 0, focusColumn = 0)

        tv.mover().moveFocusTo(tv.centerOf(1, 2))

        assertThat(tv.pressed).containsExactly(REMOTE_DOWN, REMOTE_RIGHT, REMOTE_RIGHT).inOrder()
        assertThat(tv.focus).isEqualTo(1 to 2)
    }

    @Test
    fun `moves up and left`() {
        val tv = GridTv(rows = 3, columns = 3, focusRow = 2, focusColumn = 2)

        tv.mover().moveFocusTo(tv.centerOf(0, 0))

        assertThat(tv.pressed).containsExactly(REMOTE_UP, REMOTE_UP, REMOTE_LEFT, REMOTE_LEFT).inOrder()
    }

    @Test
    fun `a point on a tile's label targets the tile`() {
        val tv = GridTv(rows = 1, columns = 3, focusRow = 0, focusColumn = 0)
        // The label sits in the tile's lower half; the tile is the focusable element.
        val onLabel = Point(tv.centerOf(0, 2).x, tv.centerOf(0, 2).y + 30)

        tv.mover().moveFocusTo(onLabel)

        assertThat(tv.focus).isEqualTo(0 to 2)
    }

    @Test
    fun `a blocked axis is left for the other one`() {
        // Row 1 has only column 0, so DOWN from column 2 does nothing; the walk has to go LEFT first.
        val tv = GridTv(rows = 2, columns = 3, focusRow = 0, focusColumn = 2, missing = setOf(1 to 1, 1 to 2))

        tv.mover().moveFocusTo(tv.centerOf(1, 0))

        assertThat(tv.focus).isEqualTo(1 to 0)
        assertThat(tv.pressed.last()).isEqualTo(REMOTE_DOWN)
    }

    @Test
    fun `fails when focus can't reach the element`() {
        val tv = GridTv(rows = 1, columns = 3, focusRow = 0, focusColumn = 0, frozen = true)

        val error = assertThrows<MaestroException.AssertionFailure> { tv.mover().moveFocusTo(tv.centerOf(0, 2)) }

        assertThat(error.message).contains("focus can't be brought onto")
        assertThat(tv.pressed.size).isAtMost(3)
    }

    @Test
    fun `fails when nothing focusable is at the point`() {
        val tv = GridTv(rows = 1, columns = 2, focusRow = 0, focusColumn = 0)

        val error = assertThrows<MaestroException.AssertionFailure> { tv.mover().moveFocusTo(Point(1900, 1000)) }

        assertThat(error.message).contains("no element that can take focus is at (1900, 1000)")
        assertThat(tv.pressed).isEmpty()
    }

    @Test
    fun `fails when nothing has focus`() {
        val tv = GridTv(rows = 1, columns = 2, focusRow = -1, focusColumn = -1)

        val error = assertThrows<MaestroException.AssertionFailure> { tv.mover().moveFocusTo(tv.centerOf(0, 1)) }

        assertThat(error.message).contains("nothing on screen has focus")
    }

    // ==================== A row that scrolls under a fixed cursor ====================

    @Test
    fun `follows a labelled tile as the row scrolls toward the cursor`() {
        val tv = ScrollingRowTv(labels = listOf("A", "B", "C", "D", "E"))

        tv.mover().moveFocusTo(tv.centerOfSlot(2)) // "C"

        assertThat(tv.pressed).containsExactly(REMOTE_RIGHT, REMOTE_RIGHT).inOrder()
        assertThat(tv.focusedLabel).isEqualTo("C")
    }

    @Test
    fun `follows a tile that gains a label when focused, and stops on it rather than its neighbour`() {
        // As on the Fire TV launcher: the focused tile's label grows ("C" becomes "C, focused"), so the target's
        // labels no longer match exactly at arrival, and the tile at its old position is the next one along.
        val tv = ScrollingRowTv(labels = listOf("A", "B", "C", "D", "E"), focusedSuffix = ", focused")

        tv.mover().moveFocusTo(tv.centerOfSlot(2)) // "C"

        assertThat(tv.pressed).containsExactly(REMOTE_RIGHT, REMOTE_RIGHT).inOrder()
        assertThat(tv.focusedLabel).isEqualTo("C")
    }

    @Test
    fun `stops after one press when an unlabelled tile scrolls, as on the Fire TV launcher`() {
        // The launcher's tiles carry a label only while focused, so the target can't be found again by label.
        val tv = ScrollingRowTv(labels = listOf("A", "B", "C", "D", "E"), labelOnlyWhenFocused = true)

        val error = assertThrows<MaestroException.AssertionFailure> { tv.mover().moveFocusTo(tv.centerOfSlot(2)) }

        assertThat(error.message).contains("can't be followed while the screen scrolls")
        assertThat(tv.pressed).containsExactly(REMOTE_RIGHT)
    }

    @Test
    fun `fails without arriving when identical tiles scroll`() {
        val tv = ScrollingRowTv(labels = listOf(null, null, null, null, null))

        assertThrows<MaestroException.AssertionFailure> { tv.mover().moveFocusTo(tv.centerOfSlot(2)) }

        assertThat(tv.pressed.size).isAtMost(3)
    }

    // ==================== A list that keeps focus and marks its item selected ====================

    @Test
    fun `in a list that keeps focus, moves the selection to the item`() {
        val tv = SelectionListTv(items = 4, selected = 0)

        tv.mover().moveFocusTo(tv.centerOf(3))

        assertThat(tv.pressed).containsExactly(REMOTE_DOWN, REMOTE_DOWN, REMOTE_DOWN).inOrder()
        assertThat(tv.selected).isEqualTo(3)
    }

    // ==================== Fakes ====================

    private abstract class FakeTv {
        val pressed = mutableListOf<AmazonKeyCode>()
        abstract fun tree(): TreeNode
        abstract fun onPress(key: AmazonKeyCode)
        fun mover() = DpadFocusMover(readHierarchy = ::tree, press = { pressed += it; onPress(it) })
    }

    /** Tiles of 300x200 in a grid; D-pad keys move focus one tile, and nowhere when there is no tile there. */
    private class GridTv(
        val rows: Int,
        val columns: Int,
        focusRow: Int,
        focusColumn: Int,
        val missing: Set<Pair<Int, Int>> = emptySet(),
        val frozen: Boolean = false,
    ) : FakeTv() {
        var focus = focusRow to focusColumn

        fun centerOf(row: Int, column: Int) = Point(100 + column * 320 + 150, 100 + row * 220 + 100)

        override fun tree() = node(
            children = (0 until rows).flatMap { r ->
                (0 until columns).filter { c -> (r to c) !in missing }.map { c ->
                    val x = 100 + c * 320
                    val y = 100 + r * 220
                    node(
                        bounds = listOf(x, y, x + 300, y + 200),
                        focusable = true,
                        focused = focus == (r to c),
                        children = listOf(node(text = "Tile $r-$c", bounds = listOf(x + 20, y + 120, x + 280, y + 180))),
                    )
                }
            },
        )

        override fun onPress(key: AmazonKeyCode) {
            if (frozen) return
            val (r, c) = focus
            val next = when (key) {
                REMOTE_UP -> r - 1 to c
                REMOTE_DOWN -> r + 1 to c
                REMOTE_LEFT -> r to c - 1
                REMOTE_RIGHT -> r to c + 1
                else -> r to c
            }
            if (next.first in 0 until rows && next.second in 0 until columns && next !in missing) focus = next
        }
    }

    /** Three visible slots; the cursor stays on the first slot and RIGHT scrolls the row by one tile. */
    private class ScrollingRowTv(
        val labels: List<String?>,
        val labelOnlyWhenFocused: Boolean = false,
        val focusedSuffix: String = "",
    ) : FakeTv() {
        private var offset = 0
        val focusedLabel get() = labels[offset]

        fun centerOfSlot(slot: Int) = Point(100 + slot * 320 + 150, 300)

        override fun tree() = node(
            children = (0 until 3).filter { offset + it < labels.size }.map { slot ->
                val x = 100 + slot * 320
                node(
                    bounds = listOf(x, 200, x + 300, 400),
                    focusable = true,
                    focused = slot == 0,
                    id = "TileTestTag",
                    text = labels[offset + slot]
                        ?.takeIf { slot == 0 || !labelOnlyWhenFocused }
                        ?.let { if (slot == 0) it + focusedSuffix else it },
                )
            },
        )

        override fun onPress(key: AmazonKeyCode) {
            if (key == REMOTE_RIGHT && offset < labels.size - 1) offset++
            if (key == REMOTE_LEFT && offset > 0) offset--
        }
    }

    /** A focused list whose rows are not focusable; UP/DOWN move the `selected` row. */
    private class SelectionListTv(val items: Int, var selected: Int) : FakeTv() {
        fun centerOf(item: Int) = Point(400, 100 + item * 100 + 50)

        override fun tree() = node(
            children = listOf(
                node(
                    bounds = listOf(100, 100, 700, 100 + items * 100),
                    focusable = true,
                    focused = true,
                    children = (0 until items).map { i ->
                        node(text = "Item $i", bounds = listOf(100, 100 + i * 100, 700, 200 + i * 100), selected = i == selected)
                    },
                ),
            ),
        )

        override fun onPress(key: AmazonKeyCode) {
            if (key == REMOTE_DOWN && selected < items - 1) selected++
            if (key == REMOTE_UP && selected > 0) selected--
        }
    }

    private companion object {
        fun node(
            bounds: List<Int> = listOf(0, 0, 1920, 1080),
            text: String? = null,
            id: String? = null,
            focusable: Boolean = false,
            focused: Boolean = false,
            selected: Boolean = false,
            children: List<TreeNode> = emptyList(),
        ) = TreeNode(
            attributes = mutableMapOf(
                "bounds" to "[${bounds[0]},${bounds[1]}][${bounds[2]},${bounds[3]}]",
                "class" to "android.view.View",
                "focusable" to focusable.toString(),
            ).apply {
                text?.let { put("text", it) }
                id?.let { put("resource-id", it) }
            },
            children = children,
            focused = focused,
            selected = selected,
        )
    }
}
