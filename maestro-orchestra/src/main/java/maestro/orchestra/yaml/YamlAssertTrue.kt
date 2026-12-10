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

package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator

data class YamlAssertTrue(
    val condition: String? = null,
    val label: String? = null,
    val optional: Boolean = false,
){
    companion object {

        @JvmStatic
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        fun parse(condition: Any): YamlAssertTrue {
            val evaluatedCondition = when (condition) {
                is String -> condition
                is Int, is Long, is Char, is Boolean, is Float, is Double -> condition.toString()
                is Map<*, *> -> {
                    val evaluatedCondition = condition.getOrDefault("condition", "") as String
                    val label = condition.getOrDefault("label", null) as String?
                    val optional = condition.getOrDefault("optional", false) as Boolean
                    return YamlAssertTrue(evaluatedCondition, label, optional)
                }
                else -> throw UnsupportedOperationException("Cannot deserialize assert true with data type ${condition.javaClass}")
            }
            return YamlAssertTrue(
                condition = evaluatedCondition,
            )
        }
    }
}
