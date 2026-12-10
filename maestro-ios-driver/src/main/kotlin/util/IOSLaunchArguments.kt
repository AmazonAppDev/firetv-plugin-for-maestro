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

package util

object IOSLaunchArguments {

    fun Map<String, Any>.toIOSLaunchArguments(): List<String> {
        if (isEmpty()) return emptyList()

        val iOSLaunchArgumentsMap = mutableMapOf<String, Any>()
        forEach { (key, value) ->
            if (value is Boolean) {
                iOSLaunchArgumentsMap[key] = value
            } else {
                if (!key.startsWith("-")) {
                    iOSLaunchArgumentsMap["-$key"] = value
                } else {
                    iOSLaunchArgumentsMap[key] = value
                }
            }
        }
        return iOSLaunchArgumentsMap.toList().flatMap { listOf(it.first, it.second.toString()) }
    }
}