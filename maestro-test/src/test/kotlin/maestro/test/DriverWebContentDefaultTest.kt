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

package maestro.test

import com.google.common.truth.Truth.assertThat
import maestro.amazon.webcontent.WebContentConfig
import maestro.test.drivers.FakeDriver
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The `Driver.configureWebContent` default, reached through a real driver that does not override it. */
class DriverWebContentDefaultTest {

    @Test
    fun `a driver without web content support ignores a removal and refuses a profile`() {
        val driver = FakeDriver()

        driver.configureWebContent(null)

        val error = assertThrows<UnsupportedOperationException> { driver.configureWebContent(WebContentConfig()) }
        assertThat(error.message).isEqualTo("Web content profiles are not supported on Fake Device")
    }
}
