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

package maestro.orchestra.yaml

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class YamlSwitchToTest {

    private val mapper = ObjectMapper(YAMLFactory()).registerKotlinModule()

    // ---------- scalar shorthand ----------

    @Test
    fun `scalar shorthand resolves to the device with defaults`() {
        val parsed = mapper.readValue("\"device-a\"", YamlSwitchTo::class.java)

        assertThat(parsed.device).isEqualTo("device-a")
        assertThat(parsed.label).isNull()
        assertThat(parsed.optional).isFalse()
    }

    @Test
    fun `scalar shorthand supports env-ref values verbatim`() {
        // The ${VAR} interpolation happens later at evaluateScripts time; the parser keeps it raw.
        val parsed = mapper.readValue("\"\${DEVICE_A}\"", YamlSwitchTo::class.java)
        assertThat(parsed.device).isEqualTo("\${DEVICE_A}")
    }

    // ---------- object form ----------

    @Test
    fun `object form carries device, label and optional`() {
        val yaml = """
            device: device-a
            label: go to phone
            optional: true
        """.trimIndent()

        val parsed = mapper.readValue(yaml, YamlSwitchTo::class.java)

        assertThat(parsed.device).isEqualTo("device-a")
        assertThat(parsed.label).isEqualTo("go to phone")
        assertThat(parsed.optional).isTrue()
    }

    @Test
    fun `object form applies defaults for omitted optional fields`() {
        val parsed = mapper.readValue("device: device-a", YamlSwitchTo::class.java)

        assertThat(parsed.device).isEqualTo("device-a")
        assertThat(parsed.label).isNull()
        assertThat(parsed.optional).isFalse()
    }

    @Test
    fun `object form allows optional without label`() {
        val yaml = """
            device: device-a
            optional: true
        """.trimIndent()

        val parsed = mapper.readValue(yaml, YamlSwitchTo::class.java)

        assertThat(parsed.device).isEqualTo("device-a")
        assertThat(parsed.label).isNull()
        assertThat(parsed.optional).isTrue()
    }

    // ---------- negative: mandatory device ----------

    @Test
    fun `object form without device fails to parse`() {
        assertThrows<Exception> {
            mapper.readValue("label: only-a-label", YamlSwitchTo::class.java)
        }
    }
}
