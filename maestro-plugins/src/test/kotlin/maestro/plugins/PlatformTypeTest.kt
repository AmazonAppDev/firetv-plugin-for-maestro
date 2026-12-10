/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package maestro.plugins

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import maestro.Driver
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PlatformTypeTest {

    @Test
    fun `resolve returns ANDROID for AndroidDriver`() {
        val result = PlatformType.resolve(AndroidDriver())
        assertThat(result).isEqualTo(PlatformType.ANDROID)
    }

    @Test
    fun `resolve returns ANDROID for FireOSDriver`() {
        val result = PlatformType.resolve(FireOSDriver())
        assertThat(result).isEqualTo(PlatformType.ANDROID)
    }

    @Test
    fun `resolve returns VEGA for VegaDriver`() {
        val result = PlatformType.resolve(VegaDriver())
        assertThat(result).isEqualTo(PlatformType.VEGA)
    }

    @Test
    fun `resolve throws for unknown driver`() {
        val unknownDriver = UnknownDriver()
        val exception = assertThrows<UnsupportedOperationException> {
            PlatformType.resolve(unknownDriver)
        }
        assertThat(exception.message).contains("Unsupported platform")
        assertThat(exception.message).contains("UnknownDriver")
    }
}
