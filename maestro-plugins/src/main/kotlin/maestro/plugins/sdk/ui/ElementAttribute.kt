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

/**
 * A hierarchy attribute a plugin can read off an element, paired with the key it is stored
 * under in `TreeNode.attributes`. This standardizes the attribute-name strings so plugins read
 * them via the enum — `node.attributes[ElementAttribute.SELECTED.attribute]` — instead of
 * hardcoding `"selected"`, `"text"`, and so on at every call site.
 *
 * Both boolean states and string-valued attributes live here. The distinction is in the value:
 * boolean states are `"true"`/`"false"` (or null when absent), string attributes are their text
 * (or null). Boolean states are also exposed as typed `TreeNode` fields (`node.selected`,
 * `node.focused`, …) — use whichever fits the call site.
 *
 * The set mirrors the attribute keys the drivers write into `TreeNode.attributes` (see
 * `AndroidDriver.mapHierarchy` and `VegaXmlParser`). `bounds` is included as [BOUNDS] for raw
 * access, though geometry is normally read through the `getBounds()` TreeNode extension, which
 * parses it into a `maestro.Bounds`. Fire TV and Vega normalize to the same keys, so this
 * resolves consistently across both — notably both map their accessibility label (Android
 * `content-desc`, Vega `description`) to `accessibilityText`, which is why [ACCESSIBILITY_TEXT]
 * (not `content-desc`) is the key here.
 */
enum class ElementAttribute(val attribute: String) {
    // Boolean states — value is "true"/"false", or absent.
    SELECTED("selected"),
    FOCUSED("focused"),
    FOCUSABLE("focusable"),
    CLICKABLE("clickable"),
    ENABLED("enabled"),
    CHECKED("checked"),
    SCROLLABLE("scrollable"),

    // String-valued attributes — value is arbitrary text, or absent.
    TEXT("text"),
    ACCESSIBILITY_TEXT("accessibilityText"),
    HINT_TEXT("hintText"),
    RESOURCE_ID("resource-id"),
    CLASS_NAME("class"),
    IMPORTANT_FOR_ACCESSIBILITY("important-for-accessibility"),
    ERROR("error"),

    // Geometry — raw "[x1,y1][x2,y2]" string. Prefer the getBounds() extension, which parses
    // this into a maestro.Bounds; this member is for raw-string access.
    BOUNDS("bounds"),
    ;

    companion object {
        /**
         * Case-insensitive lookup by attribute name, across all members. Returns null for an
         * unknown name rather than throwing.
         *
         * This resolves the attribute key only; it does not judge whether the attribute is
         * valid for a given use. A caller that needs a specific subset (e.g. a boolean state as
         * a navigation `targetState`) must enforce that itself — see `NavigateOnListPlugin`.
         */
        fun getByName(name: String): ElementAttribute? {
            val lowercase = name.lowercase()
            return entries.find { attr -> attr.attribute.lowercase() == lowercase }
        }
    }
}
