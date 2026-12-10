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

package maestro.android

import maestro_android.MaestroAndroid

object AndroidLaunchArguments {

    fun Map<String, Any>.toAndroidLaunchArguments(): List<MaestroAndroid.ArgumentValue> {
        return toList().map {
            when (val value = it.second) {
                is Boolean -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(Boolean::class.java.name)
                    .build()
                is Int -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(Int::class.java.name)
                    .build()
                is Double -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(Double::class.java.name)
                    .build()
                is Long -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(Long::class.java.name)
                    .build()
                is String -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(String::class.java.name)
                    .build()
                else -> MaestroAndroid.ArgumentValue.newBuilder()
                    .setKey(it.first)
                    .setValue(value.toString())
                    .setType(String::class.java.name)
                    .build()
            }
        }
    }
}