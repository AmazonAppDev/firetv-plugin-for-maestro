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

import com.google.common.truth.Truth.assertThat
import maestro.Bounds
import maestro.TreeNode
import org.junit.jupiter.api.Test

/**
 * Tests for the [getBounds] TreeNode extension (parsing the `"[x1,y1][x2,y2]"` corner form).
 * getBounds lives in maestro-plugin-sdk (TreeNodeExtensions.kt), not on the OSS TreeNode class.
 */
class TreeNodeBoundsTest {

    private fun nodeWithBounds(bounds: String) =
        TreeNode(attributes = mutableMapOf("bounds" to bounds))

    @Test
    fun `parses the bracketed corner form into an origin plus extent`() {
        assertThat(nodeWithBounds("[10,20][110,70]").getBounds()).isEqualTo(Bounds(10, 20, 100, 50))
    }

    @Test
    fun `accepts negative origins, which an element scrolled off the edge reports`() {
        assertThat(nodeWithBounds("[-40,-10][60,90]").getBounds()).isEqualTo(Bounds(-40, -10, 100, 100))
    }

    @Test
    fun `tolerates surrounding whitespace`() {
        assertThat(nodeWithBounds("  [0,0][10,10] ").getBounds()).isEqualTo(Bounds(0, 0, 10, 10))
    }

    @Test
    fun `returns null rather than throwing on malformed input`() {
        assertThat(nodeWithBounds("").getBounds()).isNull()
        assertThat(nodeWithBounds("   ").getBounds()).isNull()
        assertThat(nodeWithBounds("10,20,110,70").getBounds()).isNull()
        assertThat(nodeWithBounds("[10,20]").getBounds()).isNull()
        assertThat(nodeWithBounds("[a,b][c,d]").getBounds()).isNull()
        assertThat(nodeWithBounds("not-bounds").getBounds()).isNull()
    }

    @Test
    fun `rejects trailing junk instead of parsing the prefix`() {
        assertThat(nodeWithBounds("[0,0][10,10][20,20]").getBounds()).isNull()
    }

    @Test
    fun `getBounds returns null when the attribute is absent`() {
        assertThat(TreeNode().getBounds()).isNull()
    }
}
