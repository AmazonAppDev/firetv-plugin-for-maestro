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

import com.fasterxml.jackson.core.JsonLocation
import com.google.common.truth.Truth.assertThat
import maestro.orchestra.yaml.PluginCommandParsing.PARSE_CONTEXT
import maestro.orchestra.yaml.PluginCommandParsing.rawYamlFor
import org.junit.jupiter.api.Test

/**
 * A selector handed to a plugin from an already-deserialized [YamlCondition] must parse to the
 * same [maestro.orchestra.ElementSelector] the inline `when.visible:` / `when.notVisible:` path
 * builds from it.
 */
class PluginCommandParsingTest {

    private fun assertPluginParseMatchesInline(yaml: String) {
        val union = MaestroFlowParser.MAPPER.readValue(yaml, YamlElementSelectorUnion::class.java)
        val inline = YamlFluentCommand(_location = JsonLocation.NA).toElementSelector(union)

        assertThat(PARSE_CONTEXT.parseSelector(rawYamlFor(union))).isEqualTo(inline)
    }

    @Test
    fun `bare string selector`() {
        assertPluginParseMatchesInline("\"Home\"")
    }

    @Test
    fun `flat object selector`() {
        assertPluginParseMatchesInline("{text: Home, id: foo}")
    }

    @Test
    fun `nested string-shorthand relation`() {
        assertPluginParseMatchesInline("{text: Home, below: Settings}")
    }

    @Test
    fun `nested object relation`() {
        assertPluginParseMatchesInline("{text: Home, rightOf: {id: bar}}")
    }

    @Test
    fun `containsDescendants mixing string and object selectors`() {
        assertPluginParseMatchesInline("{id: foo, containsDescendants: [Home, {id: bar}]}")
    }

    @Test
    fun `raw YAML map with nested string relation`() {
        // Shape the top-level plugin path hands over: a plain Map, not a deserialized union.
        val raw = MaestroFlowParser.MAPPER.readValue("{text: Home, below: Settings}", Any::class.java)
        val union = MaestroFlowParser.MAPPER.readValue("{text: Home, below: Settings}", YamlElementSelectorUnion::class.java)

        assertThat(PARSE_CONTEXT.parseSelector(raw))
            .isEqualTo(YamlFluentCommand(_location = JsonLocation.NA).toElementSelector(union))
    }
}
