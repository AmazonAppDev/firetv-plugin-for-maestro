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

package maestro.js

object Js {

    val initScript = """
        function json(text) {
            return JSON.parse(text)
        }
        
        function relativePoint(x, y) {
            var xPercent = Math.ceil(x * 100) + '%'
            var yPercent = Math.ceil(y * 100) + '%'
            
            return xPercent + ',' + yPercent
        }
        
        const output = {}
        const maestro = {
            copiedText: '',
            platform: 'unknown'
        }
    """.trimIndent()

    fun initScriptWithPlatform(platform: String): String {
        return initScript.replace("platform: 'unknown'", "platform: '$platform'")
    }

    fun sanitizeJs(text: String): String {
        return text
            .replace("\n", "")
            .replace("'", "\\'")
    }

}