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
import maestro.orchestra.PluginCommand
import maestro.plugins.PluginManager
import maestro.plugins.PluginParseContext

/**
 * Plugin-command parsing helpers used by [MaestroFlowParser] and [YamlFluentCommand]. Centralized
 * here so all of Maestro's plugin-parsing surface — building the parse-time capability, resolving
 * whether a command name is plugin-owned, and wrapping the result — lives in one place, separate
 * from the OSS YAML deserializer.
 */
internal object PluginCommandParsing {

    /**
     * Parse-time capabilities handed to plugin commands. Built once — the conversion is stateless.
     * Selector parsing reuses the very same [YamlFluentCommand.toElementSelector] the built-in
     * commands use, deserialized with the same configured mapper, so plugins accept standard
     * selector syntax without hand-rolling a parser. The instance exists only to satisfy the
     * mandatory `_location`, which that conversion never reads.
     *
     * An already-deserialized [YamlElementSelectorUnion] (see [rawYamlFor]) is converted directly
     * rather than round-tripped through the mapper: [StringElementSelector] serializes as
     * `{"value": ...}`, not a bare string, so nested string-shorthand relations such as
     * `below: "Foo"` would otherwise fail to deserialize.
     */
    val PARSE_CONTEXT = PluginParseContext { raw ->
        val selector = raw as? YamlElementSelectorUnion
            ?: MaestroFlowParser.MAPPER.convertValue(raw, YamlElementSelectorUnion::class.java)
        YamlFluentCommand(_location = JsonLocation.NA).toElementSelector(selector)
    }

    /**
     * If a plugin is registered for [commandName], parses the given YAML value into the plugin's
     * [PluginCommand] envelope. Returns null when no plugin owns [commandName].
     *
     * [yamlContent] is normally the raw YAML value — a Kotlin [String] or [Map]. Callers holding
     * an already-deserialized [YamlElementSelectorUnion] should pass it through [rawYamlFor] first.
     */
    fun parsePluginCommandOrNull(
        commandName: String,
        yamlContent: Any?,
        location: JsonLocation,
    ): PluginCommand? {
        if (!PluginManager.isPluginCommand(commandName)) return null
        return PluginManager.parsePluginCommand(commandName, yamlContent, location, PARSE_CONTEXT)
    }

    /**
     * Prepares an already-deserialized [YamlElementSelectorUnion] (e.g. from [YamlCondition]) for
     * [parsePluginCommandOrNull]: a bare-string selector is unwrapped to its [String]; an object
     * selector is passed through as the [YamlElementSelector] itself, which [PARSE_CONTEXT]
     * converts directly. A plugin that inspects its `yamlContent` before calling
     * [PluginParseContext.parseSelector] will therefore see a [YamlElementSelector] here, not a [Map].
     */
    fun rawYamlFor(selector: YamlElementSelectorUnion): Any =
        if (selector is StringElementSelector) selector.value else selector

    /**
     * Like [parsePluginCommandOrNull] but wraps the result in a [YamlFluentCommand] and throws
     * [ParseException] on failure. Preconditions: [commandName] is already known to be a
     * registered plugin (see [PluginManager.isPluginCommand]).
     */
    fun parsePluginCommandToYamlFluentOrThrow(
        commandName: String,
        yamlContent: Any?,
        location: JsonLocation,
    ): YamlFluentCommand {
        val pluginCommand = try {
            parsePluginCommandOrNull(commandName, yamlContent, location)
        } catch (e: Exception) {
            throw ParseException(
                location = location,
                title = "Plugin Command Error: $commandName",
                errorMessage = e.message ?: "Failed to parse plugin command",
            )
        }
        return pluginCommand?.let {
            YamlFluentCommand(_location = location, pluginCommand = it)
        } ?: throw ParseException(
            location = location,
            title = "Plugin Command Error: $commandName",
            errorMessage = "Plugin '$commandName' is registered but failed to produce a command.",
        )
    }
}
