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

import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject

class JsScope(
    private val root: Boolean,
) : ScriptableObject() {

    override fun get(name: String?, start: Scriptable?): Any? {
        if (!root) {
            return super.get(name, start)
        }

        val original = super.get(name, start)

        if (original == NOT_FOUND) {
            return null
        }

        return original
    }

    override fun get(index: Int, start: Scriptable?): Any? {
        if (!root) {
            return super.get(index, start)
        }

        val original = super.get(index, start)

        if (original == NOT_FOUND) {
            return null
        }

        return original
    }

    override fun get(key: Any?): Any? {
        if (!root) {
            return super.get(key)
        }

        val original = super.get(key)

        if (original == NOT_FOUND) {
            return null
        }

        return original
    }

    override fun getClassName(): String {
        return "JsScope"
    }

}