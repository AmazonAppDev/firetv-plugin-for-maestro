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

import com.google.common.truth.Truth.assertThat
import maestro.android.AndroidLaunchArguments.toAndroidLaunchArguments
import maestro_android.MaestroAndroid
import org.junit.jupiter.api.Test

class AndroidLaunchArgumentsTest {

    @Test
    fun `it correctly parses to android launch arguments`() {
        // given
        val arguments = mapOf<String, Any>(
            "isMaestro" to true,
            "cartValue" to 4,
            "cartValueDouble" to 4.4,
            "cartColor" to "Hello this is cart value which is orange",
            "cartTimeStamp" to 1683113805263,
            "cartZeroValue" to 0
        )

        // when
        val launchArguments = arguments.toAndroidLaunchArguments()

        // then
        assertThat(launchArguments).isEqualTo(
            listOf(
                provideArgumentValue("isMaestro", "true", Boolean::class.java.name),
                provideArgumentValue("cartValue", "4", Int::class.java.name),
                provideArgumentValue("cartValueDouble", "4.4", Double::class.java.name),
                provideArgumentValue("cartColor", "Hello this is cart value which is orange", String::class.java.name),
                provideArgumentValue("cartTimeStamp", "1683113805263", Long::class.java.name),
                provideArgumentValue("cartZeroValue", "0", Int::class.java.name)
            )
        )
    }

    private fun provideArgumentValue(key: String, value: String, type: String): MaestroAndroid.ArgumentValue {
        return MaestroAndroid.ArgumentValue.newBuilder()
            .setKey(key)
            .setValue(value)
            .setType(type)
            .build()
    }
}