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

package maestro.orchestra.filter

import maestro.MaestroException

object LaunchArguments {

    private const val MAX_LAUNCH_ARGUMENT_PAIRS_ALLOWED = 1

    fun List<String>?.toSanitizedLaunchArguments(appId: String): List<String> {
        if (isNullOrEmpty()) return emptyList()

        return map {
            val allowedPairs = it.filter { char -> char == '=' }.length

            val message = "Unable to launch app $appId, launch arguments can either have one key/value " +
                "pair or a boolean key. Look documentation for more details."
            if (allowedPairs > MAX_LAUNCH_ARGUMENT_PAIRS_ALLOWED) throw MaestroException.UnableToLaunchApp(message)

            return@map if (it.contains("=")) {
                it.split("=").joinToString(separator = "=") { param -> param.trim() }
            } else {
                it
            }
        }
    }
}