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

package hierarchy

import com.fasterxml.jackson.annotation.JsonProperty

data class AXFrame(
    @JsonProperty("X") val x: Float,
    @JsonProperty("Y") val y: Float,
    @JsonProperty("Width") val width: Float,
    @JsonProperty("Height") val height: Float,
) {
    val left = x
    val right = x + width
    val top = y
    val bottom = y + height
    val boundsString = "[${left.toInt()},${top.toInt()}][${right.toInt()},${bottom.toInt()}]"
}

data class ViewHierarchy(
    val axElement: AXElement,
    val depth: Int
)

data class AXElement(
    val label: String,
    val elementType: Int,
    val identifier: String,
    val horizontalSizeClass: Int,
    val windowContextID: Long,
    val verticalSizeClass: Int,
    val selected: Boolean,
    val displayID: Int,
    val hasFocus: Boolean,
    val placeholderValue: String?,
    val value: String?,
    val frame: AXFrame,
    val enabled: Boolean,
    val title: String?,
    val children: ArrayList<AXElement>,
)
