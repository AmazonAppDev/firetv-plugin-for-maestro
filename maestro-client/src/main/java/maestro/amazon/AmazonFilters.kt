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

import maestro.ElementFilter
import maestro.Filters

fun Filters.classNameMatches(regex: Regex): ElementFilter {
    return { nodes ->
        nodes.filter { node ->
            node.attributes["class"]?.let { value ->
                regex.matches(value) || regex.matches(value.substringAfterLast('.'))
            } ?: false
        }
    }
}

/**
 * Selects the sibling [relativeIndex] positions away from the first [anchorFilter] match,
 * in its parent's child order. Attribute-less nodes (the whitespace text that
 * AndroidDriver maps from raw XML) are not counted as siblings.
 */
fun Filters.siblingOf(anchorFilter: ElementFilter, relativeIndex: Int): ElementFilter {
    return { nodes ->
        val anchor = anchorFilter(nodes).firstOrNull()
        val parent = anchor?.let { nodes.firstOrNull { p -> p.children.any { it === anchor } } }
        val siblings = parent?.children.orEmpty().filter { it.attributes.isNotEmpty() }
        val anchorIndex = siblings.indexOfFirst { it === anchor }

        if (anchorIndex < 0) {
            emptyList()
        } else {
            listOfNotNull(siblings.getOrNull(anchorIndex + relativeIndex))
        }
    }
}
