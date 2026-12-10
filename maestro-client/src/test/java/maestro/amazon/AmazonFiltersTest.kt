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

package maestro.amazon

import com.google.common.truth.Truth.assertThat
import maestro.Filters
import maestro.TreeNode
import org.junit.jupiter.api.Test

class AmazonFiltersTest {

    @Test
    fun `siblingOf returns the next sibling for a positive relativeIndex`() {
        val (root, children) = row("Search", "Home", "Movies")

        val result = Filters.siblingOf(Filters.textMatches("Home".toRegex()), 1)(root.aggregate())

        assertThat(result).containsExactly(children[2])
    }

    @Test
    fun `siblingOf returns the previous sibling for a negative relativeIndex`() {
        val (root, children) = row("Search", "Home", "Movies")

        val result = Filters.siblingOf(Filters.textMatches("Home".toRegex()), -1)(root.aggregate())

        assertThat(result).containsExactly(children[0])
    }

    @Test
    fun `siblingOf returns empty when relativeIndex is out of range`() {
        val (root, _) = row("Search", "Home", "Movies")

        val result = Filters.siblingOf(Filters.textMatches("Home".toRegex()), 5)(root.aggregate())

        assertThat(result).isEmpty()
    }

    @Test
    fun `siblingOf returns empty when the anchor is not found`() {
        val (root, _) = row("Search", "Home", "Movies")

        val result = Filters.siblingOf(Filters.textMatches("Live".toRegex()), 1)(root.aggregate())

        assertThat(result).isEmpty()
    }

    @Test
    fun `siblingOf returns empty when the anchor is the root`() {
        val (root, _) = row("Search", "Home")

        val result = Filters.siblingOf(Filters.idMatches("row".toRegex()), 1)(root.aggregate())

        assertThat(result).isEmpty()
    }

    @Test
    fun `siblingOf skips attribute-less nodes between siblings`() {
        val home = element("Home")
        val movies = element("Movies")
        val root = TreeNode(
            attributes = mutableMapOf("resource-id" to "row"),
            children = listOf(TreeNode(), home, TreeNode(), movies, TreeNode()),
        )

        val nodes = root.aggregate()

        assertThat(Filters.siblingOf(Filters.textMatches("Home".toRegex()), 1)(nodes)).containsExactly(movies)
        assertThat(Filters.siblingOf(Filters.textMatches("Movies".toRegex()), -1)(nodes)).containsExactly(home)
    }

    @Test
    fun `siblingOf resolves look-alike siblings by position`() {
        val (root, children) = row("Home", "Tile", "Tile")

        val result = Filters.siblingOf(Filters.textMatches("Home".toRegex()), 2)(root.aggregate())

        assertThat(result.single()).isSameInstanceAs(children[2])
    }

    // classNameMatches

    @Test
    fun `classNameMatches returns elements whose class equals the pattern`() {
        val nodes = listOf(
            TreeNode(attributes = mutableMapOf("class" to "button", "text" to "Search")),
            TreeNode(attributes = mutableMapOf("class" to "text", "text" to "Search")),
        )

        val result = Filters.classNameMatches("button".toRegex())(nodes)

        assertThat(result).hasSize(1)
        assertThat(result.single().attributes["class"]).isEqualTo("button")
    }

    @Test
    fun `classNameMatches is case-insensitive`() {
        val node = TreeNode(attributes = mutableMapOf("class" to "Button"))

        val result = Filters.classNameMatches("button".toRegex(RegexOption.IGNORE_CASE))(listOf(node))

        assertThat(result).containsExactly(node)
    }

    @Test
    fun `classNameMatches matches Android class via short suffix`() {
        val node = TreeNode(attributes = mutableMapOf("class" to "android.widget.Button"))

        val result = Filters.classNameMatches("Button".toRegex(RegexOption.IGNORE_CASE))(listOf(node))

        assertThat(result).containsExactly(node)
    }

    @Test
    fun `classNameMatches excludes elements with no class attribute`() {
        val node = TreeNode(attributes = mutableMapOf("text" to "Search"))

        val result = Filters.classNameMatches("button".toRegex())(listOf(node))

        assertThat(result).isEmpty()
    }

    @Test
    fun `classNameMatches excludes elements whose class does not match`() {
        val node = TreeNode(attributes = mutableMapOf("class" to "text", "text" to "Search"))

        val result = Filters.classNameMatches("button".toRegex())(listOf(node))

        assertThat(result).isEmpty()
    }

    @Test
    fun `classNameMatches supports regex patterns`() {
        val nodes = listOf(
            TreeNode(attributes = mutableMapOf("class" to "menuitem")),
            TreeNode(attributes = mutableMapOf("class" to "menu")),
            TreeNode(attributes = mutableMapOf("class" to "button")),
        )

        val result = Filters.classNameMatches("menu.*".toRegex())(nodes)

        assertThat(result).hasSize(2)
    }

    private fun row(vararg texts: String): Pair<TreeNode, List<TreeNode>> {
        val children = texts.map { element(it) }
        return TreeNode(attributes = mutableMapOf("resource-id" to "row"), children = children) to children
    }

    private fun element(text: String) = TreeNode(attributes = mutableMapOf("text" to text))
}
