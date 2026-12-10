/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class FiltersTest {

    @Test
    fun `index returns element at positive position`() {
        val nodes = sampleNodes()

        val result = Filters.index(1)(nodes)

        assertThat(result).containsExactly(nodes[1])
    }

    @Test
    fun `index supports negative values`() {
        val nodes = sampleNodes()

        val result = Filters.index(-1)(nodes)

        assertThat(result).containsExactly(nodes.last())
    }

    @Test
    fun `index supports negative value matching collection size`() {
        val nodes = sampleNodes()

        val result = Filters.index(-nodes.size)(nodes)

        assertThat(result).containsExactly(nodes.first())
    }

    @Test
    fun `index returns empty when negative value exceeds bounds`() {
        val nodes = sampleNodes()

        val result = Filters.index(-4)(nodes)

        assertThat(result).isEmpty()
    }

    private fun sampleNodes(): List<TreeNode> {
        return listOf(
            node(bounds(0, 0)),
            node(bounds(10, 10)),
            node(bounds(20, 20)),
        )
    }

    private fun node(bounds: String): TreeNode {
        return TreeNode(attributes = mutableMapOf("bounds" to bounds))
    }

    private fun bounds(x: Int, y: Int): String {
        val size = 5
        return "[${x},${y}][${x + size},${y + size}]"
    }
}
