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
import org.junit.jupiter.api.Test

class ElementAttributeTest {

    @Test
    fun `each member maps to its hierarchy attribute key`() {
        // Boolean states
        assertThat(ElementAttribute.SELECTED.attribute).isEqualTo("selected")
        assertThat(ElementAttribute.FOCUSED.attribute).isEqualTo("focused")
        assertThat(ElementAttribute.FOCUSABLE.attribute).isEqualTo("focusable")
        assertThat(ElementAttribute.CLICKABLE.attribute).isEqualTo("clickable")
        assertThat(ElementAttribute.ENABLED.attribute).isEqualTo("enabled")
        assertThat(ElementAttribute.CHECKED.attribute).isEqualTo("checked")
        assertThat(ElementAttribute.SCROLLABLE.attribute).isEqualTo("scrollable")
        // String-valued attributes
        assertThat(ElementAttribute.TEXT.attribute).isEqualTo("text")
        assertThat(ElementAttribute.ACCESSIBILITY_TEXT.attribute).isEqualTo("accessibilityText")
        assertThat(ElementAttribute.HINT_TEXT.attribute).isEqualTo("hintText")
        assertThat(ElementAttribute.RESOURCE_ID.attribute).isEqualTo("resource-id")
        assertThat(ElementAttribute.CLASS_NAME.attribute).isEqualTo("class")
        assertThat(ElementAttribute.IMPORTANT_FOR_ACCESSIBILITY.attribute).isEqualTo("important-for-accessibility")
        assertThat(ElementAttribute.ERROR.attribute).isEqualTo("error")
        // Geometry
        assertThat(ElementAttribute.BOUNDS.attribute).isEqualTo("bounds")
    }

    @Test
    fun `getByName resolves any member, case-insensitively`() {
        assertThat(ElementAttribute.getByName("selected")).isEqualTo(ElementAttribute.SELECTED)
        assertThat(ElementAttribute.getByName("FOCUSED")).isEqualTo(ElementAttribute.FOCUSED)
        assertThat(ElementAttribute.getByName("ChEcKeD")).isEqualTo(ElementAttribute.CHECKED)
        assertThat(ElementAttribute.getByName("text")).isEqualTo(ElementAttribute.TEXT)
        // Mixed-case keys resolve regardless of input casing.
        assertThat(ElementAttribute.getByName("accessibilitytext")).isEqualTo(ElementAttribute.ACCESSIBILITY_TEXT)
        assertThat(ElementAttribute.getByName("accessibilityText")).isEqualTo(ElementAttribute.ACCESSIBILITY_TEXT)
    }

    @Test
    fun `getByName returns null for an unknown or empty name`() {
        assertThat(ElementAttribute.getByName("highlighted")).isNull()
        assertThat(ElementAttribute.getByName("")).isNull()
    }
}
