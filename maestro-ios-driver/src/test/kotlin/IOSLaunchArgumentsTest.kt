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

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import util.IOSLaunchArguments.toIOSLaunchArguments

class IOSLaunchArgumentsTest {

    @Test
    fun `boolean params with one key are not touched`() {
        // given
        val launchArguments = mapOf("isCartScreen" to true)

        // when
        val iOSLaunchArguments = launchArguments.toIOSLaunchArguments()

        // then
        assertThat(iOSLaunchArguments).isEqualTo(listOf("isCartScreen", "true"))
    }

    @Test
    fun `key-value pair without prefixed '-' sign are transformed`() {
        // given
        val launchArguments = mapOf<String, Any>(
            "isCartScreen" to false,
            "cartValue" to 3
        )

        // when
        val iOSLaunchArguments = launchArguments.toIOSLaunchArguments()

        // then
        assertThat(iOSLaunchArguments).isEqualTo(listOf("isCartScreen", "false", "-cartValue", "3"))
    }

    @Test
    fun `key-value pair with prefixed '-' sign are not changed`() {
        // given
        val launchArguments = mapOf<String, Any>(
            "isCartScreen" to false,
            "cartValue" to 3,
            "-cartColor" to "Orange"
        )

        // when
        val iOSLaunchArguments = launchArguments.toIOSLaunchArguments()

        // then
        assertThat(iOSLaunchArguments).isEqualTo(
            listOf("isCartScreen", "false", "-cartValue", "3", "-cartColor", "Orange")
        )
    }

    @Test
    fun `url arguments are passed correctly`() {
        // given
        val launchArguments = mapOf<String, Any>(
            "-url" to "http://example.com"
        )

        // when
        val iOSLaunchArguments = launchArguments.toIOSLaunchArguments()

        // then
        assertThat(iOSLaunchArguments).isEqualTo(
            listOf("-url", "http://example.com")
        )
    }
}