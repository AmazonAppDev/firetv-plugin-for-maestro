/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *  Modifications Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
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

enum class Platform(val description: String) {
    ANDROID("Android"),
    IOS("iOS"),
    WEB("Web"),
    VEGA("Vega");

    companion object {
        fun fromString(p: String): Platform {
            return entries.firstOrNull { it.description.equals(p, ignoreCase = true) }
                ?: throw IllegalArgumentException(
                    "Unknown platform: '$p'. Must be one of: ${entries.joinToString { it.description }}"
                )
        }
    }
}
