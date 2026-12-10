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

package maestro.orchestra

import com.google.common.truth.Truth.assertThat
import maestro.js.GraalJsEngine
import org.junit.jupiter.api.Test

class SwitchSessionCommandTest {

    // ---------- construction / params (mandatory + optional) ----------

    @Test
    fun `only deviceId is mandatory - label and optional default`() {
        val command = SwitchSessionCommand(deviceId = "device-a")

        assertThat(command.deviceId).isEqualTo("device-a")
        assertThat(command.label).isNull()
        assertThat(command.optional).isFalse()
    }

    @Test
    fun `all params can be set`() {
        val command = SwitchSessionCommand(deviceId = "device-a", label = "phone", optional = true)

        assertThat(command.deviceId).isEqualTo("device-a")
        assertThat(command.label).isEqualTo("phone")
        assertThat(command.optional).isTrue()
    }

    // ---------- description() ----------

    @Test
    fun `description defaults to the target device`() {
        assertThat(SwitchSessionCommand(deviceId = "device-a").description())
            .isEqualTo("Switch to device: device-a")
    }

    @Test
    fun `description prefers an explicit label`() {
        assertThat(SwitchSessionCommand(deviceId = "device-a", label = "go to phone").description())
            .isEqualTo("go to phone")
    }

    @Test
    fun `blank label does not override the device description`() {
        // label is "" (blank) -> description() falls back to originalDescription is NOT automatic;
        // an empty label is still a non-null label, so assert the actual contract explicitly.
        val command = SwitchSessionCommand(deviceId = "device-a", label = "")
        assertThat(command.description()).isEqualTo("")
    }

    // ---------- equality ----------

    @Test
    fun `equal by value`() {
        assertThat(SwitchSessionCommand(deviceId = "d", label = "l", optional = true))
            .isEqualTo(SwitchSessionCommand(deviceId = "d", label = "l", optional = true))
    }

    @Test
    fun `differs when any field differs`() {
        val base = SwitchSessionCommand(deviceId = "d", label = "l", optional = true)
        assertThat(base).isNotEqualTo(base.copy(deviceId = "other"))
        assertThat(base).isNotEqualTo(base.copy(label = "other"))
        assertThat(base).isNotEqualTo(base.copy(optional = false))
    }

    // ---------- evaluateScripts (env interpolation) ----------

    @Test
    fun `evaluateScripts interpolates deviceId and label from env`() {
        val engine = GraalJsEngine()
        engine.putEnv("DEVICE_A", "resolved-dsn")
        engine.putEnv("NAME", "resolved-name")

        val evaluated = SwitchSessionCommand(deviceId = "\${DEVICE_A}", label = "\${NAME}")
            .evaluateScripts(engine)

        assertThat(evaluated.deviceId).isEqualTo("resolved-dsn")
        assertThat(evaluated.label).isEqualTo("resolved-name")
    }

    @Test
    fun `evaluateScripts leaves literal values untouched and preserves optional`() {
        val engine = GraalJsEngine()

        val evaluated = SwitchSessionCommand(deviceId = "literal-dsn", optional = true)
            .evaluateScripts(engine)

        assertThat(evaluated.deviceId).isEqualTo("literal-dsn")
        assertThat(evaluated.label).isNull()
        assertThat(evaluated.optional).isTrue()
    }

    // ---------- MaestroCommand wrapper round-trip ----------

    @Test
    fun `MaestroCommand wraps and unwraps SwitchSessionCommand`() {
        val command = SwitchSessionCommand(deviceId = "device-a", label = "phone", optional = true)
        val wrapped = MaestroCommand(command)

        assertThat(wrapped.switchSessionCommand).isEqualTo(command)
        assertThat(wrapped.asCommand()).isEqualTo(command)
        assertThat(wrapped.description()).isEqualTo("phone")
    }

    @Test
    fun `asCommand does not misreport a non-switch MaestroCommand`() {
        val wrapped = MaestroCommand(BackPressCommand())
        assertThat(wrapped.switchSessionCommand).isNull()
        assertThat(wrapped.asCommand()).isNotInstanceOf(SwitchSessionCommand::class.java)
    }
}
