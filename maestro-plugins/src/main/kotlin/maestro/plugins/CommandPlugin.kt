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

import maestro.js.JsEngine
import com.fasterxml.jackson.core.JsonLocation

/**
 * Base interface for all Maestro command plugins.
 * Plugins implement this interface to define new YAML commands.
 *
 * Handler resolution priority:
 * 1. Platform-specific handler (androidHandler, vegaHandler, webHandler, iosHandler)
 *    — if the current platform matches and a handler is declared
 * 2. Default handler — fallback for platform-agnostic commands or unsupported platforms
 * 3. Error — if no handler is available for the current platform
 */
interface CommandPlugin<T : Any> {

    /**
     * The name of the command as it appears in YAML files.
     * For example: "customCommand", "myAction", etc.
     */
    val commandName: String

    /**
     * The class type of the command data this plugin handles.
     */
    val commandClass: Class<T>

    /**
     * Parse the command from YAML content, with parse-time capabilities. This is the overload the
     * framework calls.
     *
     * The default ignores [context] and delegates to the context-free overload below, so plugins
     * that need no parse-time capabilities require no changes. Override this one instead when you
     * do need them — e.g. to parse a Maestro selector via [PluginParseContext.parseSelector].
     *
     * @param yamlContent The raw YAML content for this command
     * @param location The location in the YAML file where this command appears
     * @param context Parse-time capabilities. Non-null: the OSS parsing layer always has one to
     *                supply, and [PluginManager.parsePluginCommand] requires it, so implementations
     *                never have to null-check.
     * @return The parsed command data instance
     */
    fun parseCommand(yamlContent: Any?, location: JsonLocation, context: PluginParseContext): T =
        parseCommand(yamlContent, location)

    /**
     * Parse the command from YAML content.
     * This method is called when the parser encounters the command name in a YAML file.
     *
     * @param yamlContent The raw YAML content for this command
     * @param location The location in the YAML file where this command appears
     * @return The parsed command data instance
     */
    fun parseCommand(yamlContent: Any?, location: JsonLocation): T

    // ── Platform-specific handlers ──

    /**
     * Platform-specific handler for Android/FireOS devices.
     * Override this to provide Android-specific behavior.
     */
    val androidHandler: PlatformHandler<T>? get() = null

    /**
     * Platform-specific handler for Vega devices.
     * Override this to provide Vega-specific behavior.
     */
    val vegaHandler: PlatformHandler<T>? get() = null

    /**
     * Platform-specific handler for Web (CDP/Chrome).
     * Override this to provide Web-specific behavior.
     */
    val webHandler: PlatformHandler<T>? get() = null

    /**
     * Platform-specific handler for iOS devices.
     * Override this to provide iOS-specific behavior.
     */
    val iosHandler: PlatformHandler<T>? get() = null


    /**
     * Default handler — executes when no platform-specific handler matches.
     * Used for commands that are inherently platform-agnostic
     * (e.g., session switching, HTTP calls, hardware control).
     */
    val defaultHandler: PlatformHandler<T>? get() = null

    /**
     * Get the description of the command for display in the flow output.
     * This method is called to generate the text that appears in the test flow UI.
     *
     * @param commandData The command data instance
     * @return A human-readable description of what this command does
     */
    fun getDescription(commandData: T): String

    /**
     * Evaluate scripts in the command data.
     * This method is called to process JavaScript expressions in command parameters.
     *
     * @param commandData The command data to evaluate
     * @param jsEngine The JavaScript engine to use for evaluation
     * @return The command data with scripts evaluated
     */
    fun evaluateScripts(commandData: T, jsEngine: JsEngine): T {
        return commandData
    }
}

/**
 * Platform-specific handler interface for plugin commands.
 * Generic type T matches the command's data class — handlers receive typed data directly.
 */
interface PlatformHandler<T> {
    fun execute(commandData: T, context: PluginExecutionContext): Boolean
}
