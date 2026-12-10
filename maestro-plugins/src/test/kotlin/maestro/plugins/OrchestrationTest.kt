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
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.orchestra.BackPressCommand
import maestro.orchestra.ElementSelector
import maestro.orchestra.MaestroCommand
import org.junit.jupiter.api.Test

class OrchestrationTest {

    @Test
    fun `impl round-trips a MaestroCommand and returns its Boolean`() {
        val captured = mutableListOf<MaestroCommand>()
        val orchestration = object : Orchestration {
            override fun executeBuiltIn(command: MaestroCommand): Boolean {
                captured += command
                return true
            }

            override fun findElements(selector: ElementSelector, hierarchy: ViewHierarchy?) = emptyList<TreeNode>()
        }

        val cmd = MaestroCommand(backPressCommand = BackPressCommand())
        val result = orchestration.executeBuiltIn(cmd)

        assertThat(result).isTrue()
        assertThat(captured).containsExactly(cmd)
    }

    @Test
    fun `impl can return false for non-mutating commands`() {
        val orchestration = object : Orchestration {
            override fun executeBuiltIn(command: MaestroCommand): Boolean = false

            override fun findElements(selector: ElementSelector, hierarchy: ViewHierarchy?) = emptyList<TreeNode>()
        }
        assertThat(orchestration.executeBuiltIn(MaestroCommand(backPressCommand = BackPressCommand()))).isFalse()
    }

    @Test
    fun `PluginExecutionContext exposes orchestration to callers`() {
        var callCount = 0
        val orchestration = object : Orchestration {
            override fun executeBuiltIn(command: MaestroCommand): Boolean {
                callCount++
                return true
            }

            override fun findElements(selector: ElementSelector, hierarchy: ViewHierarchy?) = emptyList<TreeNode>()
        }

        val context = PluginExecutionContext(
            maestro = mockk(relaxed = true),
            jsEngine = mockk(relaxed = true),
            config = null,
            httpClient = null,
            screenshotsDir = null,
            insights = mockk(relaxed = true),
            lookupTimeoutMs = 5000,
            pluginsdk = mockk(relaxed = true),
            orchestration = orchestration,
        )

        context.orchestration.executeBuiltIn(MaestroCommand(backPressCommand = BackPressCommand()))
        context.orchestration.executeBuiltIn(MaestroCommand(backPressCommand = BackPressCommand()))

        assertThat(callCount).isEqualTo(2)
    }
}
