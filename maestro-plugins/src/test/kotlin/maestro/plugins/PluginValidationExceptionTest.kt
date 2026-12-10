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
import org.junit.jupiter.api.Test

class PluginValidationExceptionTest {

    @Test
    fun `message contains command name and details`() {
        val exception = PluginValidationException(
            commandName = "assertActivity",
            details = "Activity name cannot be blank",
        )

        assertThat(exception.message).isEqualTo(
            "Plugin 'assertActivity' validation failed: Activity name cannot be blank"
        )
    }

    @Test
    fun `details field is accessible`() {
        val exception = PluginValidationException(
            commandName = "testCommand",
            details = "Missing required param",
        )

        assertThat(exception.details).isEqualTo("Missing required param")
        assertThat(exception.commandName).isEqualTo("testCommand")
    }

    @Test
    fun `exception is a RuntimeException`() {
        val exception = PluginValidationException("cmd", "err")
        assertThat(exception).isInstanceOf(RuntimeException::class.java)
    }
}
