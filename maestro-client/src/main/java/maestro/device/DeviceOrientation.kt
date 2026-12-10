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

package maestro.device

enum class DeviceOrientation {
    PORTRAIT,
    LANDSCAPE_LEFT,
    LANDSCAPE_RIGHT,
    UPSIDE_DOWN;

    // Return the camelCase representation of the enum name, for example "landscapeLeft"
    val camelCaseName: String
        get() = name.split("_")
            .mapIndexed { index, part ->
                if (index == 0) part.lowercase()
                else part.lowercase().capitalize()
            }
            .joinToString("")

    companion object {
        // Support lookup of enum value by name, ignoring underscores and case. This allow inputs like
        // "LANDSCAPE_LEFT" or "landscapeLeft" to both be matched to the LANDSCAPE_LEFT enum value.
        fun getByName(name: String): DeviceOrientation? {
            return values().find {
                comparableName(it.name) == comparableName(name)
            }
        }

        private fun comparableName(name: String): String {
            return name.lowercase().replace("_", "")
        }
    }
}
