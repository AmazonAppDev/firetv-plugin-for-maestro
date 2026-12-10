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

import com.fasterxml.jackson.core.JsonLocation
import maestro.MaestroException
import maestro.orchestra.PluginCommand
import org.slf4j.LoggerFactory
import java.io.IOException
import java.util.ServiceLoader
import java.util.concurrent.CancellationException

/**
 * Centralized manager for command plugins.
 * Handles the full plugin lifecycle: discovery, parsing, and execution.
 *
 * - Discovery: Uses Java ServiceLoader to find CommandPlugin implementations on the classpath.
 * - Parsing: Delegates YAML content parsing to the matched plugin.
 * - Execution: Delegates command execution to the matched plugin with the execution context.
 *
 * Uses lazy initialization so plugins are discovered on first access —
 * this ensures they're available during YAML parsing (which happens before
 * Orchestra is created).
 */
object PluginManager {

    private val LOGGER = LoggerFactory.getLogger(PluginManager::class.java)

    @Suppress("UNCHECKED_CAST")
    private val plugins: Map<String, CommandPlugin<Any>> by lazy {
        val discovered = mutableMapOf<String, CommandPlugin<Any>>()
        for (plugin in ServiceLoader.load(CommandPlugin::class.java)) {
            val existing = discovered[plugin.commandName]
            if (existing != null) {
                throw IllegalStateException(
                    "Duplicate plugin command '${plugin.commandName}': " +
                        "${existing::class.qualifiedName} vs ${plugin::class.qualifiedName}"
                )
            }
            discovered[plugin.commandName] = plugin as CommandPlugin<Any>
            LOGGER.info("Registered plugin: '${plugin.commandName}' → ${plugin::class.qualifiedName}")
        }
        LOGGER.info("Plugin discovery complete. ${discovered.size} plugin(s) loaded: ${discovered.keys}")
        discovered
    }

    // ── Discovery ──

    /**
     * Check if a command name corresponds to a registered plugin.
     * Called by the YAML parser to determine if an unknown key is a plugin command.
     */
    fun isPluginCommand(name: String): Boolean = plugins.containsKey(name)

    /** Get list of all registered plugin command names */
    fun availableCommands(): List<String> = plugins.keys.sorted()

    /** Get the number of loaded plugins */
    fun pluginCount(): Int = plugins.size

    // ── Parsing ──

    /**
     * Parse a plugin command from YAML content.
     * Called by the YAML parser when it encounters a plugin command name.
     *
     * @param name The command name from the YAML key
     * @param yamlContent The raw YAML value content
     * @param location The location in the YAML file for error reporting
     * @param parseContext Parse-time capabilities to hand to the plugin (e.g. selector parsing).
     *                     Required: the OSS parsing layer always has one to give, so plugins can
     *                     rely on it being present rather than null-checking.
     * @return PluginCommand wrapper, or null if no plugin matches
     */
    fun parsePluginCommand(
        name: String,
        yamlContent: Any?,
        location: JsonLocation,
        parseContext: PluginParseContext,
    ): PluginCommand? {
        val plugin = plugins[name] ?: return null

        // Extract framework metadata (label, optional) from YAML before passing to plugin
        var label: String? = null
        var optional = false
        val pluginContent = if (yamlContent is Map<*, *>) {
            label = yamlContent["label"] as? String
            optional = yamlContent["optional"] as? Boolean ?: false
            val hasFrameworkKeys = yamlContent.containsKey("label") || yamlContent.containsKey("optional")
            if (hasFrameworkKeys) {
                yamlContent.filterKeys { it != "label" && it != "optional" }
            } else {
                yamlContent
            }
        } else {
            yamlContent
        }

        val data = plugin.parseCommand(pluginContent, location, parseContext)
        return PluginCommand(
            pluginName = name,
            commandData = data,
            pluginDescription = plugin.getDescription(data),
            label = label,
            optional = optional,
        )
    }

    // ── Execution ──

    /**
     * Execute a plugin command.
     * Called by Orchestra when dispatching a PluginCommand.
     *
     * @param command The PluginCommand to execute
     * @param context The execution context with maestro, jsEngine, config, etc.
     * @return true if the command caused UI mutations, false otherwise
     */
    fun executePluginCommand(command: PluginCommand, context: PluginExecutionContext): Boolean {
        val plugin = plugins[command.pluginName]
            ?: throw IllegalStateException("No plugin registered for command '${command.pluginName}'")

        val platform = PlatformType.resolve(context.maestro.driver)
        val handler = (when (platform) {
            PlatformType.ANDROID -> plugin.androidHandler
            PlatformType.VEGA -> plugin.vegaHandler
            PlatformType.WEB -> plugin.webHandler
            PlatformType.IOS -> plugin.iosHandler
        } ?: plugin.defaultHandler) ?: throw UnsupportedOperationException(unsupportedMessage(command.pluginName, plugin, platform))

        // Orchestra applies `optional: true` only to a MaestroException, so a plugin's own runtime
        // and I/O errors are reported as one, with the original error as the cause. Cancellation
        // (CancellationException, and Orchestra's own control-flow exceptions, which are not
        // RuntimeExceptions) passes through unchanged so a cancelled flow is still skipped.
        return try {
            val evaluatedData = plugin.evaluateScripts(command.commandData, context.jsEngine)
            handler.execute(evaluatedData, context)
        } catch (e: MaestroException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            throw pluginFailure(command, e)
        } catch (e: IOException) {
            throw pluginFailure(command, e)
        }
    }

    private fun pluginFailure(command: PluginCommand, cause: Exception): MaestroException =
        MaestroException.InvalidCommand("${command.pluginName} failed: ${cause.message ?: cause.javaClass.simpleName}", cause)

    /** For flow authors: the command doesn't run on this platform, and where it does. */
    private fun unsupportedMessage(name: String, plugin: CommandPlugin<*>, platform: PlatformType): String {
        val supported = listOfNotNull(
            plugin.androidHandler?.let { PlatformType.ANDROID },
            plugin.vegaHandler?.let { PlatformType.VEGA },
            plugin.webHandler?.let { PlatformType.WEB },
            plugin.iosHandler?.let { PlatformType.IOS },
        )
        val where = if (supported.isEmpty()) "" else "; it runs on ${supported.joinToString(", ") { it.displayName }}"
        return "$name is not supported on ${platform.displayName}$where."
    }
}
