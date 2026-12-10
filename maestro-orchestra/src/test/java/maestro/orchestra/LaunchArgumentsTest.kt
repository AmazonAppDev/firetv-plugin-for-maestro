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

package maestro.orchestra

import com.google.common.truth.Truth.assertThat
import maestro.MaestroException
import maestro.orchestra.filter.LaunchArguments.toSanitizedLaunchArguments
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LaunchArgumentsTest {

    @Test
    fun `sanitize the launchArguments without spaces`() {
        // given
        val launchArguments = listOf("isCartPresent", "cartValue=2", "cartColor = orange", "cartCategory= sales")

        // when
        val sanitizedLaunchArguments = launchArguments.toSanitizedLaunchArguments("com.example.appId")

        // then
        assertThat(sanitizedLaunchArguments).containsExactly(
            "isCartPresent",
            "cartValue=2",
            "cartColor=orange",
            "cartCategory=sales"
        )
    }

    @Test
    fun `raises an exception when there are more than 1 pair`() {
        // given
        val launchArguments = listOf("argumentA=argumentB=argumentAValue")

        // when, then
        assertThrows<MaestroException.UnableToLaunchApp> {
            launchArguments.toSanitizedLaunchArguments("com.example.appId")
        }
    }
}