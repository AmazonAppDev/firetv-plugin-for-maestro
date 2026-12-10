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
import java.lang.UnsupportedOperationException

data class YamlEvalScript(
    val script: String,
    val label: String? = null,
    val optional: Boolean = false,
){
    companion object {

        @JvmStatic
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        fun parse(script: Any): YamlEvalScript {
            val evalScript = when (script) {
                is String -> script
                is Map<*, *> -> {
                    val evaluatedScript = script.getOrDefault("script", "") as String
                    val label = script.getOrDefault("label", null) as String?
                    return YamlEvalScript(evaluatedScript, label)
                }
                is Int, is Long, is Char, is Boolean, is Float, is Double -> script.toString()
                else -> throw UnsupportedOperationException("Cannot deserialize evaluate script with data type ${script.javaClass}")
            }
            return YamlEvalScript(
                script = evalScript,
            )
        }
    }
}
